package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.help.HelpTopics
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfiles
import imgui.ImGui
import java.io.File
import java.lang.reflect.Field

/**
 * The edits behind the RagdollComponent inspector, each one undoable field change: load a `*.ragdoll.json` profile
 * asset, start from the automatic layout of the object's skeleton, go back to automatic, and save.
 */
object RagdollProfileEdits {
    private const val KEY = "component.RagdollComponent"

    val profileField: Field = RagdollComponent::class.java.getDeclaredField("profile").also { it.isAccessible = true }
    val profileRefField: Field = RagdollComponent::class.java.getDeclaredField("profileRef").also { it.isAccessible = true }

    private val json by lazy { Serializer().json }

    private fun structure(profile: RagdollProfile) = ComponentValues.Structure(json.encodeToString(RagdollProfile.serializer(), profile))

    private fun profileChange(c: RagdollComponent, to: RagdollProfile) = profileField to Change(ComponentValues.capture(c, profileField), structure(to))

    fun load(c: RagdollComponent, profile: RagdollProfile, path: String): Map<Field, Change> = linkedMapOf(
        profileChange(c, profile),
        profileRefField to Change(c.profileRef, path),
    )

    fun fromSkeleton(c: RagdollComponent): Map<Field, Change>? {
        val skeleton = c.gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return null
        val profile = RagdollBuilder.autoProfile(skeleton).takeUnless { it.isEmpty } ?: return null
        return mapOf(profileChange(c, profile))
    }

    fun automatic(c: RagdollComponent): Map<Field, Change> = linkedMapOf(
        profileChange(c, RagdollProfile()),
        profileRefField to Change(c.profileRef, ""),
    )

    fun savable(path: String): Boolean = path.isNotBlank() && !EngineDefaults.isReference(path)

    fun newAssetFile(dataDir: File, name: String): File {
        val base = name.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "Ragdoll" }
        return generateSequence(0) { it + 1 }
            .map { File(dataDir, if (it == 0) "$base${RagdollProfiles.EXTENSION}" else "${base}_$it${RagdollProfiles.EXTENSION}") }
            .first { !it.exists() }
    }

    fun save(c: RagdollComponent, file: File, path: String): Map<Field, Change> {
        file.parentFile?.mkdirs()
        file.writeText(RagdollProfiles.write(c.profile))
        return if (c.profileRef == path) emptyMap() else mapOf(profileRefField to Change(c.profileRef, path))
    }

    /** The rows drawn through the generic inspector, between the profile and Advanced. */
    val TUNING_FIELDS = setOf("totalMass", "ragdollAfterSeconds", "motorStrength")

    /** True for a ragdoll still automatic (no profile, no asset): the inspector leads with the setup card. */
    fun needsSetup(c: RagdollComponent): Boolean = c.profile.isEmpty && c.profileRef.isBlank()

    internal fun key(suffix: String) = "$KEY.$suffix"
}

/**
 * RagdollComponent inspector: an automatic ragdoll (no profile yet) leads with a setup card ("From skeleton" or a
 * profile asset); a tuned one shows the profile: the asset it comes from, its body and joint counts, "From skeleton",
 * "Automatic" and "Save". Then the mass and timing rows, and the bodies and joints themselves under Advanced, edited
 * through the generic list widgets.
 */
fun RagdollComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(System.identityHashCode(this))
    val fromSkeleton = RagdollProfileEdits.fromSkeleton(this)
    if (RagdollProfileEdits.needsSetup(this)) {
        val choice = SetupCard.Choice(RagdollProfileEdits.key("fromSkeleton"), enabled = fromSkeleton != null) {
            fromSkeleton?.let { engine.eventSystem.publish(ComponentFieldAction.Edited(this, it)) }
        }
        SetupCard.draw(strings, "ragdoll.setup.card", RAGDOLL_HELP_TOPIC, listOf(choice)) {
            if (fromSkeleton == null) wrappedHint(strings.getString(RagdollProfileEdits.key("fromSkeleton.noSkeleton")))
            profilePicker(engine)
        }
    } else {
        profileSection(engine, fromSkeleton)
    }

    // Only the saved tuning fields: the runtime state (bones built, timers) has no label and no use here
    reflectedOnly(engine, RagdollProfileEdits.TUNING_FIELDS)
    SetupCard.advanced(strings, "ragdoll") {
        StructuredFields.field(engine, this, RagdollProfileEdits.profileField,
            strings.getString(RagdollProfileEdits.key("layout")), RagdollProfileEdits.key("layout.tooltip"))
    }
    ImGui.popID()
}

private const val RAGDOLL_HELP_TOPIC = HelpTopics.RAGDOLL

private fun RagdollComponent.profilePicker(engine: Engine) {
    inspectorRow(engine.stringManager, "profileRef", RagdollProfileEdits.key("profileRef")) {
        AssetRefPicker.combo(engine, "ragdoll.profile", profileRef, AssetFolder.DATA, RagdollProfiles::isProfile) { path ->
            if (path != null) loadProfile(engine, path)
        }
        AssetRefPicker.dropTarget(AssetFolder.DATA, RagdollProfiles::isProfile) { loadProfile(engine, it) }
    }
}

private fun RagdollComponent.profileSection(engine: Engine, fromSkeleton: Map<Field, Change>?) {
    val strings = engine.stringManager
    sectionHeader(strings.getString(RagdollProfileEdits.key("profile")))
    profilePicker(engine)
    if (profileRef.isNotBlank()) MImGui.row("", "ragdoll.profile.path") { ImGui.textDisabled(profileRef) }
    wrappedHint(
        if (profile.isEmpty) strings.getString(RagdollProfileEdits.key("profile.automatic"))
        else strings.getString(RagdollProfileEdits.key("profile.counts"), profile.bodies.size, profile.joints.size),
    )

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

private fun RagdollComponent.saveProfile(engine: Engine, projectRoot: File) {
    val paths = engine.assetsManager.paths
    val file = profileRef.takeIf(RagdollProfileEdits::savable)?.let { File(paths.absolute(it)) }
        ?: RagdollProfileEdits.newAssetFile(ProjectLayout.typeDir(projectRoot, AssetFolder.DATA), gameObject?.name.orEmpty())
    runCatching { RagdollProfileEdits.save(this, file, paths.relativize(file.path)) }
        .onSuccess { if (it.isNotEmpty()) engine.eventSystem.publish(ComponentFieldAction.Edited(this, it)) }
        .onFailure { engine.logger.logError(engine.stringManager.getString(RagdollProfileEdits.key("save.failed"), file.path), it, source = "editor") }
}
