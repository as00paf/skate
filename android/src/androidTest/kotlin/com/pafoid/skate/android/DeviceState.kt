package com.pafoid.skate.android

import android.media.AudioManager
import android.os.BatteryManager
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry

object DeviceState {
    private const val HOME_INTENT = "-a android.intent.action.MAIN -c android.intent.category.HOME"

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    val ownPackage: String get() = instrumentation.targetContext.packageName

    fun read(withForeground: Boolean = false): DeviceConditions {
        val context = instrumentation.targetContext
        val power = context.getSystemService(PowerManager::class.java)
        val battery = context.getSystemService(BatteryManager::class.java)
        val activities = if (withForeground) shell("dumpsys activity activities") else null
        return DeviceConditions(
            thermalStatus = power.currentThermalStatus,
            powerSave = power.isPowerSaveMode,
            charging = battery.isCharging,
            foreground = activities?.let(FpsPreconditions::foregroundPackage),
            pinned = activities?.let(FpsPreconditions::pinnedPackages).orEmpty(),
        )
    }

    fun inUseBy(): String? {
        val context = instrumentation.targetContext
        val activities = shell("dumpsys activity activities")
        val pinned = FpsPreconditions.pinnedPackages(activities).firstOrNull()
        return when {
            context.getSystemService(AudioManager::class.java).isMusicActive -> "audio playing"
            pinned != null -> "$pinned in picture-in-picture"
            !context.getSystemService(PowerManager::class.java).isInteractive -> null
            else -> appInFront(FpsPreconditions.foregroundPackage(activities))
        }
    }

    private fun appInFront(front: String): String? {
        val home = shell("cmd package resolve-activity --brief $HOME_INTENT").trim().lines().last().substringBefore('/')
        val free = front == FpsPreconditions.NOTHING_RESUMED || front == home || front.startsWith(ownPackage)
        return if (free) null else front
    }

    private fun shell(command: String): String {
        val output = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
    }
}
