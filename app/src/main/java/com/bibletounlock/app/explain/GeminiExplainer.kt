package com.bibletounlock.app.explain

import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Asks Google's Gemini over plain HTTPS: this app needs one request, which is not worth a library. Answers are streamed,
 * so the reader sees the first words quickly.
 */
class GeminiExplainer(private val keys: ApiKeyStore, private val model: String = MODEL_URL) : Explainer, KeyChecker {

    override fun answer(request: ExplainRequest): Flow<String> = callbackFlow {
        val key = keys.read() ?: throw ExplainException(ExplainProblem.NO_KEY)
        val connection = URL("$model:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection
        launch {
            val failure = try {
                connection.send(key, body(request))
                connection.inputStream.bufferedReader().use { read(it) { text -> trySendBlocking(text) } }
                null
            } catch (e: ExplainException) {
                if (e.problem == ExplainProblem.KEY_REJECTED) keys.markRejected()
                e
            } catch (e: IOException) {
                ExplainException(ExplainProblem.OFFLINE, cause = e)
            } catch (e: SerializationException) {
                ExplainException(ExplainProblem.FAILED, cause = e)
            }
            close(failure)
        }
        // Also what stops the request when the reader leaves: a blocked read ends once the connection is gone.
        awaitClose { connection.disconnect() }
    }.flowOn(Dispatchers.IO)

    /** Asks only for the model's description, which uses none of the key's allowance. */
    override suspend fun check(key: String): ExplainProblem? = withContext(Dispatchers.IO) {
        val connection = URL(model).openConnection() as HttpURLConnection
        try {
            connection.prepare(key)
            connection.requireOk()
            null
        } catch (e: ExplainException) {
            e.problem
        } catch (_: IOException) {
            ExplainProblem.OFFLINE
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.send(key: String, body: String) {
        prepare(key)
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("content-type", "application/json")
        outputStream.use { it.write(body.toByteArray()) }
        requireOk()
    }

    private fun HttpURLConnection.prepare(key: String) {
        connectTimeout = CONNECT_TIMEOUT_MS
        // Between pieces, not for the whole answer.
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = false
        // In a header, not in the address, so that the key does not end up in logs of addresses.
        setRequestProperty("x-goog-api-key", key)
    }

    private fun HttpURLConnection.requireOk() {
        val status = responseCode
        if (status != HttpURLConnection.HTTP_OK) {
            val error = runCatching { errorStream?.bufferedReader()?.use { parse(it.readText())["error"] } }.getOrNull()
            throw failure(status, error)
        }
    }

    companion object {
        /** Google's low-cost model; simple explanations of a text it is given do not need a larger one. */
        const val MODEL = "gemini-3.5-flash-lite"
        const val MODEL_URL = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL"
        /** Includes thinking. Far above a normal answer; it only stops a runaway one from costing much. */
        private const val MAX_TOKENS = 4_096
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
        private val declined = setOf("SAFETY", "RECITATION", "LANGUAGE", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")

        internal fun body(request: ExplainRequest): String = buildJsonObject {
            putJsonObject("systemInstruction") { putTexts(request.instructions, request.chapter) }
            putJsonArray("contents") {
                request.messages.forEach { message ->
                    addJsonObject {
                        put("role", if (message.fromReader) "user" else "model")
                        putTexts(message.text)
                    }
                }
            }
            putJsonObject("generationConfig") {
                put("maxOutputTokens", MAX_TOKENS)
                // One step above the default: a little thought helps with what a verse refers to, for a fraction of a cent.
                putJsonObject("thinkingConfig") { put("thinkingLevel", "LOW") }
            }
        }.toString()

        private fun JsonObjectBuilder.putTexts(vararg texts: String) {
            putJsonArray("parts") { texts.forEach { addJsonObject { put("text", it) } } }
        }

        /** Reads server-sent events up to the one that says why the answer ended. */
        internal fun read(events: BufferedReader, onText: (String) -> Unit) {
            while (true) {
                val line = events.readLine() ?: throw IOException("The answer stopped before its end")
                if (!line.startsWith("data:")) continue
                val event = parse(line.removePrefix("data:"))
                event["error"]?.let { throw failure(status = null, it) }
                if (event["promptFeedback"].string("blockReason") != null) throw ExplainException(ExplainProblem.DECLINED)
                val candidate = event["candidates"].items().firstOrNull() as? JsonObject ?: continue
                (candidate["content"] as? JsonObject)?.get("parts").items()
                    .filter { it.string("thought") != "true" }
                    .forEach { part -> part.string("text")?.takeIf { it.isNotEmpty() }?.let(onText) }
                when (val reason = candidate.string("finishReason")) {
                    null -> Unit
                    "STOP", "MAX_TOKENS" -> return
                    in declined -> throw ExplainException(ExplainProblem.DECLINED)
                    else -> throw ExplainException(ExplainProblem.FAILED, reason)
                }
            }
        }

        private fun failure(status: Int?, error: JsonElement?): ExplainException {
            val reasons = (error as? JsonObject)?.get("details").items().mapNotNull { it.string("reason") }
            val problem = when (status ?: error.string("code")?.toIntOrNull()) {
                // Google reports a wrong key as a bad request, and says so only in the details.
                400 -> if ("API_KEY_INVALID" in reasons) ExplainProblem.KEY_REJECTED else ExplainProblem.FAILED
                401, 403 -> ExplainProblem.KEY_REJECTED
                402 -> ExplainProblem.NO_CREDIT
                408, 429, in 500..599 -> ExplainProblem.BUSY
                else -> ExplainProblem.FAILED
            }
            return ExplainException(problem, error.string("message"))
        }

        private fun JsonElement?.items(): List<JsonElement> = (this as? JsonArray).orEmpty()

        private fun parse(json: String): JsonObject =
            Json.parseToJsonElement(json) as? JsonObject ?: throw SerializationException("Expected an object")

        private fun JsonElement?.string(name: String): String? =
            ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.contentOrNull
    }
}
