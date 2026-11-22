package app.spritepal

import android.app.Application
import app.spritepal.feature.glance.MusicPlayer
import app.spritepal.feature.glance.NotificationShade
import app.spritepal.feature.pet.PetPage
import app.spritepal.rear.RearKit

/**
 * The composition root. Runs in every process of the app (the front UI's and the rear
 * display's `:rear`), so both see the same pages, sheets and actions.
 *
 * Two layers on the rear display: the creature's pixel world (the page, with the clock in its sky)
 * and, over it, the native glance layer (sheets: notifications from the top, music from the
 * bottom). They know nothing of each other; only this class puts them together.
 */
class SpritePalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The first page registered is the one shown by default. Actions: the kit's built-in
        // ones are already there; register more here (see docs/ARCHITECTURE.md).
        RearKit.registry
            .register(PetPage())
            .register(NotificationShade())
            .register(MusicPlayer())
    }
}
