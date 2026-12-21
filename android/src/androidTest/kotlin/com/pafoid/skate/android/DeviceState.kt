package com.pafoid.skate.android

import android.os.BatteryManager
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry

object DeviceState {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    val ownPackage: String get() = instrumentation.targetContext.packageName

    fun read(withForeground: Boolean = false): DeviceConditions {
        val context = instrumentation.targetContext
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.getSystemService(BatteryManager::class.java)
        return DeviceConditions(
            thermalStatus = power.currentThermalStatus,
            powerSave = power.isPowerSaveMode,
            charging = battery.isCharging,
            foreground = if (withForeground) {
                FpsPreconditions.foregroundPackage(shell("dumpsys activity activities"))
            } else {
                null
            },
        )
    }

    private fun shell(command: String): String {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
    }
}
