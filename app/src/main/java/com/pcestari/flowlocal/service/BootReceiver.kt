package com.pcestari.flowlocal.service

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.pcestari.flowlocal.ai.CanarinhoEngineManager

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val prefs = context.getSharedPreferences(CanarinhoEngineManager.PREFS_NAME, Context.MODE_PRIVATE)
        val autoStartEnabled = prefs.getBoolean(CanarinhoEngineManager.KEY_AUTO_START_ON_BOOT, true)
        val pillEnabled = prefs.getBoolean("pill_enabled", true)

        if (!autoStartEnabled || !pillEnabled) {
            Log.i(TAG, "Auto-start ignorado (autoStart=$autoStartEnabled, pillEnabled=$pillEnabled)")
            return
        }

        when (action) {
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            ACTION_HTC_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                scheduleDelayedStart(context)
            }
            ACTION_DELAYED_START_PILL -> {
                startFloatingPillSafely(context)
            }
        }
    }

    private fun scheduleDelayedStart(context: Context) {
        if (!hasRequiredPermissions(context)) {
            Log.i(TAG, "Permissões ausentes no boot; agendamento ignorado")
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerIntent = Intent(context, BootReceiver::class.java).apply {
            action = ACTION_DELAYED_START_PILL
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BOOT_DELAY,
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerAt = SystemClock.elapsedRealtime() + BOOT_DELAY_MS
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            Log.i(TAG, "Canarinho agendado para iniciar 60 segundos após o boot")
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao agendar início após boot", e)
        }
    }

    private fun startFloatingPillSafely(context: Context) {
        if (FloatingPillService.isRunning) return
        if (!hasRequiredPermissions(context)) return

        try {
            val serviceIntent = Intent(context, FloatingPillService::class.java)
            ContextCompat.startForegroundService(context, serviceIntent)
            Log.i(TAG, "FloatingPillService iniciado automaticamente após atraso de 1 minuto")
        } catch (e: Exception) {
            Log.e(TAG, "Sistema bloqueou início em segundo plano após boot", e)
        }
    }

    private fun hasRequiredPermissions(context: Context): Boolean {
        val hasOverlay = Settings.canDrawOverlays(context)
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        return hasOverlay && hasMic
    }

    companion object {
        private const val TAG = "CanarinhoBootReceiver"
        private const val BOOT_DELAY_MS = 60_000L // 1 minuto de atraso após reinício
        private const val REQUEST_CODE_BOOT_DELAY = 2101
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        private const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"
        const val ACTION_DELAYED_START_PILL = "com.pcestari.flowlocal.ACTION_DELAYED_START_PILL"
    }
}
