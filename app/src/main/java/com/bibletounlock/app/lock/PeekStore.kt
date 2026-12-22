package com.bibletounlock.app.lock

import android.content.Context
import androidx.core.content.edit

/** End of a peek on both clocks: elapsed time cannot be changed by the user, wall time survives a reboot. */
data class ActivePeek(val packageName: String, val endsElapsed: Long, val endsWall: Long)

/** Keeps running peeks across a process restart, so that a used peek is not lost. */
interface PeekStore {
    fun load(): List<ActivePeek>
    fun save(peeks: List<ActivePeek>)
}

class PreferencesPeekStore(context: Context) : PeekStore {
    private val preferences = context.getSharedPreferences("lock_active_peeks", Context.MODE_PRIVATE)

    override fun load(): List<ActivePeek> = preferences.getStringSet(KEY, null).orEmpty().mapNotNull { row ->
        val parts = row.split('|')
        val elapsed = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
        val wall = parts.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
        ActivePeek(parts[0], elapsed, wall)
    }

    override fun save(peeks: List<ActivePeek>) = preferences.edit {
        putStringSet(KEY, peeks.map { "${it.packageName}|${it.endsElapsed}|${it.endsWall}" }.toSet())
    }

    private companion object { const val KEY = "peeks" }
}
