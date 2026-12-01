package org.canarinho.voice.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.canarinho.voice.MainActivity
import org.canarinho.voice.R
import org.canarinho.voice.ai.CanarinhoEngineManager
import org.canarinho.voice.util.AppLocaleManager

class CanarinhoTileService : TileService() {

    private fun loc() = AppLocaleManager.localizedContext(this)

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        if (FloatingPillService.isRunning) {
            getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean("pill_enabled", false)
                .apply()
            stopService(Intent(this, FloatingPillService::class.java))
            updateTile(active = false)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                loc().getString(R.string.tile_toast_overlay_needed),
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launchActivityAndCollapseCompat(intent)
            updateTile(active = false)
            return
        }

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            Toast.makeText(
                this,
                loc().getString(R.string.tile_toast_mic_needed),
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launchActivityAndCollapseCompat(intent)
            updateTile(active = false)
            return
        }

        val serviceIntent = Intent(this, FloatingPillService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
        updateTile(active = true)
    }

    private fun syncTileState() {
        updateTile(active = FloatingPillService.isRunning)
    }

    private fun updateTile(active: Boolean) {
        val tile = qsTile ?: return
        val localized = loc()
        tile.label = localized.getString(R.string.tile_label)
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = localized.getString(if (active) R.string.tile_active else R.string.tile_inactive)
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchActivityAndCollapseCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
