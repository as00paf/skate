package com.pafoid.skate.editor.automation

interface UiInput {
    fun mouseMove(x: Float, y: Float)

    fun mouseButton(button: Int, down: Boolean)

    fun key(key: Int, down: Boolean, mods: Int)

    fun text(text: String)

    fun watchKeys() {}

    fun keysConsumed(): Boolean = true

    fun textFocused(): Boolean = true

    fun appOrigin(): UiStep.Point = UiStep.Point(0f, 0f)

    fun shot(name: String): Boolean = false

    fun focusWindow(key: String) {}
}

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

class UiScriptRunner(
    private val script: UiScript,
    private val items: () -> List<UiItem>,
    private val input: UiInput,
    reveal: (UiPath?) -> Unit = {},
    private val ready: () -> Boolean = { true },
    private val log: (String) -> Unit,
) {
    enum class State { RUNNING, DONE, FAILED }

    internal class StepFailure(message: String) : RuntimeException(message)

    var state: State = State.RUNNING
        private set

    var finished: Int = 0
        private set

    private val gestures = UiGestures(input)
    private val finder = UiItemFinder(items, gestures, reveal)
    private val rawSteps = UiRawStepPlayer(input, gestures, items, finder::checkNotCovered, log)
    private var dt = 0f
    private var stepFrames = 0
    private var started = false
    private var secondsHeld = 0f
    private val total = script.steps.size
    private val frames: Iterator<Unit> = sequence {
        for ((i, step) in script.steps.withIndex()) {
            stepFrames = 0
            run(step)
            yield(Unit)
            finished = i + 1
            log("ok ${i + 1}/$total ${step.describe()} ($stepFrames frames)")
        }
    }.iterator()

    init {
        log("start: $total steps")
        if (total == 0) finish()
    }

    fun frame(dt: Float) {
        if (state != State.RUNNING) return
        this.dt = dt
        if (!started && !start()) return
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

    private fun start(): Boolean {
        started = ready()
        if (!started) {
            if (secondsHeld == 0f) log("waiting for the game code before the first step")
            secondsHeld += dt
        } else if (secondsHeld > 0f) {
            log("the game code is ready after ${secondsHeld.toInt()} s")
        }
        return started
    }

    private fun finish() {
        state = State.DONE
        log("done $finished/$total")
    }

    private suspend fun SequenceScope<Unit>.run(step: UiStep) = with(gestures) {
        when (step) {
            is UiStep.Click -> {
                val button = step.button.ordinal
                click(target(step.path, step.timeout), button, step.at, step.mods)
                if (step.double) press(button)
            }
            is UiRawStep -> with(rawSteps) { run(step) }
            is UiStep.Hover -> hover(target(step.path, step.timeout), step.at)
            is UiStep.Type -> type(target(step.path, step.timeout), step)
            is UiStep.Drag -> drag(target(step.path, step.timeout), step)
            is UiStep.Tab -> focus(step.window)
            is UiStep.Key -> pressKey(step)
            is UiStep.Wait -> wait(step)
            is UiStep.Expect -> expect(step)
            is UiStep.Log -> log(step.logged)
        }
    }

    private suspend fun SequenceScope<Unit>.target(path: UiPath, timeout: Int): UiItem =
        with(finder) { await(path, timeout, covered = true) }

    private suspend fun SequenceScope<Unit>.pressKey(step: UiStep.Key) {
        input.watchKeys()
        val typing = input.textFocused()
        with(gestures) { chord(step.chord) }
        val closedItsField = typing && !input.textFocused()
        if (!closedItsField && !input.keysConsumed()) {
            fail("nothing handled key ${step.chord.text}: no editor shortcut or focused widget took it")
        }
    }

    private suspend fun SequenceScope<Unit>.wait(step: UiStep.Wait) {
        when {
            step.path != null -> with(finder) { await(step.path, step.timeout) }
            step.frames != null -> repeat(step.frames) { yield(Unit) }
            else -> {
                val seconds = checkNotNull(step.seconds) { "Line ${step.line}: a wait without frames, seconds or path" }
                var waited = 0f
                while (waited < seconds) {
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
        with(finder) { await(step.path, step.timeout, text = step.text) }
    }

    private fun fail(message: String): Nothing = throw StepFailure(message)

    companion object {
        const val LOG_TAG = "[editor-script]"
        const val ERROR_PREFIX = "ERROR"
    }
}
