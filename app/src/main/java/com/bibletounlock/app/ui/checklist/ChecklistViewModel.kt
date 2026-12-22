package com.bibletounlock.app.ui.checklist

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.domain.LockController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Remembers steps Android cannot report on. */
interface ConfirmationStore {
    fun isConfirmed(): Boolean
    fun setConfirmed(value: Boolean)
}

class PrefsConfirmationStore(context: Context) : ConfirmationStore {
    private val prefs = context.getSharedPreferences("checklist", Context.MODE_PRIVATE)

    /** Keyed by model, so a backup restored to another phone does not claim the step is done. */
    private val key = "autostart:${Build.MANUFACTURER}:${Build.MODEL}"

    override fun isConfirmed() = prefs.getBoolean(key, false)
    override fun setConfirmed(value: Boolean) = prefs.edit { putBoolean(key, value) }
}

class ChecklistViewModel(
    val vendor: OemVendor,
    private val permissions: PermissionReader,
    private val confirmations: ConfirmationStore,
    private val lock: LockController,
) : ViewModel() {
    private val _steps = MutableStateFlow(read())
    val steps: StateFlow<List<ChecklistStep>> = _steps

    /** Called on every resume, since the user grants permissions outside the app. */
    fun refresh() {
        _steps.value = read()
        viewModelScope.launch { lock.sync() }
    }

    fun confirmAutostart(done: Boolean) {
        confirmations.setConfirmed(done)
        _steps.value = read()
    }

    private fun read() = checklistSteps(vendor, permissions.read(), confirmations.isConfirmed())
}
