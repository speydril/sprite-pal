package app.spritepal.feature.glance

import app.spritepal.feature.glance.music.MusicPageInstance
import app.spritepal.feature.glance.shade.ShadeInstance
import app.spritepal.rear.PanelConfig
import app.spritepal.rear.RearHost
import app.spritepal.rear.RearPage
import app.spritepal.rear.RearPageInstance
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
 * The music player, a page of its own in the deck: cover, title and artist, progress, previous /
 * play-pause / next for whatever is playing on the phone. In the deck while the user has music
 * on the panel at all ([app.spritepal.rear.PanelInfo.music]). Register in `Application.onCreate`,
 * after the home page.
 */
class MusicPage : RearPage {
    override val id = ID
    override fun inDeck(panel: PanelConfig): Boolean = panel.info.music
    override fun create(host: RearHost): RearPageInstance = MusicPageInstance(host)

    companion object {
        const val ID = "glance.music"
    }
}
