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
}

/** The input phases of a step, each on its own frame (ImGui's trickled event queue spreads them anyway). */
class UiGestures(private val input: UiInput) {
    suspend fun SequenceScope<Unit>.click(item: UiItem, button: Int) {
        input.mouseMove(item.centerX, item.centerY)
        yield(Unit)
        press(button)
    }

    suspend fun SequenceScope<Unit>.press(button: Int) {
        input.mouseButton(button, true)
        yield(Unit)
        input.mouseButton(button, false)
        yield(Unit)
    }

    suspend fun SequenceScope<Unit>.hover(item: UiItem) {
        input.mouseMove(item.centerX, item.centerY)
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
        chord(SELECT_ALL)
        input.text(step.text)
        yield(Unit)
        if (step.enter) chord(ENTER)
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
    input: UiInput,
    private val log: (String) -> Unit,
) {
    enum class State { RUNNING, DONE, FAILED }

    private class StepFailure(message: String) : RuntimeException(message)

    var state: State = State.RUNNING
        private set

    /** Steps finished; the failing step is `index + 1`. */
    var finished: Int = 0
        private set

    private val gestures = UiGestures(input)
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
                val button = if (step.button == UiStep.Button.RIGHT) 1 else 0
                click(await(step.path, step.timeout), button)
                if (step.double) press(button)
            }
            is UiStep.Hover -> hover(await(step.path, step.timeout))
            is UiStep.Type -> type(await(step.path, step.timeout), step)
            is UiStep.Drag -> drag(await(step.path, step.timeout), step)
            is UiStep.Key -> chord(step.chord)
            is UiStep.Wait -> wait(step)
            is UiStep.Expect -> expect(step)
            is UiStep.Log -> log(if (step.error) "$ERROR_PREFIX ${step.text}" else step.text)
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

    /** The one visible item [path] names, waiting up to [timeout] frames for it. */
    private suspend fun SequenceScope<Unit>.await(path: UiPath, timeout: Int): UiItem {
        var waited = 0
        var cooldown = 0
        while (true) {
            val found = path.shown(items())
            if (found.size == 1) return found.single()
            if (found.size > 1) fail("matches ${found.size} items: ${found.joinToString { it.describe() }}")
            if (waited >= timeout) fail(path.notFound(items(), timeout))
            if (path.root == UiPath.MENU && cooldown <= 0) {
                waited += openToward(path)
                cooldown = MENU_SETTLE_FRAMES
            }
            yield(Unit)
            waited++
            cooldown--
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
