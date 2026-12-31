package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import imgui.ImGui

private const val FOLLOW = "component.FollowCameraComponent"

object FollowCameraSections {

    class Section(val key: String, val fields: List<String>, val switch: String? = null, val dependents: Set<String> = emptySet())

    val ALL: List<Section> = listOf(
        Section(
            "follow",
            listOf(
                "targetName", "distance", "pivotHeight", "followSharpness", "bodyAimSharpness", "maxTrail",
                "usePlayerPresets", "presetSharpness",
            ),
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
        Section(
            "lowCeilings", listOf("duckUnderCeilings", "duckHeadroom", "duckSharpness"),
            switch = "duckUnderCeilings", dependents = setOf("duckHeadroom", "duckSharpness"),
        ),
        Section("speed", listOf("speedFov", "speedFovAt", "lookAhead", "lookAheadMax")),
        Section("shake", listOf("shakeDecay", "shakeMaxOffset", "shakeMaxRoll", "shakeFrequency", "impactShakeImpulse", "impactShake")),
        Section("water", listOf("waterBand", "swimPivotHeight", "underwaterMinPitch", "underwaterMaxPitch")),
    )

    val fields: List<String> get() = ALL.flatMap { it.fields }

    fun enabled(camera: FollowCameraComponent, field: String): Boolean {
        val section = ALL.firstOrNull { field in it.dependents } ?: return true
        return when (section.switch) {
            "usePlayerPresets" -> camera.usePlayerPresets
            "autoAlign" -> camera.autoAlign
            "collision" -> camera.collision
            "duckUnderCeilings" -> camera.collision && camera.duckUnderCeilings
            else -> true
        }
    }

    fun canTestShake(playing: Boolean): Boolean = playing

    fun testShake(camera: FollowCameraComponent) = camera.shake(camera.impactShake)
}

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
