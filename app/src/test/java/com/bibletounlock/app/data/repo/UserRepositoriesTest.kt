package com.bibletounlock.app.data.repo

import com.bibletounlock.app.data.user.LockedAppEntity
import com.bibletounlock.app.data.user.ScheduleWindowEntity
import com.bibletounlock.app.domain.AddAppResult
import com.bibletounlock.app.domain.ChapterRef
import com.bibletounlock.app.domain.Clock
import com.bibletounlock.app.domain.HighlightColor
import com.bibletounlock.app.domain.ScheduleWindow
import com.bibletounlock.app.domain.VerseRef
import com.bibletounlock.app.domain.WindowMode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UserRepositoriesTest {
    private var now = 100L
    private val clock = Clock { now }
    private val rulesDao = FakeRulesDao()
    private val rules = RoomRulesRepository(rulesDao, clock)
    private val annotationDao = FakeAnnotationDao()
    private val annotations = RoomAnnotationRepository(annotationDao, clock)
    private val verse = VerseRef("MRK", 4, 9)

    @Test fun `concurrent adds cannot pass the free limit`() = runTest {
        val results = (1..5).map { async { rules.addApp("app$it", "App $it") } }.awaitAll()
        assertEquals(2, results.count { it == AddAppResult.Added })
        assertEquals(2, rules.lockedApps.first().size)
    }

    @Test fun `adding an app again is fine at the limit and keeps its place`() = runTest {
        rules.addApp("a", "A")
        now = 200
        rules.addApp("b", "B")
        assertEquals(AddAppResult.Added, rules.addApp("a", "A renamed"))
        assertEquals(LockedAppEntity("a", "A renamed", true, 100), rulesDao.apps.value.first { it.packageName == "a" })
        assertEquals(AddAppResult.LimitReached, rules.addApp("c", "C"))
        rules.removeApp("b")
        assertEquals(AddAppResult.Added, rules.addApp("c", "C"))
    }

    @Test fun `windows round trip and unknown modes are skipped`() = runTest {
        val window = ScheduleWindow(3, "Morning", WindowMode.QUIET, 360, 480, 0b0011111, false)
        rules.saveWindow(window)
        rulesDao.upsertWindow(ScheduleWindowEntity(4, "?", "FUTURE", 0, 1, 127, true))
        assertEquals(listOf(window), rules.windows.first())
        rules.deleteWindow(3)
        assertEquals(emptyList<ScheduleWindow>(), rules.windows.first())
    }

    @Test fun `saving again replaces the annotation`() = runTest {
        annotations.save(verse, HighlightColor.SAGE, null)
        now = 200
        annotations.save(verse, null, " listen ")
        val saved = annotations.forChapter(ChapterRef("MRK", 4)).first().single()
        assertNull(saved.color)
        assertEquals("listen", saved.note)
        assertEquals(200, saved.updatedAt)
    }

    @Test fun `no colour and blank note removes the annotation`() = runTest {
        annotations.save(verse, HighlightColor.SKY, "x")
        annotations.save(verse, null, "  ")
        assertEquals(emptyList<Any>(), annotations.all.first())
    }
}
