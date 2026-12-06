package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.events.PostProcessAction
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.components.POST_PROCESS_KEY
import com.pafoid.skate.editor.imgui.components.PostProcessGesture
import com.pafoid.skate.editor.imgui.components.PostProcessRowSink
import com.pafoid.skate.editor.imgui.components.postProcessRows
import com.pafoid.skate.editor.imgui.components.postProcessSceneEditor
import com.pafoid.skate.editor.imgui.components.qualityKey
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessOverrides
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import imgui.ImGui

/**
 * The Post-Processing window (REN-45 §5.1): the project defaults and the current scene's per-field overrides of
 * every post effect. Edits preview live and are published as [PostProcessAction] events, run as undoable commands
 * by `PostProcessActionHandler`; one finished slider drag is one undo step.
 */
class PostProcessWindow(
    private val engine: Engine,
    private val config: PostProcessConfig = PostProcessConfig.shared,
    /** Without a project the values have nowhere to be saved (EDT-120 review): the window shows the empty state. */
    private val hasProject: () -> Boolean = { true },
) : EditorWindow(NAME) {
    private val strings = engine.stringManager

    override val icon: String = Icons.SLIDERS
    override val relatedWindows: List<String> = listOf("window.render_graph", "window.project_settings")

    /** Which tab is edited: the project defaults or the current scene's overrides. */
    internal enum class Scope { PROJECT, SCENE }

    internal var scope = Scope.PROJECT
        private set

    private val projectGesture = PostProcessGesture<PostProcessProfile>()
    private val sceneGesture = PostProcessGesture<PostProcessOverrides>()

    override fun onClosed() {
        finishProjectGesture()
        sceneGesture.cancel()
    }

    override fun imgui() {
        if (beginWindow(strings)) {
            if (!hasProject()) {
                finishProjectGesture()
                sceneGesture.cancel()
                header(strings)
                EmptyState.noProject(strings, engine.eventSystem)
                ImGui.end()
                return
            }
            header(strings) { scopeTabs() }
            ImGui.textDisabled(strings.getString("$POST_PROCESS_KEY.quality", strings.getString(qualityKey(config.quality))))
            when (scope) {
                Scope.PROJECT -> projectScope()
                Scope.SCENE -> sceneScope()
            }
        }
        ImGui.end()
    }

    private fun scopeTabs() {
        for (s in Scope.entries) {
            val key = "$POST_PROCESS_KEY.scope.${s.name.lowercase()}"
            val selected = s == scope
            if (selected) ImGui.beginDisabled()
            if (strings.tipped(ImGui.smallButton(strings.label(key)), key)) switchTo(s)
            if (selected) ImGui.endDisabled()
            ImGui.sameLine()
        }
        ImGui.newLine()
    }

    private fun switchTo(next: Scope) {
        finishProjectGesture()
        sceneGesture.cancel()
        scope = next
    }

    private fun projectScope() {
        postProcessRows(strings, "project", config.projectDefaults, null, config.quality, object : PostProcessRowSink {
            override fun value(param: PostProcessParam, edited: PostProcessProfile) {
                projectGesture.changed(config.projectDefaults)
                config.projectDefaults = edited
            }

            override fun end() = finishProjectGesture()
        })
        if (projectGesture.isOpen && !ImGui.isAnyItemActive()) finishProjectGesture()

        ImGui.spacing()
        val key = "$POST_PROCESS_KEY.reset_defaults"
        if (strings.tipped(ImGui.button(strings.label(key)), key)) {
            engine.eventSystem.publish(PostProcessAction.SetDefaults(config.projectDefaults, PostProcessProfile.DEFAULT))
        }
    }

    private fun finishProjectGesture() {
        projectGesture.finish()?.let { engine.eventSystem.publish(PostProcessAction.SetDefaults(it, config.projectDefaults)) }
    }

    private fun sceneScope() {
        val scene = engine.sceneManager.currentScene
        if (scene == null) {
            sceneGesture.cancel()
            EmptyState.nothingYet(strings, Icons.SLIDERS, "$POST_PROCESS_KEY.no_scene", "$POST_PROCESS_KEY.no_scene.hint")
            return
        }
        postProcessSceneEditor(engine, scene, sceneGesture, config)
    }

    companion object {
        const val NAME = "window.post_process"
    }
}
