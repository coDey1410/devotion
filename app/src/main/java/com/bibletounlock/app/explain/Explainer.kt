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

/** The reader's own key for the service. Kept on this phone. */
interface ApiKeyStore {
    val hasKey: Flow<Boolean>
    suspend fun read(): String?
    suspend fun save(key: String)
    suspend fun clear()

    companion object {
        /** Null when it cannot be a key; anything outside plain ASCII would also be illegal in a request header. */
        fun clean(input: String): String? = input.trim().takeIf { key -> key.length >= 20 && key.all { it in '!'..'~' } }
    }
}
