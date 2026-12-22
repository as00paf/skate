package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.CameraComponent
import java.io.File

interface WindowControls {
    fun show(name: String)
    fun hide(name: String)
    fun showDefault()
    fun hideAll()
    fun resetLayout()
    fun toggleMaximizeFocused()
    fun restoreMaximized()
    fun helpForFocused()
    fun toggleToolWindow(name: String)
    fun toggleFullScreen()

    object None : WindowControls {
        override fun show(name: String) = Unit
        override fun hide(name: String) = Unit
        override fun showDefault() = Unit
        override fun hideAll() = Unit
        override fun resetLayout() = Unit
        override fun toggleMaximizeFocused() = Unit
        override fun restoreMaximized() = Unit
        override fun helpForFocused() = Unit
        override fun toggleToolWindow(name: String) = Unit
        override fun toggleFullScreen() = Unit
    }
}

sealed class PlayRequest {
    data object Play : PlayRequest()
    data object Pause : PlayRequest()
    data object TogglePause : PlayRequest()
    data object Stop : PlayRequest()
    data object TogglePlay : PlayRequest()
    data object Reset : PlayRequest()

    data object ToggleInputRecording : PlayRequest()

    class StopThen(val then: () -> Unit) : PlayRequest()
}

interface PlayControls {
    val mode: PlayMode
    val canReset: Boolean
    fun request(request: PlayRequest)

    object None : PlayControls {
        override val mode = PlayMode.EDIT
        override val canReset = false
        override fun request(request: PlayRequest) = Unit
    }
}

interface ViewportControls {
    /** The scene view's own camera (not a scene object); null without a viewport. */
    val camera: CameraComponent?

    fun focusSelected()
    fun frameAll()
    fun resetCamera()
    fun toggleGizmo(gizmoId: Int)
    fun screenshot()

    object None : ViewportControls {
        override val camera: CameraComponent? = null
        override fun focusSelected() = Unit
        override fun frameAll() = Unit
        override fun resetCamera() = Unit
        override fun toggleGizmo(gizmoId: Int) = Unit
        override fun screenshot() = Unit
    }
}

interface VcsControls {
    val available: Boolean
    fun fetch()

    object None : VcsControls {
        override val available = false
        override fun fetch() = Unit
    }
}

/** The script editor window, as other windows open files in it. */
interface ScriptEditorControls {
    /** Opens [file] in a tab and shows the window; [line] (1-based) scrolls to it, as a click on an error does. */
    fun open(file: File, line: Int? = null)

    object None : ScriptEditorControls {
        override fun open(file: File, line: Int?) = Unit
    }
}

object EditorViews {
    @Volatile
    var engine: Engine? = null

    @Volatile
    var session: EditorSession? = null

    @Volatile
    var windows: WindowControls = WindowControls.None

    @Volatile
    var play: PlayControls = PlayControls.None

    @Volatile
    var viewport: ViewportControls = ViewportControls.None

    @Volatile
    var vcs: VcsControls = VcsControls.None

    @Volatile
    var scripts: ScriptEditorControls = ScriptEditorControls.None

    /**
     * Runs [op] on the editor's session: windows and inspectors call operations directly, with no request event or
     * handler (docs/design/EDT-consolidation.md). The session reports a failure once (log and toast). An unexpected
     * exception is logged and returned as a failure, never thrown into the frame being drawn. Null without an editor.
     */
    // Whatever an operation throws becomes its failure: the window drawing this frame must not be cut short.
    @Suppress("TooGenericExceptionCaught")
    fun <A> run(op: Operation<A>, args: A): OpResult? {
        val session = session ?: return null
        return try {
            session.run(op, args)
        } catch (e: Exception) {
            session.engine.logger.logError("${op.id} failed", e, source = "editor")
            OpResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    fun reset() {
        engine = null
        session = null
        windows = WindowControls.None
        play = PlayControls.None
        viewport = ViewportControls.None
        vcs = VcsControls.None
        scripts = ScriptEditorControls.None
    }
}
