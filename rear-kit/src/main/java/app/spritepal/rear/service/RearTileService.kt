package app.spritepal.rear.service

import android.app.PendingIntent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.spritepal.rear.RearController

/** Quick-settings tile: rear panel on/off with the last saved settings. */
internal class RearTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        if (PanelState.isOn(this)) {
            RearController.stop(this)
        } else {
            try {
                RearController.start(this, RearController.savedConfig(this))
            } catch (e: Exception) {
                // Starting a foreground service from a tile can be refused on some builds; fall
                // back to opening the app, where the user can start it.
                RearLog.record("tile start failed: $e")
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
        tile.state = if (PanelState.isOn(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
