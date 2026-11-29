package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.assets.AssetFolder
import com.pafoid.skate.engine.assets.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.CharacterBehaviors
import com.pafoid.skate.engine.gameplay.LocomotionPresets
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import java.io.File
import java.util.WeakHashMap

private const val PLAYER = "component.PlayerController"
private const val LOCOMOTION = "component.LocomotionComponent"

/** Runtime fields of [LocomotionComponent], shown read-only instead of as editable rows. */
private val LOCOMOTION_RUNTIME = setOf("state", "stateTime", "previousState", "speed", "airborneTime")

/** The preset each locomotion component was last loaded from, so "Save preset" writes it back. */
private val presetPaths = WeakHashMap<LocomotionComponent, String>()

/**
 * PlayerController inspector (GPL-34, GPL-40c): the behavior as a dropdown of the registered game behaviors (none =
 * the player walks with its LocomotionComponent), then the generic rows (config path as an asset reference, water
 * response, respawn delay), and the time left before a pending respawn (GPL-40d). Edits go
 * through the shared edit tracker, so each change is one undo step.
 */
fun PlayerController.imgui(engine: Engine) {
    val strings = engine.stringManager
    val none = strings.getString("$PLAYER.behaviorId.none")
    val ids = (CharacterBehaviors.ids + behaviorId).filter { it.isNotBlank() }.distinct()
    inspectorRow(strings, "player.behaviorId", "$PLAYER.behaviorId") {
        ImGui.setNextItemWidth(-1f)
        if (ImGui.beginCombo("##player.behaviorId", behaviorId.ifBlank { none })) {
            if (ImGui.selectable("$none##player.behavior.none", behaviorId.isBlank())) behaviorId = ""
            ids.forEach { id -> if (ImGui.selectable("$id##player.behavior.$id", id == behaviorId)) behaviorId = id }
            ImGui.endCombo()
        }
    }
    reflectedImgui(engine, skip = setOf("behaviorId"))
    if (!respawnIn.isNaN()) {
        inspectorRow(strings, "player.respawnIn", "$PLAYER.respawnIn") { ImGui.textDisabled("%.2f s".format(respawnIn)) }
    }
}

/**
 * LocomotionComponent inspector (GPL-40c): a preset row (load the on-foot values of a `*.character.json`, save them
 * back to a project preset), the generic tuning rows (with the animations map, state to clip), and the live state
 * read-only.
 */
fun LocomotionComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    presetRow(engine)
    reflectedImgui(engine, skip = LOCOMOTION_RUNTIME)

    sectionHeader(strings.getString("$LOCOMOTION.runtime"))
    Tooltips.showIfPresent(strings, "$LOCOMOTION.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", state.name)
    readOnly(engine, "stateTime", "%.2f s".format(stateTime))
    readOnly(engine, "speed", "%.2f m/s".format(speed))
    readOnly(engine, "airborneTime", "%.2f s".format(airborneTime))
}

private fun LocomotionComponent.readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "locomotion.$field", "$LOCOMOTION.$field") { ImGui.textDisabled(value) }
}

private fun LocomotionComponent.presetRow(engine: Engine) {
    val strings = engine.stringManager
    val current = presetPaths[this]
    inspectorRow(strings, "locomotion.preset", "$LOCOMOTION.preset") {
        AssetRefPicker.combo(engine, "locomotion.preset", current, AssetFolder.DATA) { path ->
            if (path == null) presetPaths.remove(this) else loadPreset(engine, path)
        }
        AssetRefPicker.dropTarget(AssetFolder.DATA) { loadPreset(engine, it) }
    }
    current?.let { MImGui.row("", "locomotion.preset.path") { ImGui.textDisabled(it) } }

    val savable = current != null && !EngineDefaults.isReference(current)
    inspectorRow(strings, "locomotion.savePreset", "$LOCOMOTION.savePreset") {
        ImGui.beginDisabled(!savable)
        val clicked = strings.tippedWith(ImGui.button("${strings.getString("$LOCOMOTION.savePreset.button")}##locomotion.savePreset"), "$LOCOMOTION.savePreset.tooltip")
        if (clicked && current != null) savePreset(engine, current)
        ImGui.endDisabled()
    }
}

/** Copies the on-foot values of the preset at [path]; its ground section stays with the GroundStateComponent. */
private fun LocomotionComponent.loadPreset(engine: Engine, path: String) {
    val preset = engine.assetsManager.readText(path)?.let(LocomotionPresets::read)
    if (preset == null) {
        engine.logger.log(engine.stringManager.getString("$LOCOMOTION.preset.invalid", path), LoggerService.LogLevel.WARN, source = "editor")
        return
    }
    applyPreset(preset)
    presetPaths[this] = path
}

private fun LocomotionComponent.savePreset(engine: Engine, path: String) {
    val file = File(engine.assetsManager.paths.absolute(path))
    val ground = gameObject?.getComponent<GroundStateComponent>()?.config ?: com.pafoid.skate.engine.gameplay.ground.GroundConfig()
    runCatching {
        file.parentFile?.mkdirs()
        file.writeText(LocomotionPresets.write(file.takeIf { it.isFile }?.readText(), toPreset(ground)))
    }.onFailure { engine.logger.logError(engine.stringManager.getString("$LOCOMOTION.savePreset.failed", path), it, source = "editor") }
}
