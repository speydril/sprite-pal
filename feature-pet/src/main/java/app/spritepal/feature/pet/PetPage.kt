package app.spritepal.feature.pet

import android.graphics.Color
import app.spritepal.feature.pet.view.PetView
import app.spritepal.rear.NotificationActions
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearPage
import app.spritepal.rear.RearPageInstance
import app.spritepal.rear.RearSignals
import app.spritepal.rear.ShellGesture

/** The creature, full screen on the rear display. Its settings are a [PetConfig]. */
class PetPage : RearPage {
    override val id = ID

    override fun create(host: RearHost): RearPageInstance = Instance(PetView(host.context), host)

    private class Instance(override val view: PetView, host: RearHost) : RearPageInstance {
        init {
            view.setBackgroundColor(Color.BLACK)
            view.setRearFacing(true)
            // The strip's buttons: the media session lives in the main process.
            view.onMediaAction = { id -> host.requestAction(id) }
            // Swiped away in the list: dismissed on the phone, by the listener in the main process.
            view.onDismissNotification = { key -> host.requestAction(NotificationActions.DISMISS, key) }
        }

        override fun onConfig(json: String?) = view.setConfig(PetConfig.fromJson(json))

        override fun onGeometry(geometry: RearGeometry?) {
            // The creature keeps out of the lens column and the Back band; scenery still draws there.
            view.setKeepOut(geometry?.lensRightPx ?: 0, geometry?.backBandPx ?: 0)
            view.setReserved(geometry?.bottomStripPx ?: 0, geometry?.cornerRadiusPx ?: 0)
        }

        /** Clock, notifications and music, drawn into the creature's world. */
        override fun onSignals(signals: RearSignals) = view.setSignals(signals)

        override fun onDimmed(dimmed: Boolean) = view.setDimmed(dimmed)

        /**
         * Touches on the creature (tap, rub, pick up), the tray, the strip's buttons, and all of
         * them while the notification list is open, are its own; the rest may be shell swipes.
         */
        override fun claimsTouch(x: Float, y: Float): Boolean = view.claimsTouch(x, y)

        /** While the notification list is open, every touch is its own: a row flicked away is no camera swipe. */
        override fun claimsTouchExclusively(x: Float, y: Float): Boolean = view.listOpen

        /** A swipe ran an action (the camera takes a moment to appear): look that way and hop. */
        override fun onGestureAction(gesture: ShellGesture, actionId: String) =
            view.notice(towardLeft = gesture == ShellGesture.SWIPE_LEFT)
    }

    companion object {
        /** Key of [PetConfig] in the rear settings document. Never change it. */
        const val ID = "pet"
    }
}
