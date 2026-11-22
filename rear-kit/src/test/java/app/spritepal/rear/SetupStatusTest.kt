package app.spritepal.rear

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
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
            SetupStatus(true, true, true, present, true, true, true)
        } else {
            SetupStatus(true, true, true, present, true, true, true, xiaomiRearAppInstalled = installed)
        }
        assertEquals(XiaomiRearAppState.ACTIVE, status(present = true).xiaomiRearApp)
        assertTrue(status(present = true).xiaomiRearAppInstalled)
        assertEquals(XiaomiRearAppState.MOVED_ASIDE, status(present = false, installed = true).xiaomiRearApp)
        assertEquals(XiaomiRearAppState.ABSENT, status(present = false, installed = false).xiaomiRearApp)
        assertEquals(XiaomiRearAppState.ABSENT, status(present = false).xiaomiRearApp)
    }
}
