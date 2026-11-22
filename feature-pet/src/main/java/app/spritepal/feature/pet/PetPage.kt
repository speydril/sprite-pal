package app.spritepal.feature.pet

import android.graphics.Color
import app.spritepal.feature.pet.view.PetView
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearPage
import app.spritepal.rear.RearPageInstance
import app.spritepal.rear.RearSignals
import app.spritepal.rear.ShellGesture

/** The creature, full screen on the rear display. Its settings are a [PetConfig]. */
class PetPage : RearPage {
    override val id = ID

    override fun create(host: RearHost): RearPageInstance = Instance(PetView(host.context))

    private class Instance(override val view: PetView) : RearPageInstance {
        init {
            view.setBackgroundColor(Color.BLACK)
            view.setRearFacing(true)
        }

        override fun onConfig(json: String?) = view.setConfig(PetConfig.fromJson(json))

        override fun onGeometry(geometry: RearGeometry?) {
            // The creature keeps out of the lens column and the Back band; scenery still draws there.
            view.setKeepOut(geometry?.lensRightPx ?: 0, geometry?.backBandPx ?: 0)
            view.setCorner(geometry?.cornerRadiusPx ?: 0)
        }

        /** The clock in the sky, and what the creature reacts to (a perk-up, swaying to music). */
        override fun onSignals(signals: RearSignals) = view.setSignals(signals)

        override fun onDimmed(dimmed: Boolean) = view.setDimmed(dimmed)

        /** Under a sheet the creature holds still: nobody sees it move through the frosting. */
        override fun onCovered(covered: Boolean) = view.setCovered(covered)

        /** Touches on the creature (tap, rub, pick up) are its own; the rest may be shell swipes. */
        override fun claimsTouch(x: Float, y: Float): Boolean = view.claimsTouch(x, y)

        /** A swipe ran an action (the camera takes a moment to appear): look that way and hop. */
        override fun onGestureAction(gesture: ShellGesture, actionId: String) =
            view.notice(towardLeft = gesture == ShellGesture.SWIPE_LEFT)
    }

    companion object {
        /** Key of [PetConfig] in the rear settings document. Never change it. */
        const val ID = "pet"
    }
}
