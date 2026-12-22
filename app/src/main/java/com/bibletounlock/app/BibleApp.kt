package com.bibletounlock.app

import android.app.Application
import android.content.Context
import com.bibletounlock.app.widget.refreshBankWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class BibleApp : Application() {
    lateinit var container: AppContainer
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        // Redraw the widget only when a number it shows changes, not on every ledger write.
        scope.launch {
            combine(container.bank.balanceSeconds, container.reading.streakDays) { s, days -> s / 60 to days }
                .distinctUntilChanged()
                .drop(1)
                .collect { runCatching { refreshBankWidget(this@BibleApp) } }
        }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as BibleApp).container
