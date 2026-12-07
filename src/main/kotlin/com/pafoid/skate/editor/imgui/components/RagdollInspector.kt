package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfiles
import com.pafoid.skate.engine.core.LoggerService
import imgui.ImGui
import java.io.File
import java.lang.reflect.Field

/**
 * The edits behind the RagdollComponent inspector (PHY-34), each one undoable field change: load a `*.ragdoll.json`
 * profile asset, start from the automatic layout of the object's skeleton, go back to automatic, and save.
 */
object RagdollProfileEdits {
    private const val KEY = "component.RagdollComponent"

    val profileField: Field = RagdollComponent::class.java.getDeclaredField("profile").also { it.isAccessible = true }
    val profileRefField: Field = RagdollComponent::class.java.getDeclaredField("profileRef").also { it.isAccessible = true }

    private val json by lazy { Serializer().json }

    /** [profile] as [ComponentValues.capture] keeps the profile field, so before and after compare. */
    private fun structure(profile: RagdollProfile) = ComponentValues.Structure(json.encodeToString(RagdollProfile.serializer(), profile))

    private fun profileChange(c: RagdollComponent, to: RagdollProfile) = profileField to Change(ComponentValues.capture(c, profileField), structure(to))

    /** Copies [profile], read from the asset at [path], into [c] and remembers [path]. */
    fun load(c: RagdollComponent, profile: RagdollProfile, path: String): Map<Field, Change> = linkedMapOf(
        profileChange(c, profile),
        profileRefField to Change(c.profileRef, path),
    )

    /** The automatic layout of the object's skeleton, as an editable profile; null without a skeleton. */
    fun fromSkeleton(c: RagdollComponent): Map<Field, Change>? {
        val skeleton = c.gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return null
        val profile = RagdollBuilder.autoProfile(skeleton).takeUnless { it.isEmpty } ?: return null
        return mapOf(profileChange(c, profile))
    }

    /** Back to the automatic layout: an empty profile, no asset. */
    fun automatic(c: RagdollComponent): Map<Field, Change> = linkedMapOf(
        profileChange(c, RagdollProfile()),
        profileRefField to Change(c.profileRef, ""),
    )

    /** Whether [path] can be saved over: a project file, not an engine default. */
    fun savable(path: String): Boolean = path.isNotBlank() && !EngineDefaults.isReference(path)

    /** A free `<name>.ragdoll.json` in [dataDir] for an object called [name]. */
    fun newAssetFile(dataDir: File, name: String): File {
        val base = name.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Ragdoll" }
        return generateSequence(0) { it + 1 }
            .map { File(dataDir, if (it == 0) "$base${RagdollProfiles.EXTENSION}" else "${base}_$it${RagdollProfiles.EXTENSION}") }
            .first { !it.exists() }
    }

    /** Writes [c]'s profile to [file]; returns the change that records [path] as its asset, or none when unchanged. */
    fun save(c: RagdollComponent, file: File, path: String): Map<Field, Change> {
        file.parentFile?.mkdirs()
        file.writeText(RagdollProfiles.write(c.profile))
        return if (c.profileRef == path) emptyMap() else mapOf(profileRefField to Change(c.profileRef, path))
    }

    internal fun key(suffix: String) = "$KEY.$suffix"
}

/**
 * RagdollComponent inspector (PHY-34): mass and timing rows, then the profile: the asset it comes from, its body and
 * joint counts (or "automatic"), "From skeleton", "Automatic" and "Save", and the bodies and joints themselves, edited
 * through the generic list widgets.
 */
fun RagdollComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine, setOf("profile", "profileRef"))

    sectionHeader(strings.getString(RagdollProfileEdits.key("profile")))
    inspectorRow(strings, "profileRef", RagdollProfileEdits.key("profileRef")) {
        AssetRefPicker.combo(engine, "ragdoll.profile", profileRef, AssetFolder.DATA, RagdollProfiles::isProfile) { path ->
            if (path != null) loadProfile(engine, path)
        }
        AssetRefPicker.dropTarget(AssetFolder.DATA, RagdollProfiles::isProfile) { loadProfile(engine, it) }
    }
    if (profileRef.isNotBlank()) MImGui.row("", "ragdoll.profile.path") { ImGui.textDisabled(profileRef) }
    wrappedHint(
        if (profile.isEmpty) strings.getString(RagdollProfileEdits.key("profile.automatic"))
        else strings.getString(RagdollProfileEdits.key("profile.counts"), profile.bodies.size, profile.joints.size),
    )

    val fromSkeleton = RagdollProfileEdits.fromSkeleton(this)
    ImGui.beginDisabled(fromSkeleton == null)
    if (strings.tipped(MImGui.fitButton(strings.label(RagdollProfileEdits.key("fromSkeleton"))), RagdollProfileEdits.key("fromSkeleton"))) {
        fromSkeleton?.let { engine.eventSystem.publish(ComponentFieldAction.Edited(this, it)) }
    }
    ImGui.endDisabled()
    if (fromSkeleton == null) wrappedHint(strings.getString(RagdollProfileEdits.key("fromSkeleton.noSkeleton")))

    ImGui.beginDisabled(profile.isEmpty && profileRef.isBlank())
    if (strings.tipped(MImGui.fitButton(strings.label(RagdollProfileEdits.key("automatic"))), RagdollProfileEdits.key("automatic"))) {
        engine.eventSystem.publish(ComponentFieldAction.Edited(this, RagdollProfileEdits.automatic(this)))
    }
    ImGui.endDisabled()

    val projectRoot = engine.assetsManager.paths.projectRoot
    ImGui.beginDisabled(profile.isEmpty || projectRoot == null)
    if (strings.tipped(MImGui.fitButton(strings.label(RagdollProfileEdits.key("save"))), RagdollProfileEdits.key("save"))) {
        projectRoot?.let { saveProfile(engine, it) }
    }
    ImGui.endDisabled()

    StructuredFields.field(engine, this, RagdollProfileEdits.profileField,
        strings.getString(RagdollProfileEdits.key("layout")), RagdollProfileEdits.key("layout.tooltip"))
    ImGui.popID()
}

private fun RagdollComponent.loadProfile(engine: Engine, path: String) {
    val stored = engine.assetsManager.paths.relativize(path)
    val profile = engine.assetsManager.readText(path)?.let(RagdollProfiles::read)
    if (profile == null) {
        engine.logger.log(engine.stringManager.getString(RagdollProfileEdits.key("profile.invalid"), path), LoggerService.LogLevel.WARN, source = "editor")
        return
    }
    engine.eventSystem.publish(ComponentFieldAction.Edited(this, RagdollProfileEdits.load(this, profile, stored)))
}

/** Saves over the profile's asset, or into a new `Data/<object>.ragdoll.json` when it has none (or an engine one). */
private fun RagdollComponent.saveProfile(engine: Engine, projectRoot: File) {
    val paths = engine.assetsManager.paths
    val file = profileRef.takeIf(RagdollProfileEdits::savable)?.let { File(paths.absolute(it)) }
        ?: RagdollProfileEdits.newAssetFile(ProjectLayout.typeDir(projectRoot, AssetFolder.DATA), gameObject?.name.orEmpty())
    runCatching { RagdollProfileEdits.save(this, file, paths.relativize(file.path)) }
        .onSuccess { if (it.isNotEmpty()) engine.eventSystem.publish(ComponentFieldAction.Edited(this, it)) }
        .onFailure { engine.logger.logError(engine.stringManager.getString(RagdollProfileEdits.key("save.failed"), file.path), it, source = "editor") }
}
