package com.bibletounlock.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.bibletounlock.app.BibleApp
import com.bibletounlock.app.MainActivity
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.Settings
import com.bibletounlock.app.domain.ThemeMode
import com.bibletounlock.app.domain.Verification
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.explain.ChatMessage
import com.bibletounlock.app.lock.ShieldOverlay
import com.bibletounlock.app.lock.ShieldReason
import com.bibletounlock.app.lock.ShieldScreen
import com.bibletounlock.app.lock.ShieldState
import com.bibletounlock.app.ui.reader.CheckState
import com.bibletounlock.app.ui.reader.CompletionActions
import com.bibletounlock.app.ui.reader.CompletionPanel
import com.bibletounlock.app.ui.reader.Credit
import com.bibletounlock.app.ui.reader.CreditOutcome
import com.bibletounlock.app.ui.reader.ExplainSheet
import com.bibletounlock.app.ui.reader.ExplainState
import com.bibletounlock.app.ui.reader.ExplainTopic
import com.bibletounlock.app.ui.reader.NextChapter
import com.bibletounlock.app.ui.theme.AppTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Opens the real app, with its real Bible, on a simulated phone. Leaves a picture of each screen in build/screens. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ScreensTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<BibleApp>()

    private fun waitFor(text: String) = try {
        rule.waitUntil(15_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        picture("failed")
        throw AssertionError("\"$text\" did not appear; see build/screens/failed.png", e)
    }

    private fun picture(name: String) {
        rule.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        // The last root is the window in front. Drawn directly, because the simulated phone never shows a frame.
        val root = rule.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as ViewRootForTest
        val view = root.view.rootView
        val image = createBitmap(view.width, view.height)
        rule.runOnUiThread { view.draw(Canvas(image)) }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openWithHistory(settings: Settings) {
        runBlocking {
            val c = app.container
            c.settings.update { settings.copy(onboardingDone = true) }
            (1..3).forEach {
                val ref = ChapterRef("MRK", it)
                c.reading.complete(ref, 700, 240, Verification.TAKEAWAY, null)
                c.bank.creditReading(ref, 700)
            }
            c.annotations.save(VerseRef("MRK", 4, 3), HighlightColor.AMBER, "Everyone gets the same seed.")
            c.annotations.save(VerseRef("MRK", 4, 9), HighlightColor.ROSE, null)
            c.rules.addApp("com.example.social", "Instagram")
        }
        ActivityScenario.launch(MainActivity::class.java)
        waitFor("Mark 4")
    }

    private fun tour(prefix: String) {
        picture("$prefix-home")
        rule.onNodeWithText("Recent activity").performScrollTo()
        picture("$prefix-home-end")
        rule.onNodeWithText("Bible").performClick()
        waitFor("Continue reading")
        rule.onNodeWithText("New Testament").assertExists()
        picture("$prefix-library")
        rule.onNodeWithText("Notes").performClick()
        waitFor("Mark 4:3")
        picture("$prefix-notes")
        rule.onNodeWithText("Settings").performClick()
        waitFor("Reading plan")
        picture("$prefix-settings")
        rule.onNodeWithText("Today").performClick()
        waitFor("Read and bank")
        rule.onNodeWithText("Read and bank", substring = true).performScrollTo().performClick()
        waitFor("Before you read")
        picture("$prefix-reader")
    }

    @Test fun `light tour`() { openWithHistory(Settings(themeMode = ThemeMode.LIGHT)); tour("light") }

    @Test fun `dark tour`() { openWithHistory(Settings(themeMode = ThemeMode.DARK)); tour("dark") }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `small phone with large text`() { openWithHistory(Settings(themeMode = ThemeMode.LIGHT)); tour("small") }

    @Test fun `onboarding can be walked through`() {
        // The settings store outlives a single test.
        runBlocking { app.container.settings.update { Settings() } }
        ActivityScenario.launch(MainActivity::class.java)
        waitFor("Read first.")
        picture("onboarding-1")
        rule.onNodeWithText("Get started").performClick()
        waitFor("Usage access is on.")
        rule.onNodeWithText("Next").performClick()
        waitFor("Your last 7 days")
        rule.onNodeWithText("Next").performClick()
        waitFor("Choose apps to lock")
        picture("onboarding-apps")
        rule.onNodeWithText("Continue without choosing").performClick()
        waitFor("How well do you know")
        picture("onboarding-familiarity")
        rule.onNodeWithText("Next").performClick()
        waitFor("Your reading plan")
        picture("onboarding-plan")
        rule.onNodeWithText("Next").performClick()
        waitFor("Last step")
        rule.onNodeWithText("Go to home").performClick()
        waitFor("Mark 1")
        picture("first-home")
    }

    private fun show(content: @Composable () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).onActivity { it.setContent { AppTheme(ThemeMode.LIGHT) { content() } } }
    }

    @Test fun shield() {
        var read = 0
        val state = ShieldState.Visible(1, "a", "Instagram", ShieldReason.BANK_EMPTY, 2, 3, 3, 0, 14)
        val actions = object : ShieldOverlay.Actions {
            override fun read() { read++ }
            override fun peek() = Unit
            override fun continueUse() = Unit
            override fun goHome() = Unit
        }
        rule.mainClock.autoAdvance = false
        show { ShieldScreen(state, actions) }
        rule.mainClock.advanceTimeBy(1_200)
        picture("shield-pause")
        rule.onNodeWithText("Read to unlock").performClick()
        org.junit.Assert.assertEquals("must wait for the pause", 0, read)
        rule.mainClock.advanceTimeBy(5_000)
        picture("shield-ready")
        rule.onNodeWithText("Read to unlock").performClick()
        org.junit.Assert.assertEquals(1, read)
    }

    @Test fun `finished chapter`() {
        rule.mainClock.autoAdvance = false
        val actions = CompletionActions({}, {}, {}, {}, {}, {}, {}, {}, {})
        show {
            Column(Modifier.safeDrawingPadding().padding(24.dp)) {
                CompletionPanel(
                    "Mark 4", null, CheckState.Done(Credit(720, CreditOutcome.GRANTED)), "",
                    NextChapter(ChapterRef("MRK", 5), "Mark 5"), actions,
                )
            }
        }
        rule.mainClock.advanceTimeBy(900)
        picture("finished")
        rule.onNodeWithText("12 minutes added to your bank.").assertExists()
        rule.mainClock.advanceTimeBy(3_000)
    }

    @Test fun chat() {
        val topic = ExplainTopic("Mark 4:3", "Listen! A farmer went out to sow his seed.", "", "")
        val answer = "Jesus is telling a story about a farmer. The seed stands for God's message, and the ground stands for people who hear it."
        show { ExplainSheet(ExplainState(topic, listOf(ChatMessage(false, answer), ChatMessage(true, "Say it more simply")), writing = ""), {}, {}, { true }, {}) }
        waitFor("Say it more simply")
        picture("chat")
        rule.onNodeWithText("Ezra").assertExists()
    }
}
