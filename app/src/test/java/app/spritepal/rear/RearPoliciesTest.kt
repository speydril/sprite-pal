package app.spritepal.rear

import android.content.pm.ApplicationInfo
import app.spritepal.data.PetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XiaomiRearAppStateTest {
    private val installed = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_INSTALLED

    @Test
    fun classifiesFromFlags() {
        assertEquals(XiaomiRearAppState.ABSENT, XiaomiRearAppState.fromFlags(null))
        assertEquals(XiaomiRearAppState.ACTIVE, XiaomiRearAppState.fromFlags(installed))
        assertEquals(XiaomiRearAppState.MOVED_ASIDE, XiaomiRearAppState.fromFlags(installed or ApplicationInfo.FLAG_SUSPENDED))
        // `pm uninstall -k --user 0`: still known to the package manager, not installed.
        assertEquals(XiaomiRearAppState.MOVED_ASIDE, XiaomiRearAppState.fromFlags(ApplicationInfo.FLAG_SYSTEM))
    }

    @Test
    fun setupStatusKeepsOldFieldAndDefaultsTheNewOne() {
        fun status(present: Boolean, installed: Boolean? = null) = if (installed == null) {
            RearController.SetupStatus(true, true, true, present, true, true, true)
        } else {
            RearController.SetupStatus(true, true, true, present, true, true, true, xiaomiRearAppInstalled = installed)
        }
        assertEquals(XiaomiRearAppState.ACTIVE, status(present = true).xiaomiRearApp)
        assertTrue(status(present = true).xiaomiRearAppInstalled)
        assertEquals(XiaomiRearAppState.MOVED_ASIDE, status(present = false, installed = true).xiaomiRearApp)
        assertEquals(XiaomiRearAppState.ABSENT, status(present = false, installed = false).xiaomiRearApp)
        assertEquals(XiaomiRearAppState.ABSENT, status(present = false).xiaomiRearApp)
    }
}

class RearPowerTrackerTest {
    private val window = 1_500L

    @Test
    fun litNowCounts() {
        val t = RearPowerTracker(window)
        assertTrue(t.litAtLock(10_000L, onNow = true))
    }

    @Test
    fun wentDarkJustBeforeTheLockCounts() {
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        // Lit for an hour without any display event, then the lock's own power-down edge.
        t.observe(false, 3_600_000L)
        assertTrue(t.litAtLock(3_600_400L, onNow = false))
    }

    @Test
    fun darkLongBeforeTheLockDoesNot() {
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        t.observe(false, 10_000L)
        t.observe(false, 20_000L) // another event while dark is not an edge
        assertFalse(t.litAtLock(30_000L, onNow = false))
    }

    @Test
    fun unobservedDarkDoesNotCount() {
        // Seen on long ago, no edge seen since: not proof it was lit at the lock.
        val t = RearPowerTracker(window)
        t.observe(true, 0L)
        assertFalse(t.litAtLock(600_000L, onNow = false))
        assertFalse(RearPowerTracker(window).litAtLock(600_000L, onNow = false))
    }
}

class RearWindowPolicyTest {
    @Test
    fun keepScreenOnOnlyOnTheRear() {
        assertTrue(RearWindowPolicy.keepScreenOn(onDefaultDisplay = false))
        assertFalse(RearWindowPolicy.keepScreenOn(onDefaultDisplay = true))
    }
}

class RearLaunchConfigTest {
    private val saved = PetConfig(spriteId = "0143", worldScale = 5)
    private val shown = PetConfig(spriteId = "0006", worldScale = 4)

    @Test
    fun extraWinsThenProcessMemoryThenSavedNeverBareDefaults() {
        val extra = PetConfig(spriteId = "0025", worldScale = 2).toJson()
        assertEquals(
            PetConfig(spriteId = "0025", worldScale = 2) to RearLaunchConfig.Source.LAUNCH_EXTRA,
            RearLaunchConfig.choose(extra, shown) { saved },
        )
        assertEquals(shown to RearLaunchConfig.Source.PROCESS_MEMORY, RearLaunchConfig.choose(null, shown) { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose(null, null) { saved })
        assertEquals(saved to RearLaunchConfig.Source.SAVED, RearLaunchConfig.choose("", null) { saved })
    }

    @Test
    fun savedIsOnlyReadWhenNeeded() {
        var reads = 0
        RearLaunchConfig.choose("{}", null) { reads++; saved }
        RearLaunchConfig.choose(null, shown) { reads++; saved }
        assertEquals(0, reads)
    }
}
