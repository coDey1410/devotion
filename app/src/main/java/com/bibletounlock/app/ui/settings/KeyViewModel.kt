package com.bibletounlock.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bibletounlock.app.explain.ApiKeyStore
import com.bibletounlock.app.explain.ExplainProblem
import com.bibletounlock.app.explain.KeyChecker
import com.bibletounlock.app.explain.KeyStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class KeyEntry { IDLE, CHECKING, NOT_A_KEY, REJECTED, OFFLINE, FAILED }

/** Takes the reader's API key, and stores it only after Google has accepted it. */
class KeyViewModel(private val keys: ApiKeyStore, private val checker: KeyChecker) : ViewModel() {
    /** Null until known. */
    val status: StateFlow<KeyStatus?> = keys.status.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _entry = MutableStateFlow(KeyEntry.IDLE)
    val entry: StateFlow<KeyEntry> = _entry.asStateFlow()

    fun onTyping() { if (_entry.value != KeyEntry.CHECKING) _entry.value = KeyEntry.IDLE }

    fun submit(input: String) {
        if (_entry.value == KeyEntry.CHECKING) return
        val key = ApiKeyStore.clean(input)
        if (key == null) {
            _entry.value = KeyEntry.NOT_A_KEY
            return
        }
        _entry.value = KeyEntry.CHECKING
        viewModelScope.launch {
            _entry.value = when (checker.check(key)) {
                null -> try {
                    keys.save(key)
                    KeyEntry.IDLE
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    KeyEntry.FAILED
                }
                ExplainProblem.KEY_REJECTED -> KeyEntry.REJECTED
                ExplainProblem.OFFLINE -> KeyEntry.OFFLINE
                else -> KeyEntry.FAILED
            }
        }
    }

    fun remove() { viewModelScope.launch { keys.clear() } }
}
