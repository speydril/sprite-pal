package app.spritepal.feature.pet

import android.graphics.Color
import app.spritepal.feature.pet.view.PetView
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearPage
import app.spritepal.rear.RearPageInstance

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
        }

        override fun onDimmed(dimmed: Boolean) = view.setDimmed(dimmed)

        /** Touches on the creature are its own (tap, rub, pick up); the rest may be shell swipes. */
        override fun claimsTouch(x: Float, y: Float): Boolean = view.hitsCreature(x, y)
    }

    companion object {
        /** Key of [PetConfig] in the rear settings document. Never change it. */
        const val ID = "pet"
    }
}
