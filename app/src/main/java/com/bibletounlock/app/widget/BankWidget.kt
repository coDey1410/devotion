package com.bibletounlock.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.bibletounlock.app.MainActivity
import com.bibletounlock.app.R
import com.bibletounlock.app.appContainer
import com.bibletounlock.app.domain.DailyVerse
import com.bibletounlock.app.ui.theme.DarkColors
import com.bibletounlock.app.ui.theme.LightColors
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

class BankWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BankWidget()
}

/** A live Glance session does not run provideGlance again, so this counter tells it to reload. */
private val refreshes = MutableStateFlow(0)

suspend fun refreshBankWidget(context: Context) {
    refreshes.update { it + 1 }
    orNull { BankWidget().updateAll(context) }
}

private data class WidgetData(val minutes: Int?, val streak: Int?, val verse: DailyVerse?)

/** Each part loads on its own, so one failure does not blank the widget. */
private suspend fun load(context: Context) = WidgetData(
    minutes = orNull { (context.appContainer.bank.balanceSeconds.first() / 60).toInt() },
    streak = orNull { context.appContainer.reading.streakDays.first() },
    verse = orNull { context.appContainer.bible.dailyVerse(LocalDate.now().toString()) },
)

private suspend fun <T> orNull(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)

class BankWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(Small, Wide, Tall))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = load(context)
        provideContent {
            val version by refreshes.collectAsState()
            val data by produceState(initial, version) { value = load(context) }
            GlanceTheme(WidgetColors) { Content(data) }
        }
    }

    companion object {
        val Small = DpSize(110.dp, 48.dp)
        val Wide = DpSize(180.dp, 110.dp)
        val Tall = DpSize(180.dp, 200.dp)
    }
}

@Composable
private fun Content(data: WidgetData) {
    val context = LocalContext.current
    val size = LocalSize.current
    val main = GlanceTheme.colors.onPrimaryContainer
    val quiet = GlanceTheme.colors.secondaryContainer
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.primaryContainer)
            .cornerRadius(28.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(16.dp),
    ) {
        Text(
            data.minutes?.let { context.getString(R.string.shell_widget_banked, it) }
                ?: context.getString(R.string.app_name),
            style = TextStyle(color = main, fontSize = 24.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        val streak = data.streak ?: 0
        if (streak > 0) {
            Text(
                context.resources.getQuantityString(R.plurals.shell_widget_streak, streak, streak),
                style = TextStyle(color = quiet, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        if (size.height < BankWidget.Wide.height) return@Column
        Spacer(GlanceModifier.height(8.dp))
        val verse = data.verse
        if (verse == null) {
            Text(
                context.getString(R.string.shell_widget_fallback),
                style = TextStyle(color = quiet, fontSize = 13.sp),
            )
        } else {
            Text(
                verse.text,
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(color = main, fontSize = 13.sp),
                maxLines = if (size.height >= BankWidget.Tall.height) 9 else 3,
            )
            Text(verse.reference, style = TextStyle(color = quiet, fontSize = 12.sp), maxLines = 1)
        }
    }
}
