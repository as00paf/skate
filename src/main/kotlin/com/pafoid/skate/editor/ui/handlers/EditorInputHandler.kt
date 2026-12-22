package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.automation.UiKeyTrace
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.ViewportCameraGate
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.ActionFailure
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.input.MouseButtons
import org.joml.Vector2f
import org.lwjgl.glfw.GLFW

class EditorInputHandler(
    private val editorInputState: EditorInputState,
    private val engine: Engine,
    private val settingsManager: EditorSettingsManager,
    /** Game Viewport focus/hover from its window; the camera moves only while the viewport is focused. */
    private val viewportFocus: ViewportFocusReport = ViewportFocusReport(),
    private val textInputActive: () -> Boolean = { false },
) {
    private val logger = engine.logger
    private val inputProvider = engine.inputProvider

    /** Read live: settings load after start-up and a rebinding replaces the object. */
    private val inputMappings: EditorInputMappings get() = settingsManager.editorSettings.editorInputMappings

    private fun shiftDown() = inputProvider.isKeyPressed(GLFW.GLFW_KEY_LEFT_SHIFT) || inputProvider.isKeyPressed(GLFW.GLFW_KEY_RIGHT_SHIFT)
    private fun altDown() = inputProvider.isKeyPressed(GLFW.GLFW_KEY_LEFT_ALT) || inputProvider.isKeyPressed(GLFW.GLFW_KEY_RIGHT_ALT)

    /** True on the frame [shortcut]'s combo is pressed with exactly its modifiers, unless a window claimed it. */
    private fun pressed(shortcut: EditorShortcut): Boolean {
        val combo = shortcut.combo(inputMappings)
        if (!combo.isBound) return false
        if (combo.ctrl != inputProvider.isControlKeyDown() || combo.shift != shiftDown() || combo.alt != altDown()) return false
        if (EditorFocus.isClaimed(combo)) return false
        return inputProvider.keyBeginPress(combo.key).also { if (it) UiKeyTrace.shortcutFired() }
    }

    /** Shortcuts that also work while the game runs (Play/Stop, full screen). Called every frame. */
    fun updateAlways() {
        runShortcuts(inPlay = true)
    }

    /** Edit-mode shortcuts and camera input; not called while the game runs. */
    fun update() {
        editorInputState.reset()

        pollEditorInput()
        runShortcuts(inPlay = false)
    }

    /**
     * Runs the [EditorActions] whose shortcut is pressed this frame, in table order: the first enabled one per key.
     * [inPlay] picks the actions that also work while the game runs; the others run only in edit mode.
     */
    private fun runShortcuts(inPlay: Boolean) {
        val ctx = ActionContext(textInputActive = textInputActive(), viewportFocused = viewportFocused)
        val fired = mutableSetOf<EditorShortcut>()
        EditorActions.withShortcuts.filter { it.inPlay == inPlay }.forEach { action ->
            val shortcut = action.shortcuts.firstOrNull { it !in fired && pressed(it) } ?: return@forEach
            fired += shortcut
            if (!action.enabled(ctx)) return@forEach
            try {
                action.run(ctx)
            } catch (e: ActionFailure) {
                logger.logEditor("${action.id}: ${e.message}")
            }
        }
    }

    private var viewportFocused = false

    private fun pollEditorInput() {
        val (viewportFocused, viewportHovered) = viewportFocus.consume()
        this.viewportFocused = viewportFocused
        val inside = inputProvider.isInsideViewport()
        editorInputState.isInsideViewport = inside

        // W/E/R/Q pick tools unless the right button is held, which turns WASD into camera flight.
        val rightHeld = inputProvider.isMouseButtonDown(MouseButtons.RIGHT, true)
        if (ViewportCameraGate.flyAllowed(viewportFocused, textInputActive(), inputProvider.isControlKeyDown())) {
            val m = inputMappings
            val moveInput = Vector2f()
            if (rightHeld) {
                if (inputProvider.isKeyPressed(m.moveForward.keyboardKey)) moveInput.y += 1f
                if (inputProvider.isKeyPressed(m.moveBackward.keyboardKey)) moveInput.y -= 1f
                if (inputProvider.isKeyPressed(m.moveLeft.keyboardKey)) moveInput.x -= 1f
                if (inputProvider.isKeyPressed(m.moveRight.keyboardKey)) moveInput.x += 1f
            }
            if (moveInput.lengthSquared() > 1f) moveInput.normalize()
            editorInputState.moveDirection.set(moveInput)

            var verticalInput = 0f
            if (inputProvider.isKeyPressed(m.moveUp.keyboardKey)) verticalInput += 1f
            if (inputProvider.isKeyPressed(m.moveDown.keyboardKey)) verticalInput -= 1f
            editorInputState.verticalMovement = verticalInput
        }

        val lookAllowed = ViewportCameraGate.lookAllowed(viewportFocused, inside)
        val middleHeld = inputProvider.isMiddleMouseButtonDown(true)
        if (middleHeld && lookAllowed) {
            editorInputState.mouseLook.set(inputProvider.getMouseDx(), inputProvider.getMouseDy())
        } else {
            editorInputState.mouseLook.set(0f, 0f)
        }
        editorInputState.orbitPressed = inputProvider.middleMouseButtonBeginPress() && lookAllowed
        editorInputState.orbitHeld = middleHeld && lookAllowed

        if (ViewportCameraGate.zoomAllowed(viewportHovered, inside)) {
            editorInputState.mouseScroll = inputProvider.getMouseScrollY()
        }

        if (pressed(EditorShortcuts.CAMERA_RESET)) editorInputState.resetPressed = true
        if (!rightHeld) {
            editorInputState.toolKey = GizmoTool.pressed(inputMappings, inputProvider.isControlKeyDown(), inputProvider::isKeyPressed)
        }
    }
}
