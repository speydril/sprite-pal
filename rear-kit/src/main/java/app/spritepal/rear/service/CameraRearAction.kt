package app.spritepal.rear.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.spritepal.rear.R
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope
import app.spritepal.rear.shell.CameraTarget

/**
 * Built-in: opens the phone's camera on the rear display, as Xiaomi's own rear screen does on a
 * swipe left. The display is lent to the camera (and the gallery it may open) for as long as it
 * is in front; when the user closes it (system Back on the rear, or from the front screen) the
 * panel is in front again and the camera's leftover tasks are removed.
 *
 * Offered only where that camera exists (Xiaomi). The manifest's `<queries>` makes it visible.
 */
internal object CameraRearAction : RearAction {
    const val ID = "camera"

    override val id = ID
    override val labelRes = R.string.rear_action_camera

    override fun isAvailable(context: Context): Boolean {
        val component = CameraTarget.component(CameraTarget.debugOverride(context))
        return try {
            context.packageManager.getActivityInfo(
                ComponentName(CameraTarget.packageOf(component), CameraTarget.classOf(component)),
                PackageManager.ComponentInfoFlags.of(0),
            )
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    override suspend fun run(scope: RearActionScope): String {
        val component = CameraTarget.component(CameraTarget.debugOverride(scope.context))
        // Before the start: the camera covers the panel within a second or two.
        scope.lendRear(CameraTarget.guests(component)) { s ->
            s.shell { it.closeCamera() }.getOrElse { "failed: ${it.message}" }
        }
        return scope.shell { it.startCamera(scope.displayId) }.getOrElse { "failed: ${it.message}" }
    }
}
