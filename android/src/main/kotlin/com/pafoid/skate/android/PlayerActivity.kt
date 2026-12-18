package com.pafoid.skate.android

import android.annotation.SuppressLint
import android.app.Activity
import android.hardware.input.InputManager
import android.os.Bundle
import android.os.PerformanceHintManager
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.android.host.AdpfFrameHint
import com.pafoid.skate.android.host.AndroidEgl
import com.pafoid.skate.android.host.AndroidPlatformHost
import com.pafoid.skate.android.input.AndroidInputRouter
import com.pafoid.skate.engine.ui.UiInsets

/**
 * The player: a full-screen surface and the game's frame thread. The activity only reports to [host]: its surface,
 * pause and resume, the back button (the game's pause menu) and the safe area. The game runs, and its GL ES context
 * lives, on the frame thread; the context survives pauses. Gamepads and touch go to the engine through [input].
 */
class PlayerActivity : Activity(), SurfaceHolder.Callback {
    lateinit var host: AndroidPlatformHost
        private set
    private var frameThread: Thread? = null
    /** Gamepads and touch, to the engine's input backend. */
    internal val input = AndroidInputRouter()

    /** The back button and gesture: the game's pause menu. */
    internal val back = OnBackInvokedCallback { host.backPressed() }

    @SuppressLint("ClickableViewAccessibility") // the touch is the game's pointer, not a click
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        host = AndroidPlatformHost(AndroidEgl(), hint = AdpfFrameHint(getSystemService(PerformanceHintManager::class.java)))
        host.onClosed = { runOnUiThread { if (!isFinishing) finish() } }
        host.dpiScale = resources.displayMetrics.density
        val view = SurfaceView(this)
        view.holder.addCallback(this)
        view.setOnTouchListener { _, event -> input.onTouch(event) }
        input.start(getSystemService(InputManager::class.java))
        view.setOnApplyWindowInsetsListener { v, insets ->
            val safe = insets.getInsets(WindowInsets.Type.displayCutout() or WindowInsets.Type.systemBars())
            host.safeArea = UiInsets(safe.left, safe.top, safe.right, safe.bottom)
            v.onApplyWindowInsets(insets)
        }
        setContentView(view)
        // A game played with a gamepad never touches the screen: without this the phone sleeps mid-game
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back)

        val game = gameFactory()
        val files = PlayerFiles(this)
        frameThread = Thread({
            try {
                host.attach()
                game.run(host, files)
            } catch (e: Throwable) {
                Log.e(TAG, "The game stopped", e)
                runOnUiThread { finish() }
            } finally {
                // A game that failed before its frame loop leaves its context behind
                host.release()
            }
        }, "skate-frame").also { it.start() }
    }

    override fun onPause() {
        super.onPause()
        host.paused()
    }

    override fun onResume() {
        super.onResume()
        host.resumed()
    }

    override fun onDestroy() {
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
        input.stop(getSystemService(InputManager::class.java))
        host.requestClose()
        frameThread?.join(CLOSE_TIMEOUT_MILLIS)
        if (frameThread?.isAlive == true) Log.w(TAG, "The frame thread is still busy after ${CLOSE_TIMEOUT_MILLIS} ms")
        frameThread = null
        super.onDestroy()
    }

    /** A pad's buttons go to the game; other keys (volume, the phone's back) to the system. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = input.onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        input.onGenericMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun surfaceCreated(holder: SurfaceHolder) {
        val frame = holder.surfaceFrame
        host.surfaceCreated(holder.surface, frame.width(), frame.height())
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = host.surfaceChanged(width, height)

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (!host.surfaceDestroyed()) Log.w(TAG, "The frame thread did not release the window in time")
    }

    companion object {
        const val TAG = "SkateGles"
        private const val CLOSE_TIMEOUT_MILLIS = 5_000L

        /** The game the next activity runs; tests put theirs here. */
        @Volatile
        var gameFactory: () -> PlayerGame = { EngineGame() }
    }
}
