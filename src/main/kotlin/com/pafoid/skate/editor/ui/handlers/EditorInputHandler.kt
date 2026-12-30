package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.automation.UiKeyTrace
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.KeyCombo
import com.pafoid.skate.editor.data.ViewportCameraGate
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.ui.actions.ActionContext
import com.pafoid.skate.editor.ui.actions.ActionFailure
import com.pafoid.skate.editor.ui.actions.EditorActions
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.input.MouseButtons
import org.joml.Vector2f
import org.lwjgl.glfw.GLFW

class EditorInputHandler(
    private val editorInputState: EditorInputState,
    private val engine: Engine,
    private val settingsManager: EditorSettingsManager,
    private val viewportFocus: ViewportFocusReport = ViewportFocusReport(),
    private val popupOpen: () -> Boolean = { false },
    private val textInputActive: () -> Boolean = { false },
) {
    private val logger = engine.logger
    private val inputProvider = engine.inputProvider

    private val inputMappings: EditorInputMappings get() = settingsManager.editorSettings.editorInputMappings

    private fun shiftDown() = inputProvider.isKeyPressed(GLFW.GLFW_KEY_LEFT_SHIFT) || inputProvider.isKeyPressed(GLFW.GLFW_KEY_RIGHT_SHIFT)
    private fun altDown() = inputProvider.isKeyPressed(GLFW.GLFW_KEY_LEFT_ALT) || inputProvider.isKeyPressed(GLFW.GLFW_KEY_RIGHT_ALT)

    private fun pressed(shortcut: EditorShortcut): Boolean {
        val combo = shortcut.combo(inputMappings)
        if (!available(combo)) return false
        return inputProvider.keyBeginPress(combo.key).also { if (it) UiKeyTrace.shortcutFired() }
    }

    private fun available(combo: KeyCombo): Boolean {
        val held = KeyCombo(combo.key, inputProvider.isControlKeyDown(), shiftDown(), altDown())
        val popupTakesIt = combo.key == GLFW.GLFW_KEY_ESCAPE && popupOpen()
        return combo.isBound && combo == held && !EditorFocus.isClaimed(combo) && !popupTakesIt
    }

    fun updateAlways() {
        runShortcuts(inPlay = true)
        refuseSaveInPlay()
    }

    private var saveRefused = false

    private fun refuseSaveInPlay() {
        if (!engine.runtimePlaying) {
            saveRefused = false
        } else if (pressed(EditorShortcuts.SAVE_SCENE) || pressed(EditorShortcuts.SAVE_SCENE_AS)) {
            val gameHasTheKeys = viewportFocus.focused && !engine.paused
            if (!saveRefused || !gameHasTheKeys) engine.sceneManager.currentScene?.let(EditorViews.scenes::save)
            saveRefused = true
        }
    }

    fun update() {
        editorInputState.reset()

        pollEditorInput()
        runShortcuts(inPlay = false)
    }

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
        val overImage = inputProvider.isOverViewport()
        editorInputState.isInsideViewport = overImage

        val rightHeld = inputProvider.isMouseButtonDown(MouseButtons.RIGHT, true)
        if (ViewportCameraGate.flyAllowed(viewportFocused, textInputActive(), inputProvider.isControlKeyDown())) {
            val m = inputMappings
            val moveInput = Vector2f()
            if (inputProvider.isViewButtonDown(MouseButtons.RIGHT)) {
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

        val looking = inputProvider.isViewButtonDown(MouseButtons.MIDDLE) &&
            ViewportCameraGate.lookAllowed(viewportFocused, overImage)
        if (looking) {
            editorInputState.mouseLook.set(inputProvider.getMouseDx(), inputProvider.getMouseDy())
        } else {
            editorInputState.mouseLook.set(0f, 0f)
        }
        editorInputState.orbitPressed = inputProvider.middleMouseButtonBeginPress() && looking
        editorInputState.orbitHeld = looking

        if (ViewportCameraGate.zoomAllowed(viewportHovered, inside)) {
            editorInputState.mouseScroll = inputProvider.getMouseScrollY()
        }

        if (pressed(EditorShortcuts.CAMERA_RESET)) editorInputState.resetPressed = true
        if (!rightHeld) {
            editorInputState.toolKey = GizmoTool.pressed(inputMappings) {
                available(it) && inputProvider.isKeyPressed(it.key)
            }
            if (editorInputState.toolKey != GizmoTool.NONE) UiKeyTrace.shortcutFired()
        }
    }
}
