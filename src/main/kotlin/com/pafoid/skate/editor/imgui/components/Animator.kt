package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.animation.AnimatorControls
import com.pafoid.skate.editor.animation.controllereditor.OpenAnimatorController
import com.pafoid.skate.editor.events.AnimatorAction
import com.pafoid.skate.editor.events.ViewportAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.flag.ImGuiDragDropFlags
import java.io.File
import java.util.WeakHashMap

private val lodDrafts = WeakHashMap<Animator, AnimationLodSettings>()

fun Animator.imgui(engine: Engine) {
    val renderComponent = gameObject?.getComponent<RenderComponent>()
    val skeletonComponent = gameObject?.getComponent<SkeletonComponent>()
    val model = renderComponent?.model

    if (model == null) {
        MImGui.wrappedText(engine.stringManager.getString("lbl.animator.no_render_comp"))
        return
    }

    if (AnimatorSetup.needsSetup(this)) AnimatorSetup.card(this, engine) else controllerSection(engine)
    ImGui.separator()

    ImGui.beginGroup()
    val running = engine.sceneManager.currentScene?.isRunning == true
    val shown = inspectorClip ?: currentAnimation.takeIf { stateMachine == null }
    val comboPreview = shown?.name
        ?: if (animations.isEmpty()) engine.stringManager.getString("lbl.animator.drop_animations") else engine.stringManager.getString("lbl.animator.select")
    MImGui.row(engine.stringManager.getString("lbl.animator.animations"), "lbl.animator.animations") {
        if (ImGui.beginCombo("##value", comboPreview)) {
            for (anim in animations) {
                // On a character with a controller the clip plays over it (and over gameplay) until Stop/Reset.
                if (ImGui.selectable("${anim.name} (${String.format("%.2f", anim.duration)}s)###clip:${anim.name}", shown == anim)) {
                    AnimatorControls.selectClip(this, anim, skeletonComponent, running)
                }
            }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(engine.stringManager, "lbl.animator.animations.tooltip")
    }
    ImGui.endGroup()

    if (ImGui.beginDragDropTarget()) {
        val newAnimation = ImGui.acceptDragDropPayload<Animation>("ANIMATION", ImGuiDragDropFlags.None)
        // Through the same undoable command as a drop in the viewport.
        val target = gameObject
        if (newAnimation != null && target != null) engine.eventSystem.publish(ViewportAction.ApplyAnimation(newAnimation, target))
        ImGui.endDragDropTarget()
    }

    playbackSection(engine, skeletonComponent)
    SetupCard.advanced(engine.stringManager, "animator") {
        maskSection(engine, skeletonComponent)
        lodSection(engine)
        rootMotionSection(engine, skeletonComponent)
    }
}

/**
 * The guided entry of the Animator: with no controller and no clip, a card offers the bundled controllers
 * and "Make my own" (the Animator window); dropping clips on the Animations row below works as before.
 */
internal object AnimatorSetup {
    private const val CARD = "animator.setup.card"
    const val HELP_TOPIC = "animator"

    /** True for an Animator with nothing to play: no controller, no clip, no running state machine. */
    fun needsSetup(animator: Animator): Boolean =
        animator.controllerPath == null && animator.animations.isEmpty() && animator.stateMachine == null

    /** The bundled controllers the card offers, with their button keys: humanoid first (fits any humanoid rig). */
    val controllers: List<Pair<String, String>> = listOf(
        "$CARD.humanoid" to AnimatorControllerCatalog.HUMANOID,
        "$CARD.skater" to AnimatorControllerCatalog.SKATER,
    )

    const val OWN_KEY = "$CARD.own"

    fun card(animator: Animator, engine: Engine) {
        val events = engine.eventSystem
        val choices = controllers.map { (key, path) ->
            SetupCard.Choice(key) { events.publish(AnimatorAction.SetController(animator, path)) }
        } + SetupCard.Choice(OWN_KEY) { events.publish(OpenAnimatorController(null, animator)) }
        SetupCard.draw(engine.stringManager, CARD, HELP_TOPIC, choices)
    }
}

private fun Animator.playbackSection(engine: Engine, skeletonComponent: SkeletonComponent?) {
    val strings = engine.stringManager
    val running = engine.sceneManager.currentScene?.isRunning == true
    val timelineClip = AnimatorControls.timelineClip(this)
    if (timelineClip == null && stateMachine == null) return
    if (timelineClip != null) {
        MImGui.wrappedText(strings.getString("lbl.animator.duration", timelineClip.duration))
        val timeArr = floatArrayOf(AnimatorControls.timelineTime(this).coerceIn(0f, timelineClip.duration))
        MImGui.row(strings.getString("lbl.animator.timeline"), "lbl.animator.timeline") {
            if (ImGui.sliderFloat("##value", timeArr, 0f, timelineClip.duration)) {
                AnimatorControls.scrub(this, skeletonComponent, timeArr[0], running)
            }
            Tooltips.showIfPresent(strings, "lbl.animator.timeline.tooltip")
        }
    }
    // Saved "plays on load" flag, set by the prefab that made this object: shown, not edited here.
    MImGui.row(strings.getString("lbl.animator.isPlaying"), "lbl.animator.isPlaying") {
        ImGui.beginDisabled()
        ImGui.checkbox("##value", isPlaying)
        ImGui.endDisabled()
        Tooltips.showIfPresent(strings, "lbl.animator.isPlaying.tooltip")
    }
    val playing = AnimatorControls.isPlaying(this, running)
    val playKey = if (playing) "lbl.animator.pause" else "lbl.animator.play"
    if (strings.tippedWith(ImGui.button("${strings.getString(playKey)}##animator_play"), "$playKey.tooltip")) {
        AnimatorControls.togglePlay(this, running)
    }
    MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("btn.reset")))
    if (strings.tippedWith(ImGui.button("${strings.getString("btn.reset")}##animator_reset"), "lbl.animator.reset.tooltip")) {
        AnimatorControls.reset(this, skeletonComponent)
    }
    if (AnimatorControls.overridesController(this)) {
        MImGui.sameLineIfFits(MImGui.buttonWidth(strings.getString("btn.animator.stop_clip")))
        if (strings.tipped(ImGui.button("${strings.getString("btn.animator.stop_clip")}##animator_stop"), "btn.animator.stop_clip")) {
            AnimatorControls.stop(this, skeletonComponent)
        }
        ImGui.pushTextWrapPos(0f)
        MImGui.warningText(strings.getString("lbl.animator.clip_over_controller", inspectorClip?.name ?: ""))
        ImGui.popTextWrapPos()
    }
    if (!running) {
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("lbl.animator.preview_hint"))
        ImGui.popTextWrapPos()
    }
}

