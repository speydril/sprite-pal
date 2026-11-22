package app.spritepal.rear

import app.spritepal.rear.service.CameraRearAction
import app.spritepal.rear.service.WakeRearAction
import app.spritepal.rear.signals.DismissAllNotificationsAction
import app.spritepal.rear.signals.DismissNotificationAction
import app.spritepal.rear.signals.MediaRearAction

/**
 * Process-wide entry to the kit. In `Application.onCreate`:
 *
 *     RearKit.registry.register(MyPage()).register(MyAction)
 *
 * The built-in actions are registered already: "wake" (light the rear display), "camera" (open
 * the phone's camera there; available only where that camera exists), the media controls in
 * [MediaActions] (play/pause, next, previous, seek) and dismissing one or all notifications
 * ([NotificationActions]); the last two groups are for a page's or a sheet's own controls and
 * not offered for swipes.
 */
object RearKit {
    val registry: RearRegistry = RearRegistry()
        .register(WakeRearAction)
        .register(CameraRearAction)
        .apply { MediaRearAction.ALL.forEach { register(it) } }
        .register(DismissNotificationAction)
        .register(DismissAllNotificationsAction)
}
