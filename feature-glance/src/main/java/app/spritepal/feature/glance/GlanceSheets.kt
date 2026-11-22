package app.spritepal.feature.glance

import app.spritepal.feature.glance.music.MusicInstance
import app.spritepal.feature.glance.shade.ShadeInstance
import app.spritepal.rear.RearSheet
import app.spritepal.rear.RearSheetHost
import app.spritepal.rear.RearSheetInstance
import app.spritepal.rear.SheetEdge

/**
 * Notifications on the rear display, pulled down from the top edge: who wrote (app and sender,
 * never the text), newest first; swipe one away or clear them all, on the phone too. A card
 * peeks in under the top edge when something arrives. Register in `Application.onCreate`.
 */
class NotificationShade : RearSheet {
    override val id = ID
    override val edge = SheetEdge.TOP
    override fun create(host: RearSheetHost): RearSheetInstance = ShadeInstance(host)

    companion object {
        const val ID = "glance.notifications"
    }
}

/**
 * What is playing, pulled up from the bottom (or opened from the now-playing pill above the
 * system's strip): cover, title and artist, progress, previous / play-pause / next.
 */
class MusicPlayer : RearSheet {
    override val id = ID
    override val edge = SheetEdge.BOTTOM
    override fun create(host: RearSheetHost): RearSheetInstance = MusicInstance(host)

    companion object {
        const val ID = "glance.music"
    }
}
