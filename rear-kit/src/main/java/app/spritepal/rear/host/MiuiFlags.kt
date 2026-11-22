package app.spritepal.rear.host

import android.view.Window
import android.view.WindowManager
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * MIUI swallows a double tap on the rear display (it sleeps the panel) unless the window carries
 * MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP. Technique from Magic Rear (MIT). Hidden API, so all
 * reflection; a silent no-op anywhere the field does not exist (every non-Xiaomi device).
 *
 * Checked on a Xiaomi 18 Pro: the constant is 0x100 and LayoutParams.miuiFlags exists and is set.
 */
internal object MiuiFlags {
    private const val FLAG_NAME = "MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP"

    /** Sets the flag on [window]; returns what happened, for the log. Never throws. */
    fun disableSubscreenDoubleTap(window: Window): String = try {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/view/") }
        val flag = findFlag() ?: return "flag constant not present (not MIUI/HyperOS)"
        val lp = window.attributes
        val field = runCatching {
            WindowManager.LayoutParams::class.java.getDeclaredField("miuiFlags").apply { isAccessible = true }
        }.getOrNull()
        if (field != null) {
            field.setInt(lp, field.getInt(lp) or flag)
            window.attributes = lp
            "set via LayoutParams.miuiFlags (0x${flag.toString(16)})"
        } else {
            val m = Window::class.java.getMethod("setExtraFlags", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            m.invoke(window, flag, flag)
            "set via Window.setExtraFlags (0x${flag.toString(16)})"
        }
    } catch (e: Throwable) {
        "failed: ${e.javaClass.simpleName}: ${e.message}"
    }

    private fun findFlag(): Int? {
        val owners = listOf("android.view.WindowManager\$LayoutParams", "android.view.MiuiWindowManager\$LayoutParams")
        for (name in owners) {
            val v = runCatching {
                Class.forName(name).getDeclaredField(FLAG_NAME).apply { isAccessible = true }.getInt(null)
            }.getOrNull()
            if (v != null) return v
        }
        return null
    }
}
