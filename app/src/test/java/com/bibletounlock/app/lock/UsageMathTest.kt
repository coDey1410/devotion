package com.bibletounlock.app.lock

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageMathTest {
    private fun resumed(vararg packages: String) =
        packages.mapIndexed { i, p -> UsageEvent(i.toLong(), UsageEventType.RESUMED, p, "c$i") }

    @Test fun countsEntriesNotScreens() {
        assertEquals(2, countOpens(resumed("ig", "ig", "ig", "home", "ig", "ig"), "ig"))
        assertEquals(0, countOpens(resumed("home", "x"), "ig"))
        assertEquals(0, countOpens(emptyList(), "ig"))
    }

    @Test fun systemPromptsAndUnlockingAreNotNewOpens() {
        assertEquals(1, countOpens(resumed("ig", "com.android.permissioncontroller", "ig"), "ig"))
        val withLock = resumed("ig") + UsageEvent(5, UsageEventType.SCREEN_OFF) + UsageEvent(9, UsageEventType.RESUMED, "ig", "c0")
        assertEquals(1, countOpens(withLock, "ig"))
    }

    private val day = 86_400_000L
    private fun bucket(start: Double, used: Long, pkg: String = "ig") =
        UsageBucket(pkg, (start * day).toLong(), ((start + 1) * day).toLong(), used)

    @Test fun addsSeparateDays() {
        assertEquals(mapOf("ig" to 30L, "yt" to 5L), sumBuckets(listOf(bucket(1.0, 10), bucket(2.0, 20), bucket(2.0, 5, "yt")), day))
    }

    @Test fun duplicatedDayCountsOnce() {
        assertEquals(mapOf("ig" to 12L), sumBuckets(listOf(bucket(1.0, 10), bucket(1.0, 12), bucket(1.0, 12)), day))
    }

    @Test fun dayMostlyBeforeTheRangeIsLeftOut() {
        assertEquals(mapOf("ig" to 7L), sumBuckets(listOf(bucket(0.3, 100), bucket(1.3, 7)), day))
        assertEquals(mapOf("ig" to 107L), sumBuckets(listOf(bucket(0.6, 100), bucket(1.6, 7)), day))
    }
}
