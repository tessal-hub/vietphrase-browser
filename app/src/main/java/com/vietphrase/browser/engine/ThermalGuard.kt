package com.vietphrase.browser.engine

import android.content.Context
import android.os.Build
import android.os.PowerManager

enum class ThermalLevel {
    NORMAL,
    MODERATE,
    SEVERE
}

/**
 * Lightweight thermal guard for on-device LLM inference.
 * Adds adaptive cooldowns & caps thread count when Android reports elevated skin temperature.
 */
object ThermalGuard {

    fun currentLevel(context: Context?): ThermalLevel {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ThermalLevel.NORMAL
        }
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return ThermalLevel.NORMAL
            when (pm.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_SEVERE,
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.SEVERE
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
                else -> ThermalLevel.NORMAL
            }
        } catch (_: Throwable) {
            ThermalLevel.NORMAL
        }
    }

    fun recommendedCooldownMs(level: ThermalLevel): Long = when (level) {
        ThermalLevel.NORMAL -> 0L
        ThermalLevel.MODERATE -> 650L
        ThermalLevel.SEVERE -> 2500L
    }

    fun recommendedThreads(requested: Int, level: ThermalLevel): Int {
        val safeReq = requested.coerceAtLeast(1)
        return when (level) {
            ThermalLevel.NORMAL -> safeReq
            ThermalLevel.MODERATE -> safeReq.coerceAtMost(3)
            ThermalLevel.SEVERE -> safeReq.coerceAtMost(2)
        }
    }
}
