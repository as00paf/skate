package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.LocomotionPresets
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.ground.GroundConfig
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

/** The animations map each locomotion component owns (see [ownAnimations]). */
private val ownedAnimations = WeakHashMap<LocomotionComponent, Map<String, String>>()

/**
 * Only `*.character.json` files are locomotion presets (EDT-121). Any other JSON object of the Data folder parses as a
 * default preset (unknown keys are ignored), so offering it would silently reset the tuning, and Save would replace
 * that file with a preset.
 */
internal fun isLocomotionPreset(path: String): Boolean = path.lowercase().endsWith(LOCOMOTION_PRESET_SUFFIX)

private const val LOCOMOTION_PRESET_SUFFIX = ".character.json"

/**
 * Gives this component its own copy of [LocomotionComponent.animations] before the inspector edits the map in place
 * (EDT-121). The component copies the default and presets itself (GPL-51); this covers what it cannot, such as a
 * map handed to its constructor or assigned by code and still shared with others, where an edit would change them
 * too. Copies once per map, so the map editor keeps its key draft.
 */
internal fun LocomotionComponent.ownAnimations() {
    if (ownedAnimations[this] === animations) return
    animations = LinkedHashMap(animations)
    ownedAnimations[this] = animations
}

/** The respawn delay only matters when water makes the player bail (GPL-34); the inspector greys it out otherwise. */
internal fun PlayerController.respawnDelayApplies(): Boolean = waterResponse != WaterResponse.NONE

/**
 * PlayerController inspector (GPL-34, GPL-40c): a Water section with the water response (a dropdown of
 * [WaterResponse]'s translated values), the respawn delay (greyed out when water does nothing) and the time left
 * before a pending respawn (GPL-40d). Edits go through the shared edit tracker, so each change is one undo step.
 */
fun PlayerController.imgui(engine: Engine) {
    val strings = engine.stringManager
    sectionHeader(strings.getString("$PLAYER.water"))
    Tooltips.showIfPresent(strings, "$PLAYER.water${Tooltips.SUFFIX}")
    reflectedImgui(engine, skip = setOf("respawnDelay"))
    ImGui.beginDisabled(!respawnDelayApplies())
    reflectedImgui(engine, skip = setOf("waterResponse"))
    ImGui.endDisabled()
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
    ownAnimations()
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
        AssetRefPicker.combo(engine, "locomotion.preset", current, AssetFolder.DATA, ::isLocomotionPreset) { path ->
            if (path == null) presetPaths.remove(this) else loadPreset(engine, path)
        }
        AssetRefPicker.dropTarget(AssetFolder.DATA, ::isLocomotionPreset) { loadPreset(engine, it) }
    }
    current?.let { MImGui.row("", "locomotion.preset.path") { ImGui.textDisabled(it) } }

    val savable = current != null && !EngineDefaults.isReference(current)
    inspectorRow(strings, "locomotion.savePreset", "$LOCOMOTION.savePreset") {
        ImGui.beginDisabled(!savable)
        val clicked = strings.tippedWith(ImGui.button(strings.label("$LOCOMOTION.savePreset.button")), "$LOCOMOTION.savePreset.tooltip")
        if (clicked && current != null) savePreset(engine, current)
        ImGui.endDisabled()
    }
}

/** Copies the on-foot values of the preset at [path]; its ground section stays with the GroundStateComponent. */
private fun LocomotionComponent.loadPreset(engine: Engine, path: String) {
    val preset = path.takeIf(::isLocomotionPreset)?.let(engine.assetsManager::readText)?.let(LocomotionPresets::read)
    if (preset == null) {
        engine.logger.log(engine.stringManager.getString("$LOCOMOTION.preset.invalid", path), LoggerService.LogLevel.WARN, source = "editor")
        return
    }
    applyPreset(preset)
    presetPaths[this] = path
}

private fun LocomotionComponent.savePreset(engine: Engine, path: String) {
    val file = File(engine.assetsManager.paths.absolute(path))
    val ground = gameObject?.getComponent<GroundStateComponent>()?.config ?: GroundConfig()
    runCatching {
        file.parentFile?.mkdirs()
        file.writeText(LocomotionPresets.write(file.takeIf { it.isFile }?.readText(), toPreset(ground)))
    }.onFailure { engine.logger.logError(engine.stringManager.getString("$LOCOMOTION.savePreset.failed", path), it, source = "editor") }
}
