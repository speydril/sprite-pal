package app.spritepal

import android.app.Application
import app.spritepal.feature.pet.PetPage
import app.spritepal.rear.RearKit

/**
 * The composition root. Runs in every process of the app (the front UI's and the rear
 * display's `:rear`), so both see the same pages and actions.
 */
class SpritePalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // The first page registered is the one shown by default. Actions: the kit's built-in
        // ones are already there; register more here (see docs/ARCHITECTURE.md).
        RearKit.registry.register(PetPage())
    }
}
