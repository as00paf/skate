package com.pafoid.skate.editor.automation

sealed class UiRawStep : UiStep() {
    abstract val label: String

    data class ClickAt(
        val window: String?,
        val x: Float,
        val y: Float,
        val button: Button,
        val double: Boolean,
        override val timeout: Int,
        override val line: Int,
        val mods: UiKeys.Modifiers = UiKeys.Modifiers.NONE,
    ) : UiRawStep() {
        override val label: String get() = "click ${window ?: "the editor"} at ${x.toInt()},${y.toInt()}"
    }

    data class TypeFocused(
        val text: String,
        val enter: Boolean,
        override val timeout: Int,
        override val line: Int,
    ) : UiRawStep() {
        override val label: String get() = "type into the focused field"
    }

    data class Shot(val name: String, override val line: Int) : UiRawStep() {
        override val timeout: Int get() = 0
        override val label: String get() = "shot $name"
    }
}

internal class UiRawStepPlayer(
    private val input: UiInput,
    private val gestures: UiGestures,
    private val items: () -> List<UiItem>,
    private val checkNotCovered: (UiItem) -> Unit,
    private val log: (String) -> Unit,
) {
    suspend fun SequenceScope<Unit>.run(step: UiRawStep) = with(gestures) {
        when (step) {
            is UiRawStep.ClickAt -> {
                val at = pointOf(step)
                clickAt(at.x, at.y, step.button.ordinal, step.mods)
                if (step.double) press(step.button.ordinal)
            }
            is UiRawStep.TypeFocused -> {
                awaitTextFocus(step.timeout)
                typeFocused(step.text, step.enter)
            }
            is UiRawStep.Shot -> shot(step)
        }
    }

    private suspend fun SequenceScope<Unit>.awaitTextFocus(timeout: Int) {
        var waited = 0
        while (!input.textFocused()) {
            if (waited++ >= timeout) fail("no text field has the focus after $timeout frames; click one first")
            yield(Unit)
        }
    }

    private suspend fun SequenceScope<Unit>.pointOf(step: UiRawStep.ClickAt): UiStep.Point {
        val origin = input.appOrigin()
        val key = step.window ?: return UiStep.Point(origin.x + step.x, origin.y + step.y)
        val window = awaitWindow(key, step.timeout)
        checkNotCovered(window)
        val at = UiStep.Point(window.minX + step.x, window.minY + step.y)
        if (at.x !in window.minX..window.maxX || at.y !in window.minY..window.maxY) {
            fail("the point is outside the window, at ${placeOf(window)} in the shot")
        }
        return at
    }

    private suspend fun SequenceScope<Unit>.awaitWindow(key: String, timeout: Int): UiItem {
        var waited = 0
        while (true) {
            val windows = drawnWindows()
            val named = windows.lastOrNull { it.scope.last().matchesKey(key) }
                ?: windows.lastOrNull { item -> item.scope.any { it.matchesKey(key) } }
            if (named != null) return named
            if (waited++ >= timeout) {
                fail("no such window after $timeout frames; drawn: ${windows.joinToString { it.scope.last().text }}")
            }
            yield(Unit)
        }
    }

    private fun drawnWindows(): List<UiItem> = items().filter { it.node.matchesKey(UiNode.WINDOW) }

    private fun placeOf(window: UiItem): String {
        val origin = input.appOrigin()
        val width = (window.maxX - window.minX).toInt()
        val height = (window.maxY - window.minY).toInt()
        return "${(window.minX - origin.x).toInt()},${(window.minY - origin.y).toInt()} (${width}x$height)"
    }

    private fun shot(step: UiRawStep.Shot) {
        if (!input.shot(step.name)) fail("nothing takes the shot: run the script with build.sh run editor --script")
        log("shot ${step.name}: " + drawnWindows().joinToString { "${it.scope.last().text} at ${placeOf(it)}" })
    }

    private fun fail(message: String): Nothing = throw UiScriptRunner.StepFailure(message)
}
