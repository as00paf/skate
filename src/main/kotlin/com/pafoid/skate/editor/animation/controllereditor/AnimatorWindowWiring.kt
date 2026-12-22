package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.imgui.components.AnimatorEdits
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UnsavedAsset
import com.pafoid.skate.editor.systems.UnsavedKind
import com.pafoid.skate.editor.ui.actions.AnimatorWindowControls
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.getComponent
import java.io.File

object AnimatorWindowWiring {
    const val WINDOW = "window.animator"

    fun create(engine: Engine, editor: Editor, projectManager: ProjectManager): AnimatorWindowController {
        val clips = ProjectClipScanner { projectManager.getProjectDirectory() }
        val controller = AnimatorWindowController(
            execute = { editor.undoRedoManager.executeCommand(it) },
            resolve = { resolve(it, projectManager.getProjectDirectory()) },
            animationsDir = { projectManager.getProjectDirectory()?.let { File(it, "Assets${File.separator}Animations") } },
            projectClips = { clips.clips() },
            onSaved = { doc ->
                AnimatorControllerCatalog.shared.refresh()
                doc.file?.let { engine.eventSystem.publish(AnimatorControllerSaved(doc.path, it)) }
            },
            assignController = { animator, path -> AnimatorEdits.setController(animator, path) },
        )
        fun openAndShow(path: String?, animator: Animator?) {
            animator?.let { controller.preview = it }
            if (path != null) controller.open(path)
            EditorViews.windows.show(WINDOW)
        }
        EditorViews.animatorWindow = object : AnimatorWindowControls {
            override fun open(path: String?, animator: Animator?) {
                runCatching { openAndShow(path ?: animator?.controllerPath, animator) }
                    .onFailure { engine.logger.logError("Cannot open the controller $path", it, source = "editor") }
            }
        }
        engine.eventSystem.subscribe<AnimatorControllerSaved> { e -> reload(engine, projectManager.getProjectDirectory(), e.file) }
        editor.unsavedAssets.register {
            controller.unsavedDocuments().map { doc ->
                UnsavedAsset(UnsavedKind.ANIMATOR_CONTROLLER, doc.file!!.path, doc.displayName, save = { controller.save(doc) }, discard = { controller.discard(doc) })
            }
        }
        return controller
    }

    /**
     * Finds the controller Animators call [path]: a file (absolute, or relative to the project, or the project's
     * override of an `engine:` default), else the engine's own file or a bundled resource, which are read-only.
     */
    fun resolve(path: String, projectDir: File?): ResolvedController? {
        fileFor(path, projectDir)?.let { return ResolvedController(path, it, it.readText()) }
        if (EngineDefaults.isReference(path)) {
            val logical = EngineDefaults.logicalPath(path) ?: return null
            val text = EngineDefaultResolver(projectRoot = { projectDir }).engineFile(logical)?.readText() ?: return null
            return ResolvedController(path, null, text)
        }
        val text = Animator::class.java.classLoader.getResourceAsStream(path.replace('\\', '/').trimStart('/'))
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return null
        return ResolvedController(path, null, text)
    }

    fun fileFor(path: String, projectDir: File?): File? {
        if (EngineDefaults.isReference(path)) {
            val logical = EngineDefaults.logicalPath(path) ?: return null
            return projectDir?.let { dir -> EngineDefaultResolver(projectRoot = { dir }).override(logical) }
        }
        val direct = File(path)
        if (direct.isAbsolute && direct.isFile) return direct
        if (projectDir != null) File(projectDir, path).takeIf { it.isFile }?.let { return it }
        return null
    }

    fun reload(engine: Engine, projectDir: File?, file: File): Int {
        val target = file.absoluteFile.normalize()
        val assets = engine.assetsManager
        var count = 0
        fun walk(obj: GameObject) {
            obj.getComponent<Animator>()?.let { a ->
                val path = a.controllerPath
                if (path != null && fileFor(path, projectDir)?.absoluteFile?.normalize() == target) {
                    a.resolveController(
                        engine.logger,
                        read = { p -> assets.readText(p)?.ifEmpty { null } },
                        loadClip = { p -> assets.loadAnimationSync(p) },
                    )
                    count++
                }
            }
            obj.children.forEach(::walk)
        }
        engine.sceneManager.openScenes.forEach { scene -> scene.children.forEach(::walk) }
        return count
    }
}
