package app.spritepal.rear

import app.spritepal.rear.service.CameraRearAction
import app.spritepal.rear.service.WakeRearAction
import app.spritepal.rear.signals.MediaRearAction

/**
 * Process-wide entry to the kit. In `Application.onCreate`:
 *
 *     RearKit.registry.register(MyPage()).register(MyAction)
 *
 * The built-in actions are registered already: "wake" (light the rear display), "camera" (open
 * the phone's camera there; available only where that camera exists) and the media controls in
 * [MediaActions] (for a page's own buttons; not offered for swipes).
 */
object RearKit {
    val registry: RearRegistry = RearRegistry()
        .register(WakeRearAction)
        .register(CameraRearAction)
        .apply { MediaRearAction.ALL.forEach { register(it) } }
}
