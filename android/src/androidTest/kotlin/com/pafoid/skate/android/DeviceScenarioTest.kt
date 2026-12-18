package com.pafoid.skate.android

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.EngineGame
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogEntry
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputTimeline
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Plays a scenario file (docs/scenarios.md) on the phone: the test APK's FeatureShowcase pack in real time for
 * the scenario's `seconds`, its input timeline on the input system, then its windowed expectations. Beside the frame
 * rate it reports the phone's state (charging, thermal status, battery saver, the app in front), sampled every second
 * and at both ends: a busy phone's fps is "not valid" and its `fpsLow1` check is skipped ([DeviceScenarioReport]).
 * The report is logcat lines prefixed `[device-scenario]`; the test fails when a check fails.
 *
 * Instrumentation arguments: `scenario`, a path on the device (an input file it names is read next to it), default the
 * bundled `scenarios/showcase.scenario.json`; `pack`, a pack among the test APK's assets, default `showcase.bin`.
 */
@RunWith(AndroidJUnit4::class)
class DeviceScenarioTest {
    private val record = Record()
    private var activity: ActivityScenario<PlayerActivity>? = null

    @After
    fun tearDown() {
        runCatching { activity?.close() }
        PlayerActivity.gameFactory = { EngineGame() }
        record.release()
    }

    @Test
    fun theScenario_playsOnTheDevice_andReportsThePhoneStateBesideItsFrameRate() {
        val args = InstrumentationRegistry.getArguments()
        val path = args.getString(SCENARIO_ARG)
        val testApk = InstrumentationRegistry.getInstrumentation().context
        val (file, scenario) = if (path != null) {
            val dir = path.substringBeforeLast('/', "")
            path to DeviceScenario.parse(checkNotNull(shell("cat $path")) { "no scenario at $path" }, path) {
                shell("cat ${if (dir.isEmpty()) it else "$dir/$it"}")
            }
        } else {
            val asset = "scenarios/$DEFAULT_SCENARIO"
            asset to DeviceScenario.parse(testApk.assets.open(asset).use { it.readBytes().decodeToString() }, asset) {
                runCatching { testApk.assets.open("scenarios/$it").use { s -> s.readBytes().decodeToString() } }
                    .getOrNull()
            }
        }
        val pack = args.getString(PACK_ARG) ?: DEFAULT_PACK
        record.input = scenario.input
        PlayerActivity.gameFactory = {
            EngineGame(
                openPack = { PlayerFiles(testApk).openPack(pack) },
                readScriptAsset = { _, p -> PlayerFiles(testApk).readAsset(p) },
                onFrame = record::frame,
            )
        }
        ScreenAwake.wake()
        activity = ActivityScenario.launch(PlayerActivity::class.java)

        val report = play(scenario, file)
        report.lines.forEach { Log.i(PlayerActivity.TAG, it) }
        assertTrue("${report.lines.first()} (the ${DeviceScenarioReport.TAG} lines say which check)", report.passed)
    }

    private fun play(scenario: DeviceScenario, file: String): DeviceScenarioReport {
        val run = FpsPreconditions(DeviceState.ownPackage).run()
        val started = await(LOAD_TIMEOUT_MS) { record.frames > 0 }
        if (!started) return report(scenario, file, run, "no frame within ${LOAD_TIMEOUT_MS / 1000} s of the launch")
        run.sample(DeviceState.read(withForeground = true))
        val end = System.nanoTime() + (scenario.seconds * 1e9).toLong()
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000L
            if (left <= 0) break
            Thread.sleep(minOf(left, STATE_SAMPLE_MS))
            run.sample(DeviceState.read())
        }
        record.recording = false
        run.sample(DeviceState.read(withForeground = true))
        val scene = record.sceneName
        val failure = scenario.scene?.takeIf { it != scene }
            ?.let { "scene '$it': a device run plays the pack's default scene ('$scene')" }
        return report(scenario, file, run, failure)
    }

    private fun report(scenario: DeviceScenario, file: String, run: FpsRun, failure: String?) = DeviceScenarioReport(
        scenario, file, run, FrameRates.of(record.times, record.recorded), record.gles, record.gles32,
        record.logs(), failure, record.unknownActions,
    )

    private fun await(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(POLL_MS)
        }
        return condition()
    }

    private fun shell(command: String): String? {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        val text = ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
        return text.takeUnless { it.isEmpty() || it.startsWith("cat: ") }
    }

    /** What the frame thread saw: present times from the first frame, the scene and the engine's log. */
    private class Record {
        val times = LongArray(MAX_FRAMES)

        @Volatile var frames = 0

        @Volatile var recorded = 0

        @Volatile var recording = true

        @Volatile var input: InputTimeline? = null

        @Volatile var unknownActions: List<String> = emptyList()

        @Volatile var sceneName: String? = null

        @Volatile var gles = "?"

        @Volatile var gles32 = false

        @Volatile private var engine: Engine? = null

        fun frame(frame: EngineGame.Frame) {
            if (frames == 0) {
                engine = frame.engine
                sceneName = frame.engine.sceneManager.currentScene?.name
                val version = GlesVersion.parse(frame.device.caps.version)
                gles = version?.toString() ?: frame.device.caps.version
                gles32 = (version ?: GlesVersion.MINIMUM) >= GlesVersion.FULL
                input?.let { timeline ->
                    val system = frame.engine.systemManager.getSystem<InputSystem>()
                    unknownActions = system?.playTimeline(timeline) ?: listOf("(no input system)")
                }
            }
            frames++
            if (recording && recorded < MAX_FRAMES) times[recorded++] = System.nanoTime()
        }

        /** The engine's log so far; the queue is thread-safe. */
        fun logs(): List<LogEntry> = engine?.logger?.logs?.toList().orEmpty()

        fun release() {
            engine = null
            input = null
        }
    }

    private companion object {
        const val SCENARIO_ARG = "scenario"
        const val PACK_ARG = "pack"
        const val DEFAULT_SCENARIO = "showcase.scenario.json"
        const val DEFAULT_PACK = "showcase.bin"

        /** As ShowcasePlayerTest: a cold emulator loads the showcase slowly. */
        const val LOAD_TIMEOUT_MS = 300_000L
        const val STATE_SAMPLE_MS = 1_000L
        const val POLL_MS = 100L

        /** 120 s at 120 fps: [DeviceScenario.MAX_SECONDS] on the fastest phones. */
        const val MAX_FRAMES = 16_384
    }
}
