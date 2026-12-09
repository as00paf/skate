package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.project.ReferenceResolver
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.gameplay.ai.AiTuning
import imgui.ImGui
import java.io.File
import java.util.Locale

private const val AI = "component.AiComponent"

/** Fields of [AiComponent] drawn by its own sections instead of the generic rows. */
internal val AI_SKIP = setOf("tuning", "state", "stateTime", "targetName", "seesTarget", "lastKnownPosition")

/**
 * Enemy AI inspector (EDT-167, GPL-74 §5):
 * - the generic rows: the profile (`.aiprofile`), faction, perception rate, removal after death, Debug Draw;
 * - **Save Profile** (writes the values shown into the profile file) and **Save as New Profile** (a new
 *   `Data/AI/<object>.aiprofile` the AI then uses); **Use Profile Values** drops the AI's own changes;
 * - the tuning rows ([AiProfileRows]), showing the values the AI plays with: its profile's, except those changed here,
 *   which are marked;
 * - the live state, read-only (it changes during Play).
 *
 * Every change to the component is written in place, so the inspector tracker makes it one undo step.
 */
fun AiComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = AI_SKIP)

    val paths = engine.assetsManager.paths
    val profile = tuningAsset.takeIf { it.isNotBlank() }?.let { AiProfiles.get(it, paths) }
    if (tuningAsset.isNotBlank() && profile == null) {
        AiProfiles.failure(tuningAsset, paths)?.let { ImGui.pushTextWrapPos(0f); MImGui.warningText(strings.getString("$AI.profile.invalid", it)); ImGui.popTextWrapPos() }
    }
    val shown = AiTuning.resolve(profile, tuning)
    val overrides = if (profile != null) AiProfileFields.overrides(tuning).map { it.name }.toSet() else emptySet()
    profileButtons(engine, profile, shown, overrides)

    AiProfileRows.draw(strings, "ai.tuning", shown, overrides) { id, set ->
        StringFields.objectPicker(engine, "ai.$id", shown.patrolRoute, beside = false) { set(it.orEmpty()) }
    }?.let { edited -> tuning = AiProfileFields.edit(tuning, shown, edited) }

    liveState(engine)
}

private fun AiComponent.profileButtons(engine: Engine, profile: AiProfile?, shown: AiProfile, overrides: Set<String>) {
    val strings = engine.stringManager
    sectionHeader(strings.getString("$AI.profile"))
    Tooltips.showIfPresent(strings, "$AI.profile${Tooltips.SUFFIX}")
    if (overrides.isNotEmpty()) {
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("$AI.profile.overrides", overrides.size, AiProfileRows.OVERRIDE_MARK))
        ImGui.popTextWrapPos()
    }
    val paths = engine.assetsManager.paths
    val target = profileFile(paths)
    val savable = profile != null && target != null && !EngineDefaults.isReference(target.path)
    ImGui.beginDisabled(!savable)
    if (strings.tippedWith(MImGui.fitButton(strings.label("$AI.profile.save", "${Icons.SAVE} ")), "$AI.profile.save.tooltip") && target != null) {
        saveProfile(target.file, shown) { e -> reportSaveFailure(engine, target.file, e) }
    }
    ImGui.endDisabled()
    val saveNewLabel = strings.label("$AI.profile.saveNew", "${Icons.PLUS} ")
    MImGui.sameLineIfFits(MImGui.buttonWidth(saveNewLabel))
    val root = paths.projectRoot
    ImGui.beginDisabled(root == null)
    if (strings.tippedWith(MImGui.fitButton(saveNewLabel), "$AI.profile.saveNew.tooltip") && root != null) {
        saveAsNewProfile(root, shown) { file, e -> reportSaveFailure(engine, file, e) }
    }
    ImGui.endDisabled()
    ImGui.beginDisabled(overrides.isEmpty())
    if (strings.tippedWith(MImGui.fitButton(strings.label("$AI.profile.useProfile", "${Icons.UNDO} ")), "$AI.profile.useProfile.tooltip")) useProfileValues()
    ImGui.endDisabled()
}

