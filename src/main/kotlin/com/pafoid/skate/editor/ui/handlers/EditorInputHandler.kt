package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.automation.UiKeyTrace
import com.pafoid.skate.editor.data.EditorFocus
import com.pafoid.skate.editor.data.EditorInputMappings
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.data.EditorShortcut
import com.pafoid.skate.editor.data.EditorShortcuts
import com.pafoid.skate.editor.data.ToolWindowBinding
import com.pafoid.skate.editor.data.ViewportCameraGate
import com.pafoid.skate.editor.data.ViewportFocusReport
import com.pafoid.skate.editor.events.EditorEvent
import com.pafoid.skate.editor.events.PlayModeAction
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.gizmos.GizmoTool
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.PlayModeGuards
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.vcs.VcsWindows
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.MouseButtons
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.ui.UiActions
import org.joml.Vector2f
import org.lwjgl.glfw.GLFW

class EditorInputHandler(
    private val undoRedoManager: UndoRedoManager,
    private val editorInputState: EditorInputState,
    private val engine: Engine,
    private val settingsManager: EditorSettingsManager,
    /** Game Viewport focus/hover from its window; the camera moves only while the viewport is focused. */
    private val viewportFocus: ViewportFocusReport = ViewportFocusReport(),
    private val textInputActive: () -> Boolean = { false },
) {
    private val logger = engine.logger
    private val eventSystem = engine.eventSystem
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

    /** Shortcuts that also work while the game runs (Play/Stop). Called every frame. */
    fun updateAlways() {
        if (engine.sceneManager.currentScene == null || !pressed(EditorShortcuts.PLAY_TOGGLE)) return
        eventSystem.publish(PlayModeAction.TogglePlay)
    }

    /** Edit-mode shortcuts and camera input; not called while the game runs. */
    fun update() {
        editorInputState.reset()

        pollEditorInput()
        handleProjectShortcuts()
        val scene = engine.sceneManager.currentScene ?: return
        handleSceneShortcuts(scene)
        handleSelectionShortcuts(scene)
        handleClipboardAndUndo(scene)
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

    private fun handleProjectShortcuts() {
        if (pressed(EditorShortcuts.SEARCH)) eventSystem.publish(EditorEvent.OpenSearch)
        if (pressed(EditorShortcuts.OPEN_PROJECT)) eventSystem.publish(ProjectEvent.OpenProjectFileRequested)
        if (pressed(EditorShortcuts.VCS_COMMIT)) eventSystem.publish(WindowAction.Show(VcsWindows.COMMIT))
        if (pressed(EditorShortcuts.FULLSCREEN)) eventSystem.publish(ViewportAction.ToggleFullScreen)
        if (ViewportCameraGate.maximizeShortcutAllowed(viewportFocused, textInputActive()) &&
            pressed(EditorShortcuts.MAXIMIZE_WINDOW)
        ) {
            eventSystem.publish(WindowAction.ToggleMaximizeFocused)
        }
        // F1 opens the focused window's help; not while typing (a text field may use the key).
        if (!textInputActive() && pressed(EditorShortcuts.HELP)) eventSystem.publish(WindowAction.HelpForFocused)
        // Alt+<key> opens, focuses or closes a tool window, like its side-bar button; not while typing.
        if (!textInputActive()) {
            EditorShortcuts.TOOL_WINDOWS.firstOrNull { pressed(it) }?.let { shortcut ->
                eventSystem.publish(WindowAction.ToggleToolWindow((shortcut.binding as ToolWindowBinding).window))
            }
        }
    }

    private fun handleSceneShortcuts(scene: Scene) {
        if (pressed(EditorShortcuts.SAVE_SCENE)) eventSystem.publish(SceneAction.SaveRequested(scene))
        if (pressed(EditorShortcuts.SAVE_SCENE_AS)) eventSystem.publish(SceneAction.SaveAsRequested(scene))
        if (pressed(EditorShortcuts.NEW_SCENE)) eventSystem.publish(SceneAction.CreateRequested)
        if (pressed(EditorShortcuts.CREATE_EMPTY)) eventSystem.publish(ViewportAction.CreateEmpty(scene))
        if (pressed(EditorShortcuts.FRAME_ALL)) eventSystem.publish(ViewportAction.FrameAll)
    }

    private fun handleSelectionShortcuts(scene: Scene) {
        val selected = scene.selectedGameObject ?: return
        when {
            pressed(EditorShortcuts.DUPLICATE) -> eventSystem.publish(ViewportAction.Duplicate(selected))
            pressed(EditorShortcuts.DELETE) -> eventSystem.publish(ViewportAction.Delete(selected, scene))
            pressed(EditorShortcuts.RENAME) -> eventSystem.publish(ViewportAction.StartRename(selected))
            pressed(EditorShortcuts.FOCUS) -> eventSystem.publish(ViewportAction.FocusSelected)
            pressed(EditorShortcuts.TOGGLE_VISIBILITY) -> eventSystem.publish(ViewportAction.ToggleVisibility(selected, !selected.isVisible))
            pressed(EditorShortcuts.TOGGLE_LOCK) -> eventSystem.publish(ViewportAction.ToggleLock(selected, !selected.isLocked))
            pressed(EditorShortcuts.DESELECT) &&
                !PlayModeGuards.deselectClaimedByGame(engine.runtimePlaying, inputMappings.deselectAll.keyboardKey, gameEscapeBindings()) ->
                eventSystem.publish(ViewportAction.SelectionCleared)
        }
    }

    /** The game's UI cancel and pause bindings: in Play, their keys belong to the game. */
    private fun gameEscapeBindings(): List<ActionBinding> {
        val actions = engine.systemManager.getSystem<InputSystem>()?.actionMap ?: return emptyList()
        return actions.bindings(UiNavigationActions.CANCEL) + actions.bindings(UiActions.PAUSE)
    }

    private fun handleClipboardAndUndo(scene: Scene) {
        val selected = scene.selectedGameObject
        when {
            // Copy and Cut take the whole selection (ViewportActionHandler).
            pressed(EditorShortcuts.COPY) -> selected?.let { eventSystem.publish(ViewportAction.CopyClipboard(it)) }
            pressed(EditorShortcuts.CUT) -> selected?.let { eventSystem.publish(ViewportAction.CutClipboard(it)) }
            pressed(EditorShortcuts.PASTE) -> eventSystem.publish(ViewportAction.PasteClipboard())
            pressed(EditorShortcuts.UNDO) -> undoRedoManager.undo()
            pressed(EditorShortcuts.REDO) || pressed(EditorShortcuts.REDO_ALT) -> undoRedoManager.redo()
        }
    }
}
