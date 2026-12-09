package com.iris.mini.ui

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.iris.mini.voice.SessionBus
import com.iris.mini.voice.VoiceSessionService

/**
 * Quick Settings tile: start or stop a session without opening the app (plan section 4.11).
 *
 * A tile click counts as user interaction, so starting the microphone foreground service
 * from here is allowed on Android 12+.
 */
class IrisTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        paint()
    }

    override fun onClick() {
        super.onClick()
        val active = isActive()
        if (active) {
            VoiceSessionService.stop(this)
        } else {
            VoiceSessionService.start(this)
        }
        paint(!active)
    }

    private fun isActive(): Boolean {
        val state = SessionBus.state.value
        return state == SessionBus.State.Live || state == SessionBus.State.Connecting
    }

    private fun paint(override: Boolean? = null) {
        val tile = qsTile ?: return
        val active = override ?: isActive()
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "IRIS"
        tile.updateTile()
    }
}
