package com.bibletounlock.app.lock

enum class ShieldReason {
    BANK_EMPTY,
    QUIET_WINDOW,
    /** Minutes are banked; a short pause before a habitual open. */
    CONSCIOUS_PAUSE,
}

sealed interface ShieldState {
    data object Hidden : ShieldState

    data class Visible(
        /** Changes each time a shield appears, not when its details are refreshed. */
        val id: Long,
        val packageName: String,
        val label: String,
        val reason: ShieldReason,
        val peeksLeft: Int,
        val peekMinutes: Int,
        val pauseSeconds: Int,
        val balanceSeconds: Long,
        /** Null until counted. */
        val opensToday: Int? = null,
    ) : ShieldState
}
