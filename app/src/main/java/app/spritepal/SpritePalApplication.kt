package app.spritepal

import android.app.Application
import app.spritepal.feature.glance.MusicPage
import app.spritepal.feature.glance.NotificationShade
import app.spritepal.feature.pet.PetPage
import app.spritepal.rear.RearKit

/**
 * The composition root. Runs in every process of the app (the front UI's and the rear
 * display's `:rear`), so both see the same pages, sheets and actions.
 *
 * On the rear display: the creature's pixel world (the home page, with the clock in its sky), the
 * music player a swipe to its right, and over either the notifications, pulled down from the top.
 * The creature and the glance layer know nothing of each other; only this class puts them together.
 */
class SpritePalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Pages form the deck in this order; the first is the home page by default. Actions: the kit's built-in
        // ones are already there; register more here (see docs/ARCHITECTURE.md).
        RearKit.registry
            .register(PetPage())
            .register(MusicPage())
            .register(NotificationShade())
    }
}
