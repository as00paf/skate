package com.pafoid.skate.editor.automation

/**
 * Where a [UiScriptRunner] sends its input: ImGui's event queue (and the engine's keys) in the editor, a fake in
 * tests.
 */
interface UiInput {
    fun mouseMove(x: Float, y: Float)

    /** [button]: 0 left, 1 right. */
    fun mouseButton(button: Int, down: Boolean)

    /** A GLFW key code; [mods] is GLFW's modifier mask while the key changes. */
    fun key(key: Int, down: Boolean, mods: Int)

    fun text(text: String)

    /** Starts watching for a consumer of the keys sent next. */
    fun watchKeys() {}

    /** True when an editor shortcut or a widget that wants the keyboard took a key since [watchKeys]. */
    fun keysConsumed(): Boolean = true

    fun textFocused(): Boolean = true

    fun appOrigin(): UiStep.Point = UiStep.Point(0f, 0f)

    fun shot(name: String): Boolean = false

    /** Brings the dock tab of the window with the ImGui ID part [key] to the front. */
    fun focusWindow(key: String) {}
}

/** The input phases of a step, each on its own frame (ImGui's trickled event queue spreads them anyway). */
class UiGestures(private val input: UiInput) {
    suspend fun SequenceScope<Unit>.click(
        item: UiItem,
        button: Int,
        at: UiStep.Point = UiStep.Point.CENTER,
        mods: UiKeys.Modifiers = UiKeys.Modifiers.NONE,
    ) {
        clickAt(item.minX + (item.maxX - item.minX) * at.x, item.minY + (item.maxY - item.minY) * at.y, button, mods)
    }

    suspend fun SequenceScope<Unit>.clickAt(x: Float, y: Float, button: Int, mods: UiKeys.Modifiers) {
        input.mouseMove(x, y)
        mods.keys.forEach { input.key(it, true, mods.mods) }
        yield(Unit)
        press(button)
        if (mods.keys.isNotEmpty()) {
            mods.keys.asReversed().forEach { input.key(it, false, 0) }
            yield(Unit)
        }
    }

    suspend fun SequenceScope<Unit>.press(button: Int) {
        input.mouseButton(button, true)
        yield(Unit)
        input.mouseButton(button, false)
        yield(Unit)
    }

    fun focus(key: String) = input.focusWindow(key)

    suspend fun SequenceScope<Unit>.hover(item: UiItem, at: UiStep.Point = UiStep.Point.CENTER) {
        input.mouseMove(item.minX + (item.maxX - item.minX) * at.x, item.minY + (item.maxY - item.minY) * at.y)
        yield(Unit)
    }

    suspend fun SequenceScope<Unit>.drag(item: UiItem, step: UiStep.Drag) {
        input.mouseMove(item.centerX, item.centerY)
        yield(Unit)
        input.mouseButton(0, true)
        yield(Unit)
        for (f in 1..step.frames) {
            val t = f.toFloat() / step.frames
            input.mouseMove(item.centerX + step.dx * t, item.centerY + step.dy * t)
            yield(Unit)
        }
        input.mouseButton(0, false)
        yield(Unit)
    }

    suspend fun SequenceScope<Unit>.chord(chord: UiKeys.Chord) {
        chord.modifiers.forEach { input.key(it, true, chord.mods) }
        input.key(chord.key, true, chord.mods)
        yield(Unit)
        input.key(chord.key, false, chord.mods)
        chord.modifiers.asReversed().forEach { input.key(it, false, 0) }
        yield(Unit)
    }

    /** A double click: a drag field (an inspector number) only opens its text input on one; a text field is fine. */
    suspend fun SequenceScope<Unit>.type(item: UiItem, step: UiStep.Type) {
        click(item, 0)
        press(0)
        typeFocused(step.text, step.enter)
    }

    suspend fun SequenceScope<Unit>.typeFocused(text: String, enter: Boolean) {
        chord(SELECT_ALL)
        input.text(text)
        yield(Unit)
        if (enter) chord(ENTER)
    }

    private companion object {
        val SELECT_ALL = UiKeys.parse("ctrl+a")
        val ENTER = UiKeys.parse("enter")
    }
}

/**
 * Plays a [UiScript] against the editor, one input phase per frame: call [frame] once per frame, before ImGui's new
 * frame, with the items of the frame just drawn. Each step waits for its item, acts (move, then press, then release
 * on the next frames), then waits one more frame. The first failure stops the script.
 *
 * A `menu/...` path whose item is not drawn yet opens the menus on its way: the deepest part of the path that shows
 * is clicked (the hamburger button, then each menu), a few frames apart.
 */