/** The project file of this AI's profile; null without one (or for a GUID nothing knows). */
internal fun AiComponent.profileFile(paths: AssetPaths): ProfileFile? {
    if (tuningAsset.isBlank()) return null
    val root = paths.projectRoot ?: return null
    val path = profilePaths.getOrPut(tuningAsset) { ReferenceResolver(paths).resolve(tuningAsset) } ?: return null
    return ProfileFile(path, File(root, path))
}

internal class ProfileFile(val path: String, val file: File)

/** Resolved profile paths by GUID (a resolve can walk the project). */
private val profilePaths = HashMap<String, String?>()

/**
 * Writes [shown] (the values the AI plays with) into its profile [file]; the AI's own changes are then dropped, since
 * the profile holds them. Called inside the inspector, so the tracker makes the component change one undo step.
 */
internal fun AiComponent.saveProfile(file: File, shown: AiProfile, failed: (Throwable) -> Unit = {}): Boolean {
    if (!writeProfile(file, shown, failed)) return false
    AiProfiles.invalidate(tuningAsset)
    tuning = AiProfile()
    return true
}

/** Writes [shown] into a new `Data/AI/<object>.aiprofile` of the project at [root], which the AI then uses. */
internal fun AiComponent.saveAsNewProfile(root: File, shown: AiProfile, failed: (File, Throwable) -> Unit = { _, _ -> }): File? {
    val file = newProfileFile(root, gameObject?.name ?: "Enemy")
    if (!writeProfile(file, shown) { failed(file, it) }) return null
    tuningAsset = AssetRegistry(root).register(file).value
    tuning = AiProfile()
    return file
}

/** Drops the AI's own values, so it plays with its profile's. */
internal fun AiComponent.useProfileValues() {
    tuning = AiProfile()
}

private fun writeProfile(file: File, profile: AiProfile, failed: (Throwable) -> Unit): Boolean = runCatching {
    file.parentFile?.mkdirs()
    file.writeText(profile.encode())
}.onFailure(failed).isSuccess

private fun reportSaveFailure(engine: Engine, file: File, e: Throwable) =
    engine.logger.logError(engine.stringManager.getString("$AI.profile.save.failed", file.name), e, source = "editor")

/** A free `Assets/Data/AI/<name>.aiprofile` (numbered when taken). */
internal fun newProfileFile(root: File, name: String): File {
    val dir = File(ProjectLayout.assetsDir(root), "Data/AI")
    val base = name.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { "Enemy" }
    var file = File(dir, "$base.${AiProfile.EXTENSION}")
    var n = 2
    while (file.exists()) file = File(dir, "$base ${n++}.${AiProfile.EXTENSION}")
    return file
}

private fun AiComponent.liveState(engine: Engine) {
    val strings = engine.stringManager
    sectionHeader(strings.getString("$AI.runtime"))
    Tooltips.showIfPresent(strings, "$AI.runtime${Tooltips.SUFFIX}")
    readOnly(engine, "state", EnumLabels.of(strings, state))
    readOnly(engine, "stateTime", String.format(Locale.ROOT, "%.1f s", stateTime))
    readOnly(engine, "targetName", targetName.ifBlank { strings.getString("$AI.targetName.none") })
    readOnly(engine, "seesTarget", strings.getString(if (seesTarget) "$AI.seesTarget.yes" else "$AI.seesTarget.no"))
    val p = lastKnownPosition
    readOnly(engine, "lastKnownPosition", String.format(Locale.ROOT, "%.1f, %.1f, %.1f", p[0], p[1], p[2]))
}

private fun readOnly(engine: Engine, field: String, value: String) {
    inspectorRow(engine.stringManager, "ai.$field", "$AI.$field") { ImGui.textDisabled(value) }
}