private fun Animator.controllerSection(engine: Engine) {
    val strings = engine.stringManager
    val catalog = AnimatorControllerCatalog.shared
    val none = strings.getString("lbl.animator.controller_none")
    val preview = controllerPath?.let { AnimatorControllerCatalog.displayName(it) } ?: none
    val comboLabel = strings.label("lbl.animator.controller")
    val refreshLabel = "${strings.getString("lbl.animator.controller_refresh")}##controller_refresh"
    // The combo shrinks (or the buttons wrap) so the buttons after it always show.
    val editLabel = "${strings.getString("btn.animator.edit_controller")}##controller_edit"
    val row = TrailingButtons.begin(editLabel, refreshLabel, fieldLabel = comboLabel)
    if (ImGui.beginCombo(comboLabel, preview)) {
        if (ImGui.selectable("$none###controller_none", controllerPath == null)) {
            engine.eventSystem.publish(AnimatorAction.SetController(this, null))
        }
        for (path in catalog.options(controllerPath)) {
            if (ImGui.selectable("${AnimatorControllerCatalog.displayName(path)}###controller:$path", path == controllerPath)) {
                engine.eventSystem.publish(AnimatorAction.SetController(this, path))
            }
            Tooltips.always(path)
        }
        ImGui.endCombo()
    }
    if (ImGui.beginDragDropTarget()) {
        val dropped = ImGui.acceptDragDropPayload<String>("FILE_PATH", ImGuiDragDropFlags.None)
        if (dropped != null && AnimatorControllerCatalog.isController(dropped)) {
            engine.eventSystem.publish(AnimatorAction.SetController(this, File(dropped).absolutePath))
        }
        ImGui.endDragDropTarget()
    }
    row.next()
    if (strings.tipped(ImGui.button(editLabel), "btn.animator.edit_controller")) {
        // Opens the Animator window on this controller, previewing this object.
        engine.eventSystem.publish(OpenAnimatorController(controllerPath, this))
    }
    row.next()
    if (ImGui.button(refreshLabel)) catalog.refresh()
    Tooltips.text(strings.getString("lbl.animator.controller_drop_hint"))

    val machine = stateMachine
    when {
        machine != null -> {
            MImGui.wrappedText(strings.getString("lbl.animator.state", AnimatorControllerCatalog.stateReadout(machine)))
            ImGui.progressBar(machine.normalizedTime, -1f, 0f, "")
            requestedState?.let { MImGui.wrappedText(strings.getString("lbl.animator.requested", it)) }
        }
        controllerPath != null -> {
            ImGui.pushTextWrapPos(0f)
            ImGui.textDisabled(strings.getString("lbl.animator.controller_inactive"))
            ImGui.popTextWrapPos()
        }
    }
}

