package com.pafoid.skate.android

import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry

/**
 * Wakes the device and dismisses a swipe keyguard before a test launches the player: a phone on wireless adb is not
 * charging, so "stay awake" does not hold and the screen sleeps after its timeout; the activity then never gets a
 * surface. A PIN or pattern lock still needs the phone unlocked by hand.
 */
object ScreenAwake {
    fun wake() {
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
    }

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        // Read to the end: the command has run once its output closes
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
