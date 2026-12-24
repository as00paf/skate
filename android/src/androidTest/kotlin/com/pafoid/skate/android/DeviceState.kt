package com.pafoid.skate.android

import android.app.KeyguardManager
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.TimeUnit

object DeviceState {
    private const val HOME_INTENT = "-a android.intent.action.MAIN -c android.intent.category.HOME"

    private const val SILENCE_SECONDS = 10L
    private const val SILENCE_POLL_MS = 100L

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

    val debuggable: Boolean
        get() = instrumentation.targetContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun asleepOrLocked(): String? {
        val context = instrumentation.targetContext
        return when {
            !context.getSystemService(PowerManager::class.java).isInteractive -> "the screen is off"
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked -> "the phone is locked"
            else -> null
        }
    }

    fun notFree(): String? = inUseBy() ?: "charging".takeIf { !isEmulator && read().charging }

    fun awaitSilence() {
        val audio = instrumentation.targetContext.getSystemService(AudioManager::class.java)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SILENCE_SECONDS)
        while (audio.isMusicActive && System.nanoTime() < deadline) Thread.sleep(SILENCE_POLL_MS)
    }

    private val isEmulator: Boolean get() = Build.HARDWARE in setOf("ranchu", "goldfish")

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
