package com.example.shizuku_rotation

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class RotationTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        RotationModeController.syncFromSystem(this)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val mode = RotationModeController.currentMode(this)
        tile.label = "Rotation"
        val iconRes = when (mode) {
            RotationModeController.MODE_PORTRAIT -> R.drawable.tile_portrait_lock
            RotationModeController.MODE_FULL -> R.drawable.tile_mode_full
            else -> R.drawable.tile_mode_rotate
        }
        tile.icon = Icon.createWithResource(this, iconRes)
        when (mode) {
            RotationModeController.MODE_PORTRAIT -> {
                tile.subtitle = "Portrait"
                tile.state = Tile.STATE_INACTIVE
            }
            RotationModeController.MODE_FULL -> {
                tile.subtitle = "Full-rotate"
                tile.state = Tile.STATE_ACTIVE
            }
            else -> {
                tile.subtitle = "Rotate"
                tile.state = Tile.STATE_ACTIVE
            }
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!RotationModeController.hasWriteAccess(this)) {
            val pending = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
            return
        }
        RotationModeController.syncFromSystem(this)
        val next = when (RotationModeController.currentMode(this)) {
            RotationModeController.MODE_PORTRAIT -> RotationModeController.MODE_ROTATE
            RotationModeController.MODE_ROTATE -> RotationModeController.MODE_FULL
            else -> RotationModeController.MODE_PORTRAIT
        }
        RotationModeController.applyMode(this, next)
        refreshTile()
    }
}