package app.spritepal.service

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.spritepal.rear.RearController

/** Quick-settings tile: pet on/off with the last used config. */
class PetTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        if (RearController.isOn(this)) {
            RearController.stop(this)
        } else {
            try {
                RearController.start(this, RearController.lastConfig(this))
            } catch (e: Exception) {
                // Starting a foreground service from a tile can be refused on some builds; fall
                // back to opening the app, where the user can start it.
                RearController.record("tile start failed: $e")
                RearController.stop(this)
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    startActivityAndCollapse(PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE))
                }
            }
        }
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        RearController.sync(this)
        tile.state = if (RearController.isOn(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