private fun Animator.maskSection(engine: Engine, skeletonComponent: SkeletonComponent?) {
    val strings = engine.stringManager
    fun presetName(p: MaskPreset) = strings.getString("lbl.animator.mask.${p.name.lowercase()}")
    MImGui.row(strings.getString("lbl.animator.mask"), "lbl.animator.mask") {
        if (ImGui.beginCombo("##value", presetName(mask.preset))) {
            for (preset in MaskPreset.entries) {
                if (ImGui.selectable("${presetName(preset)}###mask:${preset.name}", preset == mask.preset)) {
                    engine.eventSystem.publish(AnimatorAction.SetMask(this, mask.copy(preset = preset)))
                }
            }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(strings, "lbl.animator.mask.tooltip")
    }
    if (mask.preset != MaskPreset.SUBTREE) return
    val bones = skeletonComponent?.pose?.skeleton?.getAllBones()?.map { it.name } ?: return
    val preview = mask.rootBone.ifBlank { strings.getString("lbl.animator.select") }
    MImGui.row(strings.getString("lbl.animator.mask_bone"), "lbl.animator.mask_bone") {
        if (ImGui.beginCombo("##value", preview)) {
            for (bone in bones) {
                if (ImGui.selectable("$bone###mask_bone:$bone", bone == mask.rootBone)) {
                    engine.eventSystem.publish(AnimatorAction.SetMask(this, mask.copy(rootBone = bone)))
                }
            }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(strings, "lbl.animator.mask_bone.tooltip")
    }
}

private fun Animator.rootMotionSection(engine: Engine, skeletonComponent: SkeletonComponent?) {
    val strings = engine.stringManager
    val open = ImGui.collapsingHeader("${strings.getString("lbl.animator.rootMotion")}###animator_root_motion")
    Tooltips.showIfPresent(strings, "lbl.animator.rootMotion.tooltip")
    if (!open) return
    val settings = rootMotion
    fun set(next: RootMotionSettings) = engine.eventSystem.publish(AnimatorAction.SetRootMotion(this, next))
    fun box(key: String, value: Boolean, apply: (Boolean) -> RootMotionSettings) {
        if (MImGui.checkbox(strings.getString("lbl.animator.rootMotion.$key"), value, "lbl.animator.rootMotion.$key")) set(apply(!value))
    }
    box("enabled", settings.enabled) { settings.copy(enabled = it) }
    ImGui.beginDisabled(!settings.enabled)
    val skeleton = skeletonComponent?.pose?.skeleton
    val auto = strings.getString("lbl.animator.rootMotion.bone_auto")
    MImGui.row(strings.getString("lbl.animator.rootMotion.bone"), "lbl.animator.rootMotion.bone") {
        if (ImGui.beginCombo("##value", settings.rootBone.ifBlank { auto })) {
            if (ImGui.selectable("$auto###root_bone:auto", settings.rootBone.isBlank())) set(settings.copy(rootBone = ""))
            for (bone in skeleton?.getAllBones()?.map { it.name }.orEmpty()) {
                if (ImGui.selectable("$bone###root_bone:$bone", bone == settings.rootBone)) set(settings.copy(rootBone = bone))
            }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(strings, "lbl.animator.rootMotion.bone.tooltip")
    }
    if (settings.enabled && skeleton != null && rootBone(skeleton) == null) {
        MImGui.warningText(strings.getString("lbl.animator.rootMotion.no_bone"))
    }
    box("horizontal", settings.horizontal) { settings.copy(horizontal = it) }
    box("vertical", settings.vertical) { settings.copy(vertical = it) }
    box("yaw", settings.yaw) { settings.copy(yaw = it) }
    box("apply", settings.applyToObject) { settings.copy(applyToObject = it) }
    ImGui.endDisabled()
}

/** Distance and visibility update rates; a drag is one undoable edit, committed on release. */
private fun Animator.lodSection(engine: Engine) {
    val strings = engine.stringManager
    val open = ImGui.collapsingHeader("${strings.getString("lbl.animator.lod")}###animator_lod")
    Tooltips.showIfPresent(strings, "lbl.animator.lod.tooltip")
    if (!open) return
    var draft = lodDrafts[this] ?: lod
    var changed = false
    var commit = false

    if (MImGui.checkbox(strings.getString("lbl.animator.lod.enabled"), draft.enabled, "lbl.animator.lod.enabled")) {
        commit = true
        draft = draft.copy(enabled = !draft.enabled)
    }

    fun drag(key: String, value: Float, max: Float, apply: (AnimationLodSettings, Float) -> AnimationLodSettings) {
        val values = floatArrayOf(value)
        MImGui.field(strings.getString("lbl.animator.lod.$key"), "lbl.animator.lod.$key") {
            if (ImGui.dragFloat("##value", values, 0.1f, 0f, max, "%.1f")) { draft = apply(draft, values[0]); changed = true }
            Tooltips.showIfPresent(strings, "lbl.animator.lod.$key.tooltip")
            if (ImGui.isItemDeactivatedAfterEdit()) commit = true
        }
    }
    ImGui.beginDisabled(!draft.enabled)
    drag("near", draft.nearDistance, 10_000f) { d, v -> d.copy(nearDistance = v) }
    drag("far", draft.farDistance, 10_000f) { d, v -> d.copy(farDistance = v) }
    drag("mid_rate", draft.midRate, 240f) { d, v -> d.copy(midRate = v) }
    drag("far_rate", draft.farRate, 240f) { d, v -> d.copy(farRate = v) }
    drag("offscreen_rate", draft.offscreenRate, 240f) { d, v -> d.copy(offscreenRate = v) }
    ImGui.endDisabled()

    if (commit) {
        lodDrafts.remove(this)
        engine.eventSystem.publish(AnimatorAction.SetLod(this, draft))
    } else if (changed) {
        lodDrafts[this] = draft
    } else if (!ImGui.isAnyItemActive()) {
        lodDrafts.remove(this)
    }
}
