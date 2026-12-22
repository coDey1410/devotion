package com.bibletounlock.app.explain

import kotlinx.coroutines.flow.Flow

data class ChatMessage(val fromReader: Boolean, val text: String)

/** Everything the explainer is told: fixed instructions, the open chapter, and the conversation, oldest first. */
data class ExplainRequest(val instructions: String, val chapter: String, val messages: List<ChatMessage>)

enum class ExplainProblem { NO_KEY, KEY_REJECTED, NO_CREDIT, BUSY, OFFLINE, DECLINED, FAILED }

/** [detail] is the service's own wording, shown when it can help to find the cause. */
class ExplainException(val problem: ExplainProblem, val detail: String? = null, cause: Throwable? = null) :
    Exception(detail, cause)

/** The service behind the chatbot. */
fun interface Explainer {
    /** Emits the answer piece by piece as it is written; fails with [ExplainException]. */
    fun answer(request: ExplainRequest): Flow<String>
}

fun interface KeyChecker {
    /** Null when the service accepts the key, otherwise why not. */
    suspend fun check(key: String): ExplainProblem?
}

enum class KeyStatus {
    NONE,
    READY,
    /** Turned down after it had worked, for example because it was deleted at Google. */
    REJECTED,
}

/** The reader's own key for the service. Kept on this phone. Save only what a [KeyChecker] has accepted. */
interface ApiKeyStore {
    val status: Flow<KeyStatus>
    suspend fun read(): String?
    suspend fun save(key: String)
    suspend fun markRejected()
    suspend fun clear()

    companion object {
        /** Null when it cannot be a key; anything outside plain ASCII would also be illegal in a request header. */
        fun clean(input: String): String? = input.trim().takeIf { key -> key.length >= 20 && key.all { it in '!'..'~' } }
    }
}
