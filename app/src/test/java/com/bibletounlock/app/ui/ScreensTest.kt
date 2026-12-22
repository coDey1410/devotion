package com.bibletounlock.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
import com.bibletounlock.app.ui.reader.ReaderTopBar
import com.bibletounlock.app.ui.theme.AppTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    // The default dispatcher resumes effects on whichever thread finished their work, for example the one that saves
    // settings. Two threads then change the same screen, which can even end in an endless loop. This one queues instead.
    @get:Rule val rule = createEmptyComposeRule(StandardTestDispatcher())

    private val app get() = ApplicationProvider.getApplicationContext<BibleApp>()

    private fun waitFor(text: String) = try {
        rule.waitUntil(15_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        picture("failed")
        throw AssertionError("\"$text\" did not appear; see build/screens/failed.png", e)
    }

    /** Swipes like a finger until the text is in full view. The library's performScrollTo can go on for ever here. */
    private fun swipeTo(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        val target = rule.onNodeWithText(text, substring)
        repeat(25) {
            val node = target.fetchSemanticsNode()
            if (node.boundsInRoot.height >= node.size.height - 1) return target
            val up = node.positionInRoot.y > rule.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().size.height / 2
            rule.onAllNodes(hasScrollAction()).onFirst().performTouchInput {
                val (from, to) = if (up) 0.7f to 0.45f else 0.45f to 0.7f
                down(Offset(centerX, height * from))
                repeat(10) { moveBy(Offset(0f, height * (to - from) / 10)) }
                // Rests before lifting, so that the page does not glide on: a tap would then only stop it.
                repeat(10) { moveBy(Offset(0f, if (it % 2 == 0) 1f else -1f), delayMillis = 30) }
                up()
            }
            // Lets the scroll come to its end; until then it swallows taps.
            rule.mainClock.advanceTimeBy(600)
            rule.waitForIdle()
        }
        picture("failed")
        throw AssertionError("\"$text\" cannot be scrolled into view; see build/screens/failed.png")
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

    private fun openWithHistory(settings: Settings, tours: Boolean = false) {
        runBlocking {
            val c = app.container
            c.settings.update { settings.copy(onboardingDone = true, homeTourDone = !tours, readerTourDone = !tours) }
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
        if (!tours) waitFor("Mark 4")
    }

    private fun tour(prefix: String) {
        picture("$prefix-home")
        swipeTo("Recent activity")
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
        swipeTo("Read and bank", substring = true).performClick()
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
        waitFor("Your minute bank")
        spotlights("first", "Your minute bank", "Read this next", "Choose your apps", "The whole Bible", "Your notes", "Make it yours")
        waitFor("Mark 1")
        picture("first-home")
    }

    private fun spotlights(prefix: String, vararg titles: String) {
        titles.forEachIndexed { index, title ->
            waitFor(title)
            rule.onNodeWithText("Read and bank", substring = true).assertDoesNotExist()
            picture("$prefix-tour-${TOUR_NAMES.getValue(title)}")
            rule.onNodeWithText(if (index == titles.lastIndex) "Got it" else "Next").assertIsDisplayed().performClick()
        }
    }

    private fun wholeTour(prefix: String) {
        spotlights(prefix, "Your minute bank", "Read this next", "Choose your apps", "The whole Bible", "Your notes", "Make it yours")
        waitFor("Read and bank")
        swipeTo("Read and bank", substring = true).performClick()
        spotlights(prefix, "Hold any words", "Listen instead", "Text size", "Ask Ezra")
        waitFor("Before you read")
        rule.onNodeWithContentDescription("Ask Ezra").assertIsNotEnabled()
        val saved = runBlocking { app.container.settings.settings.first() }
        assertTrue(saved.homeTourDone && saved.readerTourDone)
    }

    @Test fun `spotlight tour`() { openWithHistory(Settings(themeMode = ThemeMode.LIGHT), tours = true); wholeTour("light") }

    @Test fun `spotlight tour in the dark`() { openWithHistory(Settings(themeMode = ThemeMode.DARK), tours = true); wholeTour("dark") }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.5f)
    fun `spotlight tour on a small phone with large text`() {
        openWithHistory(Settings(themeMode = ThemeMode.LIGHT), tours = true)
        wholeTour("small")
    }

    @Test fun `the tour can be skipped and shown again`() {
        openWithHistory(Settings(themeMode = ThemeMode.LIGHT), tours = true)
        waitFor("Your minute bank")
        rule.onNodeWithText("Skip").performClick()
        waitFor("Mark 4")
        rule.onNodeWithText("Settings").performClick()
        waitFor("Reading plan")
        swipeTo("Show the tour again").performClick()
        waitFor("Your minute bank")
    }

    @Test fun `key guide in settings`() {
        openWithHistory(Settings(themeMode = ThemeMode.LIGHT))
        rule.onNodeWithText("Settings").performClick()
        waitFor("Set up Ezra")
        swipeTo("Set up Ezra").performClick()
        waitFor("Open Google AI Studio (")
        swipeTo("Gemini API key").performTextInput("nonsense")
        swipeTo("Check and save").performClick()
        waitFor("That does not look like a key.")
        swipeTo("Google offers a free", substring = true)
        picture("key-guide")
    }

    @Test fun `ezra in the header`() {
        var asked = 0
        show {
            Column(Modifier.safeDrawingPadding()) {
                ReaderTopBar("1 Thessalonians 5", {}, {}, {}, {}, canAsk = true, onAsk = { asked++ })
                ReaderTopBar("1 Thessalonians 5", {}, {}, {}, {}, canAsk = false, onAsk = { asked++ })
            }
        }
        waitFor("1 Thessalonians 5")
        picture("header")
        val buttons = rule.onAllNodes(hasContentDescription("Ask Ezra"))
        buttons[0].performClick()
        buttons[1].assertIsNotEnabled().performClick()
        assertEquals(1, asked)
    }

    @Test fun `chat about a chapter`() {
        show { ExplainSheet(ExplainState(ExplainTopic("Mark 4", "", "", "")), {}, {}, {}) }
        waitFor("What is this chapter about?")
        picture("chat-chapter")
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
        assertEquals("must wait for the pause", 0, read)
        rule.mainClock.advanceTimeBy(5_000)
        picture("shield-ready")
        rule.onNodeWithText("Read to unlock").performClick()
        assertEquals(1, read)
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
        show { ExplainSheet(ExplainState(topic, listOf(ChatMessage(false, answer), ChatMessage(true, "Say it more simply")), writing = ""), {}, {}, {}) }
        waitFor("Say it more simply")
        picture("chat")
        rule.onNodeWithText("Ezra").assertExists()
    }

    private companion object {
        val TOUR_NAMES = mapOf(
            "Your minute bank" to "1", "Read this next" to "2", "Choose your apps" to "3", "The whole Bible" to "4", "Your notes" to "5",
            "Make it yours" to "6", "Hold any words" to "7", "Listen instead" to "8", "Text size" to "9", "Ask Ezra" to "10",
        )
    }
}
