package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AmStartTest {
    @Test
    fun ok_isLaunched() {
        assertTrue(AmStart.launched("Starting: Intent { cmp=a/b }\nStatus: ok\nLaunchState: COLD\nComplete\n"))
    }

    @Test
    fun timeout_isLaunched() {
        assertTrue(AmStart.launched("Starting: Intent { cmp=a/b }\nStatus: timeout\nLaunchState: UNKNOWN (0)\nComplete\n"))
    }

    @Test
    fun errorLine_isNotLaunched() {
        assertFalse(AmStart.launched("Starting: Intent { cmp=a/b }\nError type 3\nError: Activity class {a/b} does not exist.\n"))
    }

    @Test
    fun noStatus_isNotLaunched() {
        assertFalse(AmStart.launched("Starting: Intent { cmp=a/b }\n"))
        assertFalse(AmStart.launched(""))
    }
}
