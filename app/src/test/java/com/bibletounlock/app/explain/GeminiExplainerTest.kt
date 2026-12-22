package com.bibletounlock.app.explain

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FakeKeys(var key: String? = "key-test-0000000000000000") : ApiKeyStore {
    override val status = MutableStateFlow(if (key == null) KeyStatus.NONE else KeyStatus.READY)
    override suspend fun read() = key
    override suspend fun save(key: String) { this.key = key; status.value = KeyStatus.READY }
    override suspend fun markRejected() { status.value = KeyStatus.REJECTED }
    override suspend fun clear() { key = null; status.value = KeyStatus.NONE }
}

/** Runs the real client against a local server that replies with canned bytes. */
class GeminiExplainerTest {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val keys = FakeKeys()
    private val client = GeminiExplainer(keys, "http://${server.inetAddress.hostAddress}:${server.localPort}/model")
    private val request = ExplainRequest("Rules", "Chapter “text”", listOf(ChatMessage(true, "Why?"), ChatMessage(false, "So."), ChatMessage(true, "And?")))
    private var headers = emptyList<String>()
    private var body = ""

    @After fun tearDown() = server.close()

    private fun serve(respond: (Socket) -> Unit) = thread(isDaemon = true) {
        server.accept().use { socket ->
            val input = socket.getInputStream()
            val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
            headers = head.toString().lowercase().trim().split("\r\n")
            val length = headers.firstOrNull { it.startsWith("content-length:") }?.substringAfter(":")?.trim()?.toInt() ?: 0
            body = String(input.readNBytes(length))
            respond(socket)
        }
    }

    private fun reply(status: String, content: String) = serve { it.write("HTTP/1.1 $status\r\nconnection: close\r\n\r\n$content") }
    private fun Socket.write(text: String) = getOutputStream().run { write(text.toByteArray()); flush() }

    private fun event(json: String) = "data: $json\r\n\r\n"
    private fun text(value: String, end: String = "") =
        event("""{"candidates":[{"content":{"parts":[{"text":"$value"}],"role":"model"}$end,"index":0}],"modelVersion":"m"}""")
    private fun stop(reason: String) = event("""{"candidates":[{"finishReason":"$reason","index":0}]}""")

    private fun problem(): ExplainException = runBlocking {
        try {
            withTimeout(5_000) { client.answer(request).toList() }
        } catch (e: ExplainException) {
            return@runBlocking e
        }
        fail("Expected a problem")
        error("unreachable")
    }

