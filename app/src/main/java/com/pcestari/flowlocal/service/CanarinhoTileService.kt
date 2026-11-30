package com.pcestari.flowlocal.service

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
import com.pcestari.flowlocal.MainActivity

class CanarinhoTileService : TileService() {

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
            getSharedPreferences(com.pcestari.flowlocal.ai.CanarinhoEngineManager.PREFS_NAME, MODE_PRIVATE)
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
                "Conceda permissão de sobreposição para usar a pílula flutuante.",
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
                "Conceda permissão de microfone no app Canarinho.",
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
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) "Ativa" else "Desativada"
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
