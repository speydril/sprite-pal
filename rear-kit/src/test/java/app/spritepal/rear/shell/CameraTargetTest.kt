package app.spritepal.rear.shell

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraTargetTest {
    @Test fun `the start flags are the ones Xiaomi's rear launcher sends plus no animation, by name`() {
        val named = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
            Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
        assertEquals(named, Integer.decode(CameraTarget.START_FLAGS))
    }

    @Test fun `xiaomi's camera unless a well-formed stand-in is named`() {
        assertEquals("com.android.camera/.Camera", CameraTarget.component(null))
        assertEquals("com.android.camera/.Camera", CameraTarget.component(""))
        assertEquals("com.android.camera/.Camera", CameraTarget.component("\n"))
        assertEquals("com.android.settings/.Settings", CameraTarget.component("com.android.settings/.Settings\n"))
        assertEquals("a.b/a.b.C", CameraTarget.component("a.b/a.b.C"))
        // Anything that is not a plain component is ignored.
        for (junk in listOf("com.android.settings", "x/y z", "--es a b", "com.x/.Y; reboot", "/.Settings")) {
            assertEquals(junk, CameraTarget.COMPONENT, CameraTarget.component(junk))
        }
    }

    @Test fun `package, class and guests of a component`() {
        assertEquals("com.android.camera", CameraTarget.packageOf(CameraTarget.COMPONENT))
        assertEquals("com.android.camera.Camera", CameraTarget.classOf(CameraTarget.COMPONENT))
        assertEquals("a.b.C", CameraTarget.classOf("x.y/a.b.C"))
        assertEquals(setOf("com.android.camera", "com.miui.gallery"), CameraTarget.guests(CameraTarget.COMPONENT))
        assertEquals(setOf("com.android.settings", "com.miui.gallery"), CameraTarget.guests("com.android.settings/.Settings"))
    }
}
