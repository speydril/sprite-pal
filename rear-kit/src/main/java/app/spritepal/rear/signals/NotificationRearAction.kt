package app.spritepal.rear.signals

import app.spritepal.rear.NotificationActions
import app.spritepal.rear.R
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope

/**
 * Built-in: dismiss one notification on the phone, by its key ([NotificationActions.DISMISS]).
 * Runs in the main process, where the notification listener is ([SignalHub.dismiss]); needs no
 * shell and is not offered for swipes (a page asks for it from its own notification list).
 */
internal object DismissNotificationAction : RearAction {
    override val id = NotificationActions.DISMISS
    override val labelRes = R.string.rear_action_dismiss_notification
    override val needsShell: Boolean get() = false
    override val offeredForGestures: Boolean get() = false

    override suspend fun run(scope: RearActionScope): String = "skipped, no notification key given"

    override suspend fun run(scope: RearActionScope, argument: String?): String =
        if (argument == null) run(scope) else SignalHub.dismiss(argument)
}

/**
 * Built-in: dismiss every clearable notification the rear display was last sent
 * ([NotificationActions.DISMISS_ALL]), as "Clear" on the phone would. Takes no argument.
 */
internal object DismissAllNotificationsAction : RearAction {
    override val id = NotificationActions.DISMISS_ALL
    override val labelRes = R.string.rear_action_dismiss_all_notifications
    override val needsShell: Boolean get() = false
    override val offeredForGestures: Boolean get() = false

    override suspend fun run(scope: RearActionScope): String = SignalHub.dismissAll()
}
