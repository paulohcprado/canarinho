package com.pcestari.flowlocal.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build

object HardwareProfiler {
    data class Profile(
        val socName: String,
        val cpuCores: Int,
        val ramGb: Int,
        val optimalThreads: Int,
        val recommendedModel: String
    )

    fun analyze(context: Context): Profile {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actManager.getMemoryInfo(memInfo)
        val ramGb = ((memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)) + 0.5).toInt().coerceAtLeast(2)

        val socRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && it != "unknown" } ?: Build.HARDWARE
        } else {
            Build.HARDWARE
        }

        val upperSoc = socRaw.uppercase()
        val isFlagship = upperSoc.contains("SM8550") || upperSoc.contains("SM8650") ||
                upperSoc.contains("SM8450") || upperSoc.contains("SM8750") ||
                upperSoc.contains("TENSOR") || upperSoc.contains("MT698") ||
                upperSoc.contains("S5E99") || ramGb >= 10

        val optimalThreads = when {
            isFlagship && cores >= 8 -> 8
            cores >= 8 -> 6
            cores >= 6 -> 4
            else -> 2
        }

        val recommended = if (isFlagship && ramGb >= 8) "turbo" else "small"

        return Profile(
            socName = "$socRaw (${Build.MODEL})",
            cpuCores = cores,
            ramGb = ramGb,
            optimalThreads = optimalThreads,
            recommendedModel = recommended
        )
    }
}
