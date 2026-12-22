package com.bibletounlock.app.ui.settings

import com.bibletounlock.app.domain.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsLogicTest {
    @Test fun keepsAStoredValueThatIsNoLongerOffered() {
        assertEquals(listOf(5, 10, 12, 15), choicesWith(listOf(5, 10, 15), 12))
        assertEquals(listOf(5, 10, 15), choicesWith(listOf(5, 10, 15), 10))
    }

    @Test fun snapsTextScale() {
        assertEquals(1.1f, snapTextScale(1.1200001f), 0f)
        assertEquals(0.8f, snapTextScale(0.1f), 0f)
        assertEquals(1.6f, snapTextScale(9f), 0f)
    }

    @Test fun lockingSummaryPutsPermissionsBeforeApps() {
        val on = Settings(lockingEnabled = true)
        assertEquals(LockingSummary.OFF, lockingSummary(Settings(), canLock = true, hasApps = true))
        assertEquals(LockingSummary.BLOCKED, lockingSummary(on, canLock = false, hasApps = false))
        assertEquals(LockingSummary.NO_APPS, lockingSummary(on, canLock = true, hasApps = false))
        assertEquals(LockingSummary.ON, lockingSummary(on, canLock = true, hasApps = true))
    }
}