class UiScriptRunner(
    private val script: UiScript,
    private val items: () -> List<UiItem>,
    private val input: UiInput,
    private val reveal: (UiPath?) -> Unit = {},
    private val log: (String) -> Unit,
) {
    enum class State { RUNNING, DONE, FAILED }

    internal class StepFailure(message: String) : RuntimeException(message)

    var state: State = State.RUNNING
        private set

    /** Steps finished; the failing step is `index + 1`. */
    var finished: Int = 0
        private set

    private val gestures = UiGestures(input)
    private val rawSteps = UiRawStepPlayer(input, gestures, items, ::checkNotCovered, log)
    private var dt = 0f
    private var stepFrames = 0
    private val total = script.steps.size
    private val frames: Iterator<Unit> = sequence {
        for ((i, step) in script.steps.withIndex()) {
            stepFrames = 0
            run(step)
            yield(Unit) // A frame between steps.
            finished = i + 1
            log("ok ${i + 1}/$total ${step.describe()} ($stepFrames frames)")
        }
    }.iterator()

    init {
        log("start: $total steps")
        if (total == 0) finish()
    }

    /** Advances the script by one frame; [dt] is the last frame's duration in seconds. */
    fun frame(dt: Float) {
        if (state != State.RUNNING) return
        this.dt = dt
        stepFrames++
        try {
            if (frames.hasNext()) frames.next() else finish()
        } catch (e: StepFailure) {
            val step = script.steps[finished]
            state = State.FAILED
            log("FAIL ${finished + 1}/$total ${step.describe()} (line ${step.line}): ${e.message}")
            log("failed at ${finished + 1}/$total")
        }
    }

    private fun finish() {
        state = State.DONE
        log("done $finished/$total")
    }

    private suspend fun SequenceScope<Unit>.run(step: UiStep) = with(gestures) {
        when (step) {
            is UiStep.Click -> {
                val button = step.button.ordinal
                click(await(step.path, step.timeout, covered = true), button, step.at, step.mods)
                if (step.double) press(button)
            }
            is UiRawStep -> with(rawSteps) { run(step) }
            is UiStep.Hover -> hover(await(step.path, step.timeout, covered = true), step.at)
            is UiStep.Type -> type(await(step.path, step.timeout, covered = true), step)
            is UiStep.Drag -> drag(await(step.path, step.timeout, covered = true), step)
            is UiStep.Tab -> focus(step.window)
            is UiStep.Key -> pressKey(step)
            is UiStep.Wait -> wait(step)
            is UiStep.Expect -> expect(step)
            is UiStep.Log -> log(step.logged)
        }
    }

    private suspend fun SequenceScope<Unit>.pressKey(step: UiStep.Key) {
        input.watchKeys()
        with(gestures) { chord(step.chord) }
        if (!input.keysConsumed()) {
            fail("nothing handled key ${step.chord.text}: no editor shortcut or focused widget took it")
        }
    }

    private suspend fun SequenceScope<Unit>.wait(step: UiStep.Wait) {
        when {
            step.path != null -> await(step.path, step.timeout)
            step.frames != null -> repeat(step.frames) { yield(Unit) }
            else -> {
                var waited = 0f
                while (waited < step.seconds!!) {
                    yield(Unit)
                    waited += dt
                }
            }
        }
    }

    private suspend fun SequenceScope<Unit>.expect(step: UiStep.Expect) {
        if (!step.visible) {
            var waited = 0
            while (step.path.shown(items()).isNotEmpty()) {
                if (waited++ >= step.timeout) fail("still shows after ${step.timeout} frames")
                yield(Unit)
            }
            return
        }
        val item = await(step.path, step.timeout)
        val text = step.text ?: return
        if (!item.shows(text)) fail("shows '${item.value ?: item.node.plainText}', not '$text'")
    }

    /**
     * The one visible item [path] names, waiting up to [timeout] frames for it. An item drawn but clipped (below the
     * fold of a scrolling list) is scrolled into view; with [covered], an item under an open modal fails the step.
     */
    private suspend fun SequenceScope<Unit>.await(path: UiPath, timeout: Int, covered: Boolean = false): UiItem {
        var waited = 0
        var cooldown = 0
        try {
            while (true) {
                val found = path.shown(items())
                if (found.size == 1) return found.single().also { if (covered) checkNotCovered(it) }
                if (found.size > 1) fail("matches ${found.size} items: ${found.joinToString { it.describe() }}")
                reveal(path.takeIf { path.find(items()).size == 1 })
                if (waited >= timeout) fail(path.notFound(items(), timeout))
                if (path.root == UiPath.MENU && cooldown <= 0) {
                    waited += openToward(path)
                    cooldown = MENU_SETTLE_FRAMES
                }
                yield(Unit)
                waited++
                cooldown--
            }
        } finally {
            reveal(null)
        }
    }

    private fun checkNotCovered(item: UiItem) {
        val modalKey = items().firstOrNull { it.node.keys.contains(UiNode.MODAL) }?.scope?.first()?.keys?.first()
            ?: return
        val root = item.scope.firstOrNull() ?: return
        if (root.keys != listOf(UiPath.POPUP) && item.scope.none { it.matches(modalKey) }) {
            fail("${item.describe()} is covered by the open modal '$modalKey'; close it first")
        }
    }

    /** Clicks the deepest shown part of a `menu/...` [path]; returns the frames it took (0 when nothing shows). */
    private suspend fun SequenceScope<Unit>.openToward(path: UiPath): Int {
        var prefix = path.parent()
        while (prefix != null) {
            val found = prefix.shown(items())
            if (found.size == 1) {
                with(gestures) { click(found.single(), 0) }
                return CLICK_FRAMES
            }
            prefix = prefix.parent()
        }
        return 0
    }

    private fun fail(message: String): Nothing = throw StepFailure(message)

    companion object {
        /** The tag at the start of every script line in the log, which the run lane collects. */
        const val LOG_TAG = "[editor-script]"
        const val ERROR_PREFIX = "ERROR"

        private const val MENU_SETTLE_FRAMES = 4
        private const val CLICK_FRAMES = 3
    }
}
