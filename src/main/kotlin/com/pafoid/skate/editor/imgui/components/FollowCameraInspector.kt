package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import imgui.ImGui

private const val FOLLOW = "component.FollowCameraComponent"

/**
 * How the follow camera's settings are grouped in its inspector (GPL-43), free of ImGui so it is tested: five sections,
 * each with an optional switch whose dependent fields are greyed out while it is off.
 */
object FollowCameraSections {

    /** One inspector section: its [key] (`component.FollowCameraComponent.section.<key>`) and its [fields] in order. */
    class Section(val key: String, val fields: List<String>, val switch: String? = null, val dependents: Set<String> = emptySet())

    val ALL: List<Section> = listOf(
        Section(
            "follow", listOf("targetName", "distance", "pivotHeight", "followSharpness", "usePlayerPresets", "presetSharpness"),
            switch = "usePlayerPresets", dependents = setOf("presetSharpness"),
        ),
        Section(
            "orbit",
            listOf("pitch", "minPitch", "maxPitch", "orbitSensitivity", "autoAlign", "autoAlignDelay", "autoAlignSharpness", "autoAlignMinSpeed", "autoAlignMaxAngle"),
            switch = "autoAlign", dependents = setOf("autoAlignDelay", "autoAlignSharpness", "autoAlignMinSpeed", "autoAlignMaxAngle"),
        ),
        Section(
            "springArm", listOf("collision", "probeRadius", "minDistance", "returnSharpness"),
            switch = "collision", dependents = setOf("probeRadius", "minDistance", "returnSharpness"),
        ),
        Section("shake", listOf("shakeDecay", "shakeMaxOffset", "shakeMaxRoll", "shakeFrequency", "impactShakeImpulse", "impactShake")),
        // GPL-70: the surface band, the swim pivot and the underwater pitch range.
        Section("water", listOf("waterBand", "swimPivotHeight", "underwaterMinPitch", "underwaterMaxPitch")),
    )

    /** Every field drawn by some section. */
    val fields: List<String> get() = ALL.flatMap { it.fields }

    /** Whether [field] of [camera] can be edited now: false while the switch it depends on is off. */
    fun enabled(camera: FollowCameraComponent, field: String): Boolean {
        val section = ALL.firstOrNull { field in it.dependents } ?: return true
        return when (section.switch) {
            "usePlayerPresets" -> camera.usePlayerPresets
            "autoAlign" -> camera.autoAlign
            "collision" -> camera.collision
            else -> true
        }
    }

    /** The "Test shake" button works only where `FollowCameraSystem` runs the camera: in Play. */
    fun canTestShake(playing: Boolean): Boolean = playing

    /** What "Test shake" does: an impact's worth of trauma, the same kick a hard hit on the target gives. */
    fun testShake(camera: FollowCameraComponent) = camera.shake(camera.impactShake)
}

/**
 * FollowCameraComponent inspector (GPL-43): the generic rows grouped into Follow, Orbit, Spring Arm, Shake and Water, with the
 * fields of a switched-off option (player presets, auto align, spring-arm collision) greyed out. The Shake section has
 * a "Test shake" button and the live trauma while playing.
 */
fun FollowCameraComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val all = FollowCameraSections.fields.toSet()
    for (section in FollowCameraSections.ALL) {
        sectionHeader(strings.getString("$FOLLOW.section.${section.key}"))
        Tooltips.showIfPresent(strings, "$FOLLOW.section.${section.key}${Tooltips.SUFFIX}")
        for (field in section.fields) {
            val enabled = FollowCameraSections.enabled(this, field)
            if (!enabled) ImGui.beginDisabled()
            reflectedImgui(engine, skip = all - field)
            if (!enabled) ImGui.endDisabled()
        }
        if (section.key == "shake") shakeRows(engine)
    }
    // Anything added to the component later and not yet in a section is still shown.
    reflectedImgui(engine, skip = all)
}

private fun FollowCameraComponent.shakeRows(engine: Engine) {
    val strings = engine.stringManager
    val playing = engine.sceneManager.currentScene?.isRunning == true
    inspectorRow(strings, "followCamera.testShake", "$FOLLOW.testShake") {
        ImGui.beginDisabled(!FollowCameraSections.canTestShake(playing))
        val clicked = strings.tippedWith(ImGui.button(strings.label("$FOLLOW.testShake.button")), "$FOLLOW.testShake.tooltip")
        if (clicked) FollowCameraSections.testShake(this)
        ImGui.endDisabled()
    }
    if (playing) inspectorRow(strings, "followCamera.trauma", "$FOLLOW.trauma") { ImGui.textDisabled("%.2f".format(state.trauma)) }
}
