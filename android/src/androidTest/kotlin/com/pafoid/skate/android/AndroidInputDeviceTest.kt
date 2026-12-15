package com.pafoid.skate.android

import android.hardware.input.InputManager
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.android.input.AndroidGamepadMap
import com.pafoid.skate.android.input.AndroidInput
import com.pafoid.skate.android.input.AndroidInputBackend
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.input.InputBackend
import com.pafoid.skate.engine.input.InputBackends
import com.pafoid.skate.engine.input.InputProvider
import com.pafoid.skate.engine.input.ViewRect
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch

/**
 * Android's own event objects through the player activity into the engine's input, read as the engine's frame does
 * (an `InputProvider` on the Android backend). The game is held so the test thread is the only frame thread. The
 * emulator has no gamepad to plug, so the pad is one that sends input without having been announced, and unplugging
 * goes through the activity's device listener.
 */
@RunWith(AndroidJUnit4::class)
class AndroidInputDeviceTest {
    private val hold = CountDownLatch(1)
    private lateinit var scenario: ActivityScenario<PlayerActivity>
    private lateinit var input: InputProvider

    @Before
    fun setUp() {
        PlayerActivity.gameFactory = { PlayerGame { _, _ -> hold.await() } }
        ScreenAwake.wake()
        scenario = ActivityScenario.launch(PlayerActivity::class.java)
        input = InputProvider(LoggerService(), AndroidInputBackend(AndroidInput.state)).also {
            it.attach()
            it.initializeGamepad()
        }
        frame()
    }

    @After
    fun tearDown() {
        hold.countDown()
        runCatching { scenario.close() }
        PlayerActivity.gameFactory = { EngineGame() }
    }

    private fun frame() {
        input.endFrame()
        input.refreshGamepadState()
    }

    private fun onActivity(block: (PlayerActivity) -> Unit) = scenario.onActivity(block)

    @Test
    fun theEngine_findsTheAndroidBackend() {
        val backend: InputBackend = InputBackends.create()
        assertTrue("registered as the InputBackend service: ${backend::class}", backend is AndroidInputBackend)
    }

    @Test
    fun theConnectedDevices_onlyPadsTakeASlot() {
        val manager = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(InputManager::class.java)!!
        val devices = manager.inputDeviceIds.toList().mapNotNull { InputDevice.getDevice(it) }
        Log.i(PlayerActivity.TAG, "Input devices: " + devices.joinToString { "${it.name} (${it.id}, 0x${it.sources.toString(16)})" })
        val pads = devices.filter { AndroidGamepadMap.isGamepad(it.sources) }
        for (jid in 0 until AndroidInput.state.slots) {
            val id = AndroidInput.state.deviceId(jid) ?: continue
            assertTrue("slot $jid holds device $id, a pad", pads.any { it.id == id })
        }
        assertEquals(pads.size, (0 until AndroidInput.state.slots).count { input.isJoystickPresent(it) })
    }

    @Test
    fun padKeysAndAxes_reachTheEngineGamepad_andUnpluggingDisconnects() {
        val pad = FAKE_PAD
        val now = SystemClock.uptimeMillis()
        val keySource = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_KEYBOARD
        var consumed = false
        onActivity {
            consumed = it.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 0, 0, pad, 0, 0, keySource))
            it.dispatchGenericMotionEvent(stick(now, pad, x = 0.5f, hatY = -1f, rTrigger = 1f))
        }
        assertTrue("the player takes a pad's button", consumed)
        frame()
        val jid = (0 until AndroidInput.state.slots).first { AndroidInput.state.deviceId(it) == pad }
        assertTrue(input.buttonBeginPress(jid, GamepadConstants.BUTTON_A))
        assertEquals(0.5f, input.getAxis(jid, GamepadConstants.AXIS_LEFT_X), 1e-4f)
        assertEquals(1f, input.getAxis(jid, GamepadConstants.AXIS_RIGHT_TRIGGER), 1e-4f)
        assertTrue("hat up is D-pad up", input.buttonPressed(jid, GamepadConstants.BUTTON_DPAD_UP))

        onActivity { it.dispatchKeyEvent(KeyEvent(now, now + 16, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A, 0, 0, pad, 0, 0, keySource)) }
        frame()
        assertFalse(input.buttonPressed(jid, GamepadConstants.BUTTON_A))

        onActivity { it.input.onInputDeviceRemoved(pad) }
        frame()
        assertFalse("unplugged", input.isJoystickPresent(jid))
    }

    @Test
    fun aKeyboardKey_isLeftToTheSystem() {
        var consumed = true
        val now = SystemClock.uptimeMillis()
        onActivity {
            consumed = it.dispatchKeyEvent(
                KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD),
            )
        }
        assertFalse(consumed)
    }

    @Test
    fun aTouch_isTheLeftMouseButtonWhereTheFingerIs() {
        input.mouseListener.setViewRect(ViewRect(0f, 0f, 4000f, 4000f))
        val now = SystemClock.uptimeMillis()
        onActivity { it.window.decorView.dispatchTouchEvent(touch(now, MotionEvent.ACTION_DOWN, 200f, 100f)) }
        frame()
        assertTrue(input.leftMouseButtonBeginPress())
        assertEquals(200f, input.getMouseViewPos().x, 1f)

        onActivity { it.window.decorView.dispatchTouchEvent(touch(now, MotionEvent.ACTION_UP, 200f, 100f)) }
        frame()
        assertFalse(input.isLeftMouseButtonDown())
    }

    private fun touch(downTime: Long, action: Int, x: Float, y: Float): MotionEvent =
        MotionEvent.obtain(downTime, downTime + 10, action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }

    private fun stick(time: Long, deviceId: Int, x: Float, hatY: Float, rTrigger: Float): MotionEvent {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_UNKNOWN })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                setAxisValue(MotionEvent.AXIS_X, x)
                setAxisValue(MotionEvent.AXIS_HAT_Y, hatY)
                setAxisValue(MotionEvent.AXIS_RTRIGGER, rTrigger)
            },
        )
        return MotionEvent.obtain(time, time, MotionEvent.ACTION_MOVE, 1, properties, coords, 0, 0, 1f, 1f, deviceId, 0, InputDevice.SOURCE_JOYSTICK, 0)
    }

    private companion object {
        /** A device id no real device has on the emulator. */
        const val FAKE_PAD = 4242
    }
}
