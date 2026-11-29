package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.PostProcessAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessOverrides
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.render.post.PostProcessQualityCap
import com.pafoid.skate.engine.render.renderer.passes.PostEffect
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import imgui.ImGui

/**
 * One edit gesture of the post-processing editors (REN-45 §5.1): values are written live for the preview while a
 * slider moves, and the state from before the first change is kept so the finished gesture is one undo step.
 */
internal class PostProcessGesture<T : Any> {
    private var before: T? = null

    val isOpen: Boolean get() = before != null

    /** A widget changed the edited state; [current] is the state before this change (kept only for the first). */
    fun changed(current: T) {
        if (before == null) before = current
    }

    /** Ends the gesture: the state from before it, or null when none was open. */
    fun finish(): T? = before.also { before = null }

    /** Drops an open gesture without an edit (scope or scene switched). */
    fun cancel() {
        before = null
    }
}

/** What a row of [postProcessRows] reports; the caller applies it to the project or the scene. */
internal interface PostProcessRowSink {
    /** [param] got a new value (live, during a drag). */
    fun value(param: PostProcessParam, edited: PostProcessProfile)

    /** The current gesture ended (slider released, checkbox clicked). */
    fun end()

    /** The scene override box of [param] was ticked or unticked. */
    fun override(param: PostProcessParam, on: Boolean) {}
}

internal const val POST_PROCESS_KEY = "lbl.post_process"

/**
 * The effect sections and parameter rows shared by the Post-Processing window and the [PostProcessComponent]
 * inspector. [overrides] is null in project scope; in scene scope every row starts with its override box, and rows
 * the scene does not override are greyed and show [shown]'s (project) value. An effect the [quality] cap switches off
 * says so under its title.
 */
internal fun postProcessRows(
    strings: StringManager,
    scope: String,
    shown: PostProcessProfile,
    overrides: Set<PostProcessParam>?,
    quality: PostProcessQuality,
    sink: PostProcessRowSink,
) {
    for (effect in PostEffect.DEFAULT_PIPELINE) {
        sectionHeader(strings.getString(effect.labelKey))
        val authoredOn = shown.getBoolean(PostProcessParam.toggleOf(effect))
        if (authoredOn && !PostProcessQualityCap.allows(quality, effect)) {
            wrappedHint(strings.getString("$POST_PROCESS_KEY.capped", strings.getString(qualityKey(quality))))
        }
        for (param in PostProcessParam.of(effect)) row(strings, scope, param, shown, overrides, sink)
    }
}

internal fun qualityKey(quality: PostProcessQuality): String = "$POST_PROCESS_KEY.quality.${quality.name.lowercase()}"

private fun row(
    strings: StringManager,
    scope: String,
    param: PostProcessParam,
    shown: PostProcessProfile,
    overrides: Set<PostProcessParam>?,
    sink: PostProcessRowSink,
) {
    val id = "pp.$scope.${param.name.lowercase()}"
    inspectorRow(strings, id, param.labelKey) {
        val greyed = overrides != null && param !in overrides
        if (overrides != null) {
            if (ImGui.checkbox("##$id.override", param in overrides)) sink.override(param, param !in overrides)
            Tooltips.text(strings.getString("$POST_PROCESS_KEY.override${Tooltips.SUFFIX}"))
            ImGui.sameLine()
        }
        if (greyed) ImGui.beginDisabled()
        if (param.isToggle) {
            val on = shown.getBoolean(param)
            if (ImGui.checkbox("##$id", on)) {
                sink.value(param, shown.with(param, !on))
                sink.end()
            }
        } else {
            val buffer = floatArrayOf(shown.getFloat(param))
            ImGui.setNextItemWidth(-1f)
            if (ImGui.dragFloat("##$id", buffer, (param.max - param.min) / DRAG_STEPS, param.min, param.max, "%.3f")) {
                sink.value(param, shown.with(param, buffer[0]))
            }
            if (ImGui.isItemDeactivatedAfterEdit()) sink.end()
        }
        if (greyed) ImGui.endDisabled()
    }
}

private const val DRAG_STEPS = 400f

/**
 * Scene-scope editing of [scene]'s overrides (REN-45 §5.1-5.2), shared by the window's This scene tab and the
 * inspector: Add / Remove scene override, per-field override boxes and values. Every change is published as a
 * [PostProcessAction.SetScene] (an undoable command); slider drags preview live and publish once when they end.
 */
internal fun postProcessSceneEditor(
    engine: Engine,
    scene: Scene,
    gesture: PostProcessGesture<PostProcessOverrides>,
    config: PostProcessConfig = PostProcessConfig.shared,
) {
    val strings = engine.stringManager
    val events = engine.eventSystem
    val component = scene.components.firstOrNull { it is PostProcessComponent } as PostProcessComponent?
    if (component == null) {
        gesture.cancel()
        wrappedHint(strings.getString("$POST_PROCESS_KEY.no_override"))
        if (strings.tipped(ImGui.button(strings.label("$POST_PROCESS_KEY.add_override")), "$POST_PROCESS_KEY.add_override")) {
            events.publish(PostProcessAction.SetScene(scene, null, PostProcessOverrides()))
        }
        return
    }

    val defaults = config.projectDefaults
    // Overridden rows show the scene's value even when the component is disabled (it is still what is saved)
    val shown = component.overrides.fold(defaults) { p, param -> p.withValueOf(param, component.values) }
    postProcessRows(strings, "scene", shown, component.overrides, config.quality, object : PostProcessRowSink {
        override fun value(param: PostProcessParam, edited: PostProcessProfile) {
            if (param !in component.overrides) return
            gesture.changed(component.state())
            component.values = component.values.withValueOf(param, edited)
        }

        override fun end() {
            gesture.finish()?.let { events.publish(PostProcessAction.SetScene(scene, it, component.state())) }
        }

        override fun override(param: PostProcessParam, on: Boolean) {
            val before = gesture.finish() ?: component.state()
            component.setOverride(param, on, defaults)
            events.publish(PostProcessAction.SetScene(scene, before, component.state()))
        }
    })
    // A drag that ended without a deactivation (window closed, scene switched) still becomes one edit
    if (gesture.isOpen && !ImGui.isAnyItemActive()) {
        gesture.finish()?.let { events.publish(PostProcessAction.SetScene(scene, it, component.state())) }
    }

    ImGui.spacing()
    if (strings.tipped(ImGui.button(strings.label("$POST_PROCESS_KEY.clear_overrides")), "$POST_PROCESS_KEY.clear_overrides")) {
        events.publish(PostProcessAction.SetScene(scene, component.state(), component.state().copy(overrides = emptySet())))
    }
    ImGui.sameLine()
    if (strings.tipped(ImGui.button(strings.label("$POST_PROCESS_KEY.remove_override")), "$POST_PROCESS_KEY.remove_override")) {
        events.publish(PostProcessAction.SetScene(scene, component.state(), null))
    }
}

private val INSPECTOR_GESTURE = PostProcessGesture<PostProcessOverrides>()

/**
 * Inspector of the scene's post-processing overrides (REN-45 §5.2): the same rows as the Post-Processing window's
 * This scene tab. The `overrides` and `values` fields are edited only through undoable commands
 * ([PostProcessAction.SetScene]), so the shared edit tracker records nothing twice.
 */
fun PostProcessComponent.imgui(engine: Engine) {
    val scene = gameObject as? Scene ?: return
    ImGui.pushID(System.identityHashCode(this))
    postProcessSceneEditor(engine, scene, INSPECTOR_GESTURE)
    ImGui.popID()
}