    @Test fun `streams the text and nothing else`() {
        reply(
            "200 OK",
            event("""{"candidates":[{"content":{"parts":[{"text":"Hmm","thought":true}]}}]}""") +
                text("Grace is ") + event("""{"usageMetadata":{"totalTokenCount":5}}""") +
                text("a gift – free.", ",\"finishReason\":\"STOP\""),
        )
        assertEquals(listOf("Grace is ", "a gift – free."), runBlocking { withTimeout(5_000) { client.answer(request).toList() } })
        assertTrue("x-goog-api-key: ${keys.key}" in headers)
        assertFalse(headers.first().contains(keys.key!!))
        val sent = Json.parseToJsonElement(body).jsonObject
        fun texts(content: JsonElement) = content.jsonObject["parts"]!!.jsonArray.map { it.jsonObject["text"]!!.jsonPrimitive.content }
        assertEquals(listOf("Rules", "Chapter “text”"), texts(sent["systemInstruction"]!!))
        val contents = sent["contents"]!!.jsonArray
        assertEquals(listOf("user", "model", "user"), contents.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        assertEquals(listOf("Why?", "So.", "And?"), contents.flatMap(::texts))
        assertFalse(body.contains(keys.key!!))
    }

    @Test fun `errors are told apart`() {
        // The first is what Google really answers to a wrong key.
        val invalidKey = """"details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"API_KEY_INVALID"}]"""
        listOf(
            Triple(400, invalidKey, ExplainProblem.KEY_REJECTED),
            Triple(400, """"status":"FAILED_PRECONDITION"""", ExplainProblem.FAILED),
            Triple(401, """"status":"UNAUTHENTICATED"""", ExplainProblem.KEY_REJECTED),
            Triple(403, """"status":"PERMISSION_DENIED"""", ExplainProblem.KEY_REJECTED),
            Triple(402, """"status":"x"""", ExplainProblem.NO_CREDIT),
            Triple(404, """"status":"NOT_FOUND"""", ExplainProblem.FAILED),
            Triple(429, """"status":"RESOURCE_EXHAUSTED"""", ExplainProblem.BUSY),
            Triple(503, """"status":"UNAVAILABLE"""", ExplainProblem.BUSY),
        ).forEach { (code, more, expected) ->
            reply("$code Error", """{"error":{"code":$code,"message":"why",$more}}""")
            val e = problem()
            assertEquals("$code $more", expected, e.problem)
            assertEquals("why", e.detail)
        }
    }

    @Test fun `a key is checked without asking the model anything`() {
        reply("200 OK", """{"name":"models/m"}""")
        assertEquals(null, runBlocking { client.check("key-new") })
        assertEquals("get /model http/1.1", headers.first())
        assertTrue("x-goog-api-key: key-new" in headers)
        reply("400 Bad Request", """{"error":{"code":400,"details":[{"reason":"API_KEY_INVALID"}]}}""")
        assertEquals(ExplainProblem.KEY_REJECTED, runBlocking { client.check("key-new") })
        assertEquals("only the key in use counts", KeyStatus.READY, keys.status.value)
        server.close()
        assertEquals(ExplainProblem.OFFLINE, runBlocking { client.check("key-new") })
    }

    @Test fun `a key that stops working is remembered as such`() {
        reply("503 Unavailable", "{}")
        problem()
        assertEquals(KeyStatus.READY, keys.status.value)
        reply("401 Unauthorized", "{}")
        problem()
        assertEquals(KeyStatus.REJECTED, keys.status.value)
    }

    @Test fun `an error page that is not JSON still has a meaning`() {
        reply("503 Unavailable", "<html>")
        assertEquals(ExplainProblem.BUSY, problem().problem)
    }

    @Test fun `trouble after the answer has begun`() {
        reply("200 OK", text("Half") + stop("SAFETY"))
        assertEquals(ExplainProblem.DECLINED, problem().problem)
        reply("200 OK", event("""{"promptFeedback":{"blockReason":"PROHIBITED_CONTENT"}}"""))
        assertEquals(ExplainProblem.DECLINED, problem().problem)
        reply("200 OK", text("Half") + stop("MALFORMED_RESPONSE"))
        assertEquals(ExplainProblem.FAILED, problem().problem)
        reply("200 OK", text("Half"))
        assertEquals(ExplainProblem.OFFLINE, problem().problem)
        reply("200 OK", text("Half") + event("""{"error":{"code":503,"message":"m"}}"""))
        assertEquals(ExplainProblem.BUSY, problem().problem)
    }

    @Test fun `no key and no server`() {
        server.close()
        assertEquals(ExplainProblem.OFFLINE, problem().problem)
        keys.key = null
        assertEquals(ExplainProblem.NO_KEY, problem().problem)
    }

    @Test fun `leaving stops a stalled answer`() {
        // The server says one word and then goes silent without closing.
        serve { it.write("HTTP/1.1 200 OK\r\n\r\n" + text("One")); Thread.sleep(20_000) }
        assertEquals("One", runBlocking(Dispatchers.Default) { withTimeout(5_000) { client.answer(request).first() } })
    }

    @Test fun `keys are cleaned`() {
        assertEquals("key-0123456789abcdef", ApiKeyStore.clean("  key-0123456789abcdef\n"))
        listOf("", "short", "key-0123456789 abcdef", "key-0123456789\nabcdef", "key-0123456789é…abc").forEach {
            assertEquals(null, ApiKeyStore.clean(it))
        }
    }
}
