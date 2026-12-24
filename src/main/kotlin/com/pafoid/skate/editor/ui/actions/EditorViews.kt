package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.scripting.code.CodeFileKind
import com.pafoid.skate.editor.systems.PlayMode
import com.pafoid.skate.editor.vcs.Resolution
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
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

    fun afterStop(change: () -> Unit) =
        if (mode == PlayMode.EDIT) change() else request(PlayRequest.StopThen(change))

    object None : PlayControls {
        override val mode = PlayMode.EDIT
        override val canReset = false
        override fun request(request: PlayRequest) = Unit
    }
}

interface ReplayControls {
    val canOpen: Boolean get() = false
    val canExport: Boolean get() = false
    val isExporting: Boolean get() = false
    val exportSeconds: Float get() = 0f

    fun open() = Unit

    fun toggleExport() = Unit

    object None : ReplayControls
}

interface ViewportControls {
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

interface AppWindowControls {
    fun quit() = Unit

    fun minimize() = Unit

    fun toggleMaximize() = Unit

    object None : AppWindowControls
}

@Suppress("TooManyFunctions")
interface VcsControls {
    val available: Boolean get() = false

    fun fetch() = Unit

    fun initialize(firstMessage: String) = Unit

    fun commit(message: String, paths: List<String>) = Unit

    fun createBranch(name: String, from: String? = null, checkout: Boolean = true) = Unit

    fun switchBranch(name: String) = Unit

    fun deleteBranch(name: String) = Unit

    fun discard(paths: List<String>) = Unit

    fun resolve(paths: List<String>, resolution: Resolution) = Unit

    fun setRemote(url: String) = Unit

    fun pull() = Unit

    fun push() = Unit

    fun merge(branch: String) = Unit

    fun abortMerge() = Unit

    fun signIn(host: String, username: String, token: String) = Unit

    fun signOut(host: String) = Unit

    object None : VcsControls
}

interface CodeControls {
    fun newFile(directory: File, kind: CodeFileKind, input: String) = Unit

    object None : CodeControls
}

interface ConsoleControls {
    fun showCodeErrors() = Unit

    object None : ConsoleControls
}

interface ProjectFilesControls {
    fun reveal(path: String) = Unit

    object None : ProjectFilesControls
}

interface AnimationClipControls {
    fun open(path: String) = Unit

    object None : AnimationClipControls
}

interface AnimatorWindowControls {
    fun open(path: String?, animator: Animator? = null) = Unit

    object None : AnimatorWindowControls
}

interface SceneRenameControls {
    fun prompt(scene: Scene) = Unit

    object None : SceneRenameControls
}

interface ScriptEditorControls {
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
    var replay: ReplayControls = ReplayControls.None

    @Volatile
    var viewport: ViewportControls = ViewportControls.None

    @Volatile
    var app: AppWindowControls = AppWindowControls.None

    @Volatile
    var vcs: VcsControls = VcsControls.None

    @Volatile
    var code: CodeControls = CodeControls.None

    @Volatile
    var console: ConsoleControls = ConsoleControls.None

    @Volatile
    var projectFiles: ProjectFilesControls = ProjectFilesControls.None

    @Volatile
    var animationClips: AnimationClipControls = AnimationClipControls.None

    @Volatile
    var animatorWindow: AnimatorWindowControls = AnimatorWindowControls.None

    @Volatile
    var sceneRename: SceneRenameControls = SceneRenameControls.None

    @Volatile
    var scripts: ScriptEditorControls = ScriptEditorControls.None

    @Volatile
    var objects: ObjectControls = ObjectControls.None

    @Volatile
    var hierarchy: HierarchyControls = HierarchyControls.None

    @Volatile
    var scenes: SceneControls = SceneControls.None

    @Volatile
    var project: ProjectControls = ProjectControls.None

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
        app = AppWindowControls.None
        vcs = VcsControls.None
        code = CodeControls.None
        console = ConsoleControls.None
        projectFiles = ProjectFilesControls.None
        animationClips = AnimationClipControls.None
        animatorWindow = AnimatorWindowControls.None
        sceneRename = SceneRenameControls.None
        scripts = ScriptEditorControls.None
        objects = ObjectControls.None
        hierarchy = HierarchyControls.None
        scenes = SceneControls.None
        project = ProjectControls.None
    }
}
