package app.spritepal.rear.shell

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * The camera the built-in `camera` action opens on the rear display, and how. Pure apart from
 * [debugOverride], so the shell service (uid 2000) and the main process agree on it.
 *
 * Where the values come from: Magic Rear (MIT, gitlab.com/896kb/ai-usage-companion), measured by
 * its author on a Xiaomi 17 Pro. Xiaomi's own rear launcher opens the rear camera with exactly
 * `am start --display <rear> -f 0x30a08000 -n com.android.camera/.Camera` and no extras; the
 * camera then brings up its own companion UI on the front screen by itself. Not yet verified on
 * an 18 Pro / Android 17.
 */
internal object CameraTarget {
    /** Xiaomi's camera app. */
    const val COMPONENT = "com.android.camera/.Camera"

    /**
     * NEW_TASK | SINGLE_TOP | EXCLUDE_FROM_RECENTS | RESET_TASK_IF_NEEDED | CLEAR_TASK, as Xiaomi's
     * rear launcher sends them (see the class comment), plus NO_ANIMATION: the system's default
     * transition slides the camera in from the right whichever way the finger went, which read
     * as "the wrong side" on the phone. The panel slides itself out of the way in the direction
     * of the swipe instead (ShellGestureLayout). As `am start -f` takes it.
     */
    const val START_FLAGS = "0x30a18000"

    /** The camera sometimes opens the picture just taken here; that still counts as the camera. */
    const val GALLERY_PACKAGE = "com.miui.gallery"

    /**
     * Debug builds only, for the emulator, which has no such camera: a stand-in component, e.g.
     * `adb shell setprop debug.spritepal.camera com.android.settings/.Settings`. Release builds
     * never read it.
     */
    const val DEBUG_PROPERTY = "debug.spritepal.camera"

    private val COMPONENT_FORM = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)*/[A-Za-z0-9_.$]+""")

    /** The component to open: a well-formed [override] (debug builds), else [COMPONENT]. */
    fun component(override: String?): String = override?.trim()?.takeIf { COMPONENT_FORM.matches(it) } ?: COMPONENT

    fun packageOf(component: String): String = component.substringBefore('/')

    /** The fully qualified class of [component] ("pkg/.Cls" -> "pkg.Cls"). */
    fun classOf(component: String): String {
        val cls = component.substringAfter('/')
        return if (cls.startsWith(".")) packageOf(component) + cls else cls
    }

    /** The apps that count as "the camera is in front" while the rear display is lent to it. */
    fun guests(component: String): Set<String> = setOf(packageOf(component), GALLERY_PACKAGE)

    /** The debug property's value in a debuggable build of [context]'s app; null otherwise. */
    fun debugOverride(context: Context): String? {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
        return runCatching {
            // android.os.SystemProperties is hidden; debug.* properties are readable by apps.
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, DEBUG_PROPERTY) as String?
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
