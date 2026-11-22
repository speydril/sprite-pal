package app.spritepal.feature.pet.view

import app.spritepal.rear.FreshNotifications
import app.spritepal.rear.RearSignals

/**
 * What the creature makes of the phone's signals, inside its own world: it perks up (a hop and a
 * "!") when a notification arrives, and sways and hums while music plays. Showing the
 * notification or the song is not its business; the rear display's native layer does that.
 * Pure.
 */
class SignalReactions {
    private val fresh = FreshNotifications()

    /** Music is playing, as the player reports it: the creature sways to it. */
    var musicPlaying = false
        private set

    /**
     * New signals. True when a notification just arrived: the creature perks up. What is already
     * there when the page starts, or comes back unchanged, is not news ([FreshNotifications]).
     */
    fun onSignals(s: RearSignals): Boolean {
        musicPlaying = s.media?.playing == true
        return fresh.update(s.notifications).isNotEmpty()
    }
}
