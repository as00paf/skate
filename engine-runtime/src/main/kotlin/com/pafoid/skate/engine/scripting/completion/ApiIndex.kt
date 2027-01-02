package com.pafoid.skate.engine.scripting.completion

import com.pafoid.skate.engine.scripting.api.ScriptAchievements
import com.pafoid.skate.engine.scripting.api.ScriptAction
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAiStateChange
import com.pafoid.skate.engine.scripting.api.ScriptAiTargetSpotted
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvent
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.ScriptAudioSource
import com.pafoid.skate.engine.scripting.api.ScriptBinding
import com.pafoid.skate.engine.scripting.api.ScriptBreak
import com.pafoid.skate.engine.scripting.api.ScriptCharacter
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptCollision
import com.pafoid.skate.engine.scripting.api.ScriptContact
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptControl
import com.pafoid.skate.engine.scripting.api.ScriptControls
import com.pafoid.skate.engine.scripting.api.ScriptCurrency
import com.pafoid.skate.engine.scripting.api.ScriptDestructible
import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptGame
import com.pafoid.skate.engine.scripting.api.ScriptHealth
import com.pafoid.skate.engine.scripting.api.ScriptHooks
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardEntry
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardResult
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboards
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptMaterial
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.ScriptNavPath
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptNetGame
import com.pafoid.skate.engine.scripting.api.ScriptNetPlayer
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.api.ScriptPreload
import com.pafoid.skate.engine.scripting.api.ScriptQuestReward
import com.pafoid.skate.engine.scripting.api.ScriptQuests
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.ScriptRandom
import com.pafoid.skate.engine.scripting.api.ScriptRandomStream
import com.pafoid.skate.engine.scripting.api.ScriptRaycastHit
import com.pafoid.skate.engine.scripting.api.ScriptRenderer
import com.pafoid.skate.engine.scripting.api.ScriptReplay
import com.pafoid.skate.engine.scripting.api.ScriptReplayVideo
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.ScriptSaves
import com.pafoid.skate.engine.scripting.api.ScriptScatterItem
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.api.ScriptShop
import com.pafoid.skate.engine.scripting.api.ScriptSkills
import com.pafoid.skate.engine.scripting.api.ScriptStatModifier
import com.pafoid.skate.engine.scripting.api.ScriptStats
import com.pafoid.skate.engine.scripting.api.ScriptSystemContext
import com.pafoid.skate.engine.scripting.api.ScriptTime
import com.pafoid.skate.engine.scripting.api.ScriptTransform
import com.pafoid.skate.engine.scripting.api.ScriptUiButton
import com.pafoid.skate.engine.scripting.api.ScriptUiClick
import com.pafoid.skate.engine.scripting.api.ScriptUiElement
import com.pafoid.skate.engine.scripting.api.ScriptUiFocusChange
import com.pafoid.skate.engine.scripting.api.ScriptUiProgressBar
import com.pafoid.skate.engine.scripting.api.ScriptUiSlider
import com.pafoid.skate.engine.scripting.api.ScriptUiSliderChange
import com.pafoid.skate.engine.scripting.api.ScriptUiText
import com.pafoid.skate.engine.scripting.api.ScriptUiTextInput
import com.pafoid.skate.engine.scripting.api.ScriptUiTextSubmit
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import com.pafoid.skate.engine.scripting.api.ScriptWeaponAmmo
import com.pafoid.skate.engine.scripting.api.ScriptWeapons
import com.pafoid.skate.engine.scripting.api.ScriptWheel
import com.pafoid.skate.engine.scripting.api.ScriptWorldText
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KProperty1
import kotlin.reflect.KType

data class ApiMember(
    val name: String,
    val kind: CompletionKind,
    /** Name of the [ApiType] a property/method result has, or null when unknown or primitive. */
    val type: String?,
    val signature: String,
    val doc: String?,
)

data class ApiType(val name: String, val members: List<ApiMember>) {
    fun member(name: String): ApiMember? = members.firstOrNull { it.name == name }
}

/**
 * Index of the public script API. Built by reflection over the script API interfaces so it cannot drift from the
 * API; curated docs are attached by `Type.member` key. Types are looked up by simple name.
 */
class ApiIndex(types: Collection<ApiType>, val roots: Map<String, String> = mapOf("ctx" to "ScriptContext")) {
    private val byName = types.associateBy { it.name }

    val types: Collection<ApiType> get() = byName.values

    fun type(name: String?): ApiType? = name?.let { byName[it] }

    fun withType(type: ApiType): ApiIndex = ApiIndex(byName.values.filter { it.name != type.name } + type, roots)
}

private val API: List<KClass<*>> = listOf(
    ScriptContext::class, ScriptTransform::class, ScriptEntity::class, ScriptRigidBody::class, ScriptVehicle::class, ScriptWheel::class, ScriptScatterItem::class,
    ScriptVehicleDriver::class, ScriptDrivingPath::class,
    ScriptScene::class, ScriptInput::class, ScriptPhysics::class, ScriptRaycastHit::class, ScriptSaves::class, ScriptGame::class, ScriptEvents::class,
    ScriptTime::class, ScriptLog::class, ScriptRandom::class, ScriptRandomStream::class,
    ScriptNavigation::class, ScriptNavPath::class, ScriptNavAgent::class, ScriptAi::class, ScriptAiStateChange::class,
    ScriptAiTargetSpotted::class, ScriptHealth::class, ScriptAnimator::class, ScriptAnimationEvent::class, ScriptUiClick::class,
    ScriptUiFocusChange::class, ScriptHooks::class, ScriptSystemContext::class, ScriptAction::class,
    ScriptMaterial::class, ScriptRenderer::class, ScriptUiText::class, ScriptUiElement::class, ScriptUiButton::class,
    ScriptUiSlider::class, ScriptUiSliderChange::class, ScriptUiProgressBar::class,
    ScriptUiTextInput::class, ScriptUiTextSubmit::class, ScriptAudioSource::class, ScriptWorldText::class,
    ScriptCollision::class, ScriptContact::class, ScriptBreak::class, ScriptDestructible::class,
    ScriptCharacter::class,
    ScriptRagdoll::class, ScriptParticleEmitter::class, ScriptClouds::class, ScriptFollowCamera::class,
    ScriptMountRider::class,
    ScriptLeaderboards::class, ScriptLeaderboardResult::class, ScriptLeaderboardEntry::class,
    ScriptLeaderboardSubmit::class, ScriptNet::class, ScriptNetPlayer::class, ScriptNetGame::class,
    ScriptAchievements::class, ScriptQuests::class, ScriptQuestReward::class,
    ScriptCurrency::class, ScriptShop::class,
    ScriptSkills::class,
    ScriptStats::class, ScriptStatModifier::class, ScriptWeapons::class, ScriptWeaponAmmo::class,
    ScriptControls::class, ScriptControl::class, ScriptBinding::class,
    ScriptReplay::class, ScriptReplayVideo::class,
    ScriptPreload::class,
)

private val PACKAGE_PREFIX = Regex("\\b(?:[a-z_][a-z0-9_]*\\.)+(?=[A-Z])")
private val OBJECT_METHODS = setOf("equals", "hashCode", "toString")

private fun render(t: KType) = t.toString().replace(PACKAGE_PREFIX, "")

private fun typeName(t: KType): String? =
    if (t.toString().startsWith("kotlin.collections.MutableMap")) "MutableMap" else (t.classifier as? KClass<*>)?.simpleName

fun apiIndexFromReflection(): ApiIndex =
    ApiIndex(API.map { build(it) } + vector() + mapType("Map", mutable = false) + mapType("MutableMap", mutable = true))

private fun build(kc: KClass<*>): ApiType {
    val owner = checkNotNull(kc.simpleName) { "$kc has no name" }
    val members = mutableListOf<ApiMember>()
    kc.members.filterIsInstance<KProperty1<*, *>>().forEach { p ->
        val kw = if (p is KMutableProperty<*>) "var" else "val"
        members += ApiMember(
            p.name, CompletionKind.PROPERTY, typeName(p.returnType),
            "$kw ${p.name}: ${render(p.returnType)}", Docs.of(owner, p.name),
        )
    }
    kc.members.filterIsInstance<KFunction<*>>().filter { it.name !in OBJECT_METHODS }.forEach { f ->
        val params = f.parameters.drop(1).joinToString(", ") { "${it.name}: ${render(it.type)}" }
        val generics = f.typeParameters.takeIf { it.isNotEmpty() }
            ?.joinToString(prefix = "<", postfix = "> ") { tp ->
                tp.name + (tp.upperBounds.firstOrNull()?.let { " : ${render(it)}" } ?: "")
            }.orEmpty()
        members += ApiMember(
            f.name, CompletionKind.METHOD, typeName(f.returnType),
            "fun $generics${f.name}($params): ${render(f.returnType)}", Docs.of(owner, f.name),
        )
    }
    return ApiType(owner, members.sortedBy { it.name })
}

/** Scripts see JOML's Vector3f; only the commonly used, safe subset is suggested. */
private fun vector() = ApiType(
    "Vector3f",
    listOf(
        ApiMember("x", CompletionKind.PROPERTY, null, "var x: Float", Docs.of("Vector3f", "x")),
        ApiMember("y", CompletionKind.PROPERTY, null, "var y: Float", Docs.of("Vector3f", "y")),
        ApiMember("z", CompletionKind.PROPERTY, null, "var z: Float", Docs.of("Vector3f", "z")),
        ApiMember("length", CompletionKind.METHOD, null, "fun length(): Float", Docs.of("Vector3f", "length")),
        ApiMember("normalize", CompletionKind.METHOD, "Vector3f", "fun normalize(): Vector3f", Docs.of("Vector3f", "normalize")),
        ApiMember("add", CompletionKind.METHOD, "Vector3f", "fun add(v: Vector3f): Vector3f", Docs.of("Vector3f", "add")),
        ApiMember("sub", CompletionKind.METHOD, "Vector3f", "fun sub(v: Vector3f): Vector3f", Docs.of("Vector3f", "sub")),
        ApiMember("mul", CompletionKind.METHOD, "Vector3f", "fun mul(scalar: Float): Vector3f", Docs.of("Vector3f", "mul")),
        ApiMember("dot", CompletionKind.METHOD, null, "fun dot(v: Vector3f): Float", Docs.of("Vector3f", "dot")),
    ),
)

private fun mapType(name: String, mutable: Boolean): ApiType {
    val members = mutableListOf(
        ApiMember("get", CompletionKind.METHOD, null, "operator fun get(key: String): Any?", Docs.of("Map", "get")),
        ApiMember("containsKey", CompletionKind.METHOD, null, "fun containsKey(key: String): Boolean", Docs.of("Map", "containsKey")),
    )
    if (mutable) {
        members += ApiMember("put", CompletionKind.METHOD, null, "fun put(key: String, value: Any?): Any?", Docs.of("Map", "put"))
    }
    return ApiType(name, members)
}

internal object Docs {
    @Suppress("MemberNameEqualsClassName")
    private val docs = mapOf(
        "ScriptContext.entity" to "The entity this script is attached to.",
        "ScriptContext.scene" to "Find other entities in the running scene.",
        "ScriptContext.input" to "Keyboard, mouse and named-action input.",
        "ScriptContext.physics" to "Physics queries such as gravity and raycasts.",
        "ScriptContext.events" to "String-keyed event bus shared by all scripts.",
        "ScriptContext.time" to "Frame timing.",
        "ScriptContext.log" to "Writes to the editor console (Engine tab).",
        "ScriptContext.properties" to "Inspector-exposed string values stored on the script component.",
        "ScriptContext.state" to "Values that survive hot reloads of this script instance.",
        "ScriptContext.reloadCount" to "How many times this script was hot reloaded; 0 on first creation.",
        "ScriptTransform.position" to
            "Position relative to the parent (the world without one), mutable and backed by the entity's " +
            "transform.",
        "ScriptTransform.rotation" to "Euler XYZ angles in degrees, live: rotation.y += 90 * dt turns the entity.",
        "ScriptTransform.orientation" to
            "The rotation as a quaternion (x, y, z, w): a copy, read it again after a change.",
        "ScriptTransform.setOrientation" to
            "Sets the rotation from a quaternion (normalized); rotation then shows its Euler angles.",
        "ScriptTransform.scale" to "Scale per axis.",
        "ScriptTransform.worldPosition" to
            "Where the entity is in the world, through all its parents (a copy); on a bone, where the bone was in " +
            "the last frame, moved along with the character since.",
        "ScriptTransform.worldOrientation" to "The rotation in the world as a quaternion (x, y, z, w), a copy.",
        "ScriptEntity.id" to "Unique id of the entity.",
        "ScriptEntity.name" to "Entity name (editable).",
        "ScriptEntity.transform" to "The entity's transform.",
        "ScriptEntity.getComponent" to
            "Returns a whitelisted component facade (e.g. RigidBody) or null when the entity lacks it.",
        "ScriptEntity.hasComponent" to "True when the entity has the given component.",
        "ScriptEntity.component" to
            "Looks a component facade up by name (e.g. \"RigidBody\", \"Ragdoll\", \"ParticleEmitter\", " +
            "\"FollowCamera\", \"MountRider\"); null when absent.",
        "ScriptEntity.data" to
            "Fields of a script component (e.g. data(\"Coin\")[\"value\"]), live and typed; null when the entity " +
            "lacks it.",
        "ScriptEntity.active" to "False disables the entity: systems skip it (its scripts stop, and start again " +
            "when active) and it and its children are not drawn and leave physics. Active again, bodies return at " +
            "their Transform, at rest or with a velocity set meanwhile.",
        "ScriptEntity.visible" to "False hides the entity and its children; it keeps running.",
        "ScriptEntity.parent" to "The entity this one hangs under; null at the top of the scene.",
        "ScriptEntity.children" to "The entities directly under this one, in hierarchy order; empty without children.",
        "ScriptEntity.setParent" to "Moves the entity under parent (null: the top of the scene), keeping its world " +
            "position unless keepWorldPosition is false; false for a cycle or an entity outside the scene.",
        "ScriptHooks.component" to
            "Registers a data-only component type (script:Name) whose fields and types come from the defaults map; " +
            "replicated fields sync online.",
        "ScriptHooks.system" to "Registers a system run each frame (update, fixedUpdate or lateUpdate) with the entities having every required component.",
        "ScriptHooks.actionPreset" to "Registers input actions under a preset id; actions the project already defines keep their bindings.",
        "ScriptHooks.action" to "Builds an action for actionPreset from key codes, gamepad buttons and gamepad axes.",
        "ScriptHooks.itemSet" to "Registers an item set: item definition files by project-relative path.",
        "ScriptHooks.option" to "Registers a pause menu option cycling through values; onChange gets the chosen value.",
        "ScriptHooks.on" to "Calls the handler with the payload of each engine or project event of that name.",
        "ScriptSystemContext.entities" to "Entities with every required component, in scene order.",
        "ScriptSystemContext.scene" to "Find entities in the running scene.",
        "ScriptSystemContext.time" to "Frame timing of this system.",
        "ScriptSystemContext.input" to "Keyboard, mouse and named-action input.",
        "ScriptSystemContext.log" to "Writes to the editor console under the script's path.",
        "ScriptSystemContext.events" to "Events shared by the project scripts, and engine events.",
        "ScriptAction.id" to "The action id.",
        "ScriptAction.keys" to "GLFW key codes bound by default.",
        "ScriptAction.buttons" to "Gamepad buttons bound by default.",
        "ScriptAction.axes" to "Gamepad axes bound by default.",
        "ScriptRigidBody.mass" to "Mass in kilograms.",
        "ScriptRigidBody.linearVelocity" to "Linear velocity in m/s.",
        "ScriptRigidBody.angularVelocity" to "Angular velocity in rad/s.",
        "ScriptRigidBody.gravityScale" to "Multiplies the world gravity on this body (0 floats, negative rises); " +
            "live, in Play too.",
        "ScriptRigidBody.useCCD" to "Continuous collision: a fast, small body sweeps its path instead of passing " +
            "through thin walls; always false on a character body.",
        "ScriptRigidBody.teleport" to "Moves the body to a position (and Euler rotation in degrees), stopped; false for NaN or infinite input.",
        "ScriptScene.find" to "First entity with the given name, or null.",
        "ScriptScene.findAll" to "All entities with the given name.",
        "ScriptScene.name" to "Name of the running scene.",
        "ScriptScene.clouds" to "The scene's clouds, to change the weather; null when its root has no Cloud Layer.",
        "ScriptScene.load" to "Enters the scene with that name as saved once this frame is done, even the running " +
            "one; false when there is none. Values that must survive go in ctx.saves.data.",
        "ScriptScene.destroy" to "Removes the entity and its children at the end of this frame's script update; false when not in the scene.",
        "ScriptScene.restart" to "Restarts the scene as the pause menu's Restart does, once this frame is done; false when unavailable.",
        "ScriptScene.spawn" to "Creates a prefab (project asset path, or engine id such as \"crate\") at a world " +
            "position, under an optional parent; null (warned) when it cannot.",
        "ScriptScene.spawnPrimitive" to "Creates a cube, sphere, cylinder or plane with a collider and a static, " +
            "dynamic or no body; null (warned) for an unknown shape.",
        "ScriptScene.preload" to "Loads prefabs in the background so that spawning them later does not stop the " +
            "game; the callback runs once they are loaded. Returns the progress.",
        "ScriptPreload.progress" to "How much is loaded, 0 to 1; never falls.",
        "ScriptPreload.ready" to "True once everything is loaded, except failures.",
        "ScriptPreload.cancelled" to "True when the scene changed first: it never gets ready.",
        "ScriptPreload.failures" to "What could not be loaded: its path and why.",
        "ScriptHealth.current" to "Current health (read only).",
        "ScriptHealth.max" to "Maximum health (read only).",
        "ScriptHealth.dead" to "True once current health reached 0.",
        "ScriptMaterial.color" to "Base color, RGBA in [0, 1]; reads a copy, assign to change it.",
        "ScriptMaterial.emissive" to "Emissive color, RGB (black = no glow); reads a copy, assign to change it.",
        "ScriptRenderer.model" to "Asset path of the model shown now; null without one.",
        "ScriptRenderer.material" to "Asset path of the .skmat shown now; null when the material comes from no file.",
        "ScriptRenderer.loading" to "True until what was asked for is shown or has failed.",
        "ScriptRenderer.setModel" to "Shows another model (asset path, GUID or engine: reference): in this frame " +
            "when it is loaded already, else read in the background; the old look stays until it is ready, and for " +
            "good when the file cannot be used (logged).",
        "ScriptRenderer.setMaterial" to "Shows a .skmat on every part, read as for setModel; null shows the " +
            "model's own materials. Changes together with a model asked for meanwhile.",
        "ScriptUiText.key" to "String-table key of the text shown, translated in the current language.",
        "ScriptUiText.args" to "Values filling the key's format placeholders, in order.",
        "ScriptUiText.color" to "Text color, RGBA in [0, 1]; its alpha fades the outline and shadow; reads a copy, " +
            "assign to change it.",
        "ScriptUiText.outlineColor" to "Color of the edge around the letters, RGBA; reads a copy, assign to change it.",
        "ScriptUiText.outlineWidth" to "Width of the edge in canvas units, up to about a tenth of the font size; " +
            "0 = none.",
        "ScriptUiText.shadowColor" to "Color of the drop shadow, RGBA; reads a copy, assign to change it.",
        "ScriptUiText.shadowX" to "Shadow offset to the right in canvas units; no shadow while shadowX and " +
            "shadowY are 0.",
        "ScriptUiText.shadowY" to "Shadow offset down in canvas units.",
        "ScriptUiText.visible" to "Whether the UI element is shown.",
        "ScriptWorldText.key" to "String-table key of the text, translated in the current language; empty shows text.",
        "ScriptWorldText.args" to "Values filling the key's placeholders; an @some.key arg is that key's text.",
        "ScriptWorldText.text" to "Text shown as is, only while key is empty; \\n starts a new line.",
        "ScriptWorldText.color" to "Text color, RGBA in [0, 1] (alpha 0 hides it); reads a copy, assign to change it.",
        "ScriptUiButton.labelKey" to "String-table key of the button's label, translated in the current language.",
        "ScriptUiButton.labelArgs" to "Values filling the label's placeholders; an @some.key arg is that key's text.",
        "ScriptUiElement.visible" to "Whether the element and its children are shown; on a canvas, the whole canvas.",
        "ScriptUiElement.interactable" to "When false, the element and its children ignore clicks and focus.",
        "ScriptUiElement.focused" to "True while this button, slider or list has the keyboard/gamepad focus.",
        "ScriptUiElement.focus" to "Gives this button, slider or list the focus at the next UI update that shows it.",
        "ScriptUiSlider.value" to "Where the slider stands; a write is clamped, rounded to step and sends no event.",
        "ScriptUiSlider.min" to "Value at the left end of the track; see setRange.",
        "ScriptUiSlider.max" to "Value at the right end of the track; see setRange.",
        "ScriptUiSlider.step" to "Distance between two values, and what one key press adds; 0 slides freely.",
        "ScriptUiSlider.enabled" to "When false, the slider is dimmed and ignores mouse, keyboard and gamepad.",
        "ScriptUiSlider.setRange" to "Sets both ends of the track and clamps value; false for bad ends.",
        "ScriptUiSliderChange.entity" to "The entity of the slider the player moved (event ui.value_changed).",
        "ScriptUiSliderChange.value" to "The slider's new value.",
        "ScriptUiProgressBar.value" to "How much of the bar is filled, 0 to 1; a write is clamped, NaN ignored.",
        "ScriptUiTextInput.text" to "What the player typed; setting it is clipped to maxLength characters.",
        "ScriptUiTextInput.maxLength" to "Most characters the text input takes.",
        "ScriptUiTextInput.keyboardOpen" to "True while the text input's on-screen keyboard is open.",
        "ScriptUiTextSubmit.entity" to "The submitted text input's entity (event ui.text_submitted).",
        "ScriptUiTextSubmit.text" to "The text the input held when submitted.",
        "ScriptAudioSource.volume" to "Playback volume, clamped to [0, 1].",
        "ScriptAudioSource.loops" to "True to restart the clip when it ends.",
        "ScriptAudioSource.isPlaying" to "True while the clip plays (false when stopped or paused).",
        "ScriptAudioSource.play" to "Plays the clip from the start, or resumes it when paused.",
        "ScriptAudioSource.stop" to "Stops playback and rewinds to the start.",
        "ScriptAudioSource.pause" to "Pauses playback; play() resumes it.",
        "ScriptAudioSource.position" to "Seconds into the clip; set it to jump, or before play() to start there.",
        "ScriptAudioSource.pitch" to
            "Speed and pitch: 1 as the file, 2 an octave up and twice as fast; clamped to [0.1, 4].",
        "ScriptAudioSource.fadeTo" to "Moves volume evenly to target (0 to 1) in seconds; setting volume ends it.",
        "ScriptInput.isKeyDown" to "True while the key (GLFW key code) is held.",
        "ScriptInput.isKeyPressed" to "True on the frame the key was pressed.",
        "ScriptInput.isKeyReleased" to "True on the frame the key was released.",
        "ScriptInput.isMouseButtonDown" to "True while the mouse button is held.",
        "ScriptInput.action" to "Value of a named input action in [-1, 1]; 0 when unknown.",
        "ScriptInput.isActionDown" to "True while the named action is held.",
        "ScriptInput.wasActionPressed" to "True on the frame the named action was pressed.",
        "ScriptInput.pushContext" to "Pushes an input context: (id) with the project's priority and blocking, or (id, priority, \"none\"|\"consume\"|\"all\"); returns a handle. Popped when the script is destroyed or reloaded.",
        "ScriptInput.popContext" to "Pops a context pushed by this script; false when already popped.",
        "ScriptInput.player" to "Local player n's input, 0-based (0 = first gamepad): same reads, from that player's " +
            "gamepad only; keys and mouse always false.",
        "ScriptInput.playerCount" to "Local players whose gamepad is connected.",
        "ScriptInput.isConnected" to "On a player(n) view: true while that player's gamepad is connected. " +
            "ctx.input itself always is.",
        "ScriptPhysics.gravity" to "World gravity vector.",
        "ScriptPhysics.raycast" to "Distance to the closest hit along from->to, or null.",
        "ScriptPhysics.raycastHit" to "Closest hit along from->to (entity, point, normal, distance), or null.",
        "ScriptRaycastHit.entity" to "The entity that was hit; null for colliders without one (terrain).",
        "ScriptRaycastHit.point" to "World-space hit position.",
        "ScriptRaycastHit.normal" to "World-space surface normal at the hit.",
        "ScriptRaycastHit.distance" to "Distance from the ray start to the hit.",
        "ScriptCollision.self" to "The entity this report is for (event physics.collision, onCollisionEnter).",
        "ScriptCollision.other" to "The entity it hit.",
        "ScriptCollision.point" to "World-space contact point.",
        "ScriptCollision.normal" to "World-space contact normal, pointing away from other.",
        "ScriptCollision.impulse" to "Strength of the hit: closing speed times reduced mass; 0 for a resting touch.",
        "ScriptContact.self" to "The entity this report is for; for trigger events, the trigger.",
        "ScriptContact.other" to "The other entity.",
        "ScriptPhysics.overlapBox" to "Entities touching a box (center, halfExtents, yaw degrees), nearest first.",
        "ScriptScatterItem.ruleId" to "Id of the scatter rule that placed the item.",
        "ScriptScatterItem.isRecording" to "True while the terrain remembers what happens to the item (Play, exported game).",
        "ScriptScatterItem.detach" to "Takes the item out of the terrain before moving or keeping it; recorded as taken.",
        "ScriptVehicle.throttle" to "-1 (reverse) to 1 (forward); set every frame.",
        "ScriptVehicle.steering" to "-1 (left) to 1 (right).",
        "ScriptVehicle.brake" to "0 (off) to 1 (full brake).",
        "ScriptVehicle.handBrake" to "0 (off) to 1 (full hand brake), usually on the rear wheels.",
        "ScriptVehicle.speed" to "Speed along forward in m/s; negative while reversing.",
        "ScriptVehicle.forward" to "Chassis forward direction in world space.",
        "ScriptVehicle.groundedWheels" to "Wheels touching the ground at the last physics step.",
        "ScriptVehicle.rpm" to "Engine RPM after the last physics step, never negative; 0 before the first.",
        "ScriptVehicle.gear" to "Gear after the last physics step: 1 is first, 0 neutral, -1 the first reverse gear.",
        "ScriptVehicle.wheels" to "Each wheel's state after the last physics step, in wheel order.",
        "ScriptWheel.grounded" to "True when the wheel touches the ground.",
        "ScriptWheel.compression" to "Suspension compression from full extension, in metres.",
        "ScriptWheel.steerAngle" to "Steering angle in radians; positive steers right.",
        "ScriptWheel.angularVelocity" to "Spin speed in rad/s, positive when rolling forward.",
        "ScriptWheel.rotationAngle" to "Spin angle in radians, 0 to 2π.",
        "ScriptWheel.load" to "Force pressing the wheel on the ground, in newtons.",
        "ScriptWheel.longitudinalSlip" to "Slip ratio along the wheel: high while spinning up or locked.",
        "ScriptWheel.lateralSlip" to "Slip angle in radians: high while drifting.",
        "ScriptWheel.contactPoint" to "World point where the wheel touches the ground (a copy); null when airborne.",
        "ScriptWheel.contactSurface" to "Surface id under the wheel (asphalt, grass...); null if airborne or unknown.",
        "ScriptEvents.on" to "Subscribes to a custom event; removed when the script is destroyed.",
        "ScriptEvents.emit" to "Raises a custom event with an optional payload.",
        "ScriptTime.deltaTime" to "Seconds since the previous frame; the fixed step in onFixedUpdate.",
        "ScriptTime.fixedDeltaTime" to "Seconds per physics step: 1 / the project's physics rate.",
        "ScriptTime.elapsed" to "Seconds since the script started.",
        "ScriptRandomStream.nextInt" to "Random integer in [0, until), or in [from, until) with two arguments.",
        "ScriptRandomStream.nextFloat" to "Random float in [0, 1).",
        "ScriptRandomStream.range" to "Random float in [min, max).",
        "ScriptRandomStream.chance" to "True with probability p (0 never, 1 always).",
        "ScriptRandom.nextInt" to "Random integer in [0, until), or in [from, until) with two arguments.",
        "ScriptRandom.nextFloat" to "Random float in [0, 1).",
        "ScriptRandom.range" to "Random float in [min, max).",
        "ScriptRandom.chance" to "True with probability p (0 never, 1 always).",
        "ScriptContext.random" to "Seeded random numbers: this script's own stream; same seed, same values every Play.",
        "ScriptRandom.seed" to "The game's random seed (project setting unless overridden).",
        "ScriptRandom.stream" to "The named stream shared by every script using that name.",
        "ScriptRandom.reseed" to "Switches the game to a new seed and rewinds every stream.",
        "ScriptContext.saves" to
            "Save slots of the running game: save, load, exists, slots, delete; data, the values kept in a save.",
        "ScriptSaves.save" to "Saves the running scene in the slot (letters, digits, '-', '_'); false on failure.",
        "ScriptSaves.load" to "Loads the slot into the running scene; false when empty, from another engine version, or unreadable.",
        "ScriptSaves.exists" to "True when the slot holds a save.",
        "ScriptSaves.slots" to "Names of the slots that hold a save, sorted.",
        "ScriptSaves.delete" to "Deletes the slot; false when it held nothing.",
        "ScriptSaves.data" to
            "The game's own values (numbers, text, booleans, Vector3f, lists, maps), kept in every save and put " +
            "back by load; event saves.loaded follows a load. Shared by all scripts, emptied when Play starts.",
        "ScriptContext.game" to
            "The game's saved player settings, pause and quitting: masterVolume, musicVolume, " +
            "effectsVolume, uiVolume, frameRate, fullscreen, language, paused, quit.",
        "ScriptGame.masterVolume" to
            "Volume of everything the game plays, 0 to 1 (the pause menu's slider); clamped, NaN ignored, saved.",
        "ScriptGame.musicVolume" to
            "The player's volume of the Music bus, 0 to 1 on top of the project's mix; clamped, NaN ignored, saved.",
        "ScriptGame.effectsVolume" to
            "As musicVolume, for the Sound Effects bus: its sources and the engine's own sounds (steps, landings).",
        "ScriptGame.uiVolume" to "As musicVolume, for the UI bus.",
        "ScriptGame.frameRate" to
            "The player's frame rate limit, one of frameRates (the pause menu's row); applied now and saved.",
        "ScriptGame.frameRates" to "The values frameRate takes: project, 30, 60, 120, 144, uncapped.",
        "ScriptGame.fullscreen" to
            "Fullscreen (true) or window (false), saved; an exported game switches now, editor Play only keeps it.",
        "ScriptGame.language" to "Language of the game's UI text, e.g. en or fr.",
        "ScriptGame.setLanguage" to
            "Switches the UI text to a language (en, fr, pt-BR) now and for the next runs; false for a bad code.",
        "ScriptGame.quit" to
            "Quits after this frame like the pause menu's Quit (game closes, Play stops); false when unavailable.",
        "ScriptGame.paused" to
            "Freezes (true) or resumes (false) the game; scripts then get events, not onUpdate. Never freezes online.",
        "ScriptContext.achievements" to
            "The game's achievements: report, unlock, progress, goal, isUnlocked, onUnlocked.",
        "ScriptAchievements.report" to
            "Adds an amount (default 1) to an achievement's progress; reaching its goal unlocks it. " +
            "Unknown ids are logged once.",
        "ScriptAchievements.unlock" to "Unlocks the achievement at once; unlocking twice does nothing.",
        "ScriptAchievements.progress" to "The achievement's progress, from 0 to its goal.",
        "ScriptAchievements.goal" to "The progress that unlocks the achievement; 0 for an unknown one.",
        "ScriptAchievements.isUnlocked" to "True once the achievement is unlocked.",
        "ScriptAchievements.onUnlocked" to
            "Calls the handler with the id of each achievement unlocked, before a script update; " +
            "removed with the script.",
        "ScriptContext.quests" to
            "The game's quests: start, report, complete, fail, state, progress, rewards, onCompleted.",
        "ScriptQuests.start" to "Starts the quest when it is available.",
        "ScriptQuests.report" to
            "Adds to the progress of an objective of the quest; reaching its goal completes the objective.",
        "ScriptQuests.complete" to "Completes an objective of the quest at once.",
        "ScriptQuests.fail" to "Fails the quest.",
        "ScriptQuests.state" to "The state of the quest: locked, available, active, completed or failed.",
        "ScriptQuests.progress" to "The progress of an objective of the quest, from 0 to its goal.",
        "ScriptQuests.rewards" to
            "The rewards declared for the quest, whatever its state; empty for an unknown one. " +
            "The engine pays xp and skillPoints; a script pays the other kinds.",
        "ScriptQuestReward.kind" to "What the reward is: xp, skillPoints, or a kind of the game.",
        "ScriptQuestReward.id" to "Which one it is, such as a currency or an item; may be blank.",
        "ScriptQuestReward.amount" to "How much of it the quest gives.",
        "ScriptQuests.onCompleted" to
            "Calls the handler with the id of each quest completed, before a script update; removed with the script.",
        "ScriptContext.currency" to "The player's wallet: balance, add, spend, canAfford, onChanged.",
        "ScriptCurrency.balance" to "The balance of a currency; 0 for an unknown one.",
        "ScriptCurrency.add" to "Adds to a currency, limited by its maximum; returns the amount added.",
        "ScriptCurrency.spend" to "Takes an amount of a currency; false, with no change, when the balance is short.",
        "ScriptCurrency.canAfford" to "Whether the wallet holds every amount of the cost (currency id to amount).",
        "ScriptCurrency.onChanged" to
            "Calls the handler with the currency, its old and new balance, before a script update; " +
            "removed with the script.",
        "ScriptContext.shop" to
            "The game's shops, trading with this entity's inventory: buy, sell, stock, onPurchased.",
        "ScriptShop.buy" to
            "Buys items from a shop into this entity's inventory; false, with no change, when it cannot.",
        "ScriptShop.sell" to "Sells items from this entity's inventory back to a shop.",
        "ScriptShop.stock" to "What is left of an item in a shop: -1 when unlimited.",
        "ScriptShop.onPurchased" to
            "Calls the handler with the shop, item and quantity of each purchase, before a script update; " +
            "removed with the script.",
        "ScriptContext.skills" to
            "The skills of this entity: level, points, rank, unlock, refund, activate, addXp, onUnlocked, onActivated.",
        "ScriptSkills.level" to "The character's level, from 1.",
        "ScriptSkills.xp" to "XP gained since the current level was reached.",
        "ScriptSkills.xpToNext" to "XP still missing to the next level; 0 at the last one.",
        "ScriptSkills.points" to "Points left to spend.",
        "ScriptSkills.rank" to "The rank of a skill; 0 while it is locked.",
        "ScriptSkills.canUnlock" to
            "Empty when the next rank can be bought, else why not: no_skills, unknown, max_rank, excluded, " +
            "locked_by_skill, level, quest or points.",
        "ScriptSkills.unlock" to "Buys the next rank of a skill; false, with no change, when it is refused.",
        "ScriptSkills.refund" to
            "Takes back the last bought rank for its points; false when it cannot be, or another skill needs it.",
        "ScriptSkills.respec" to
            "Takes back every bought rank of a tree, or of every tree when empty; false when nothing changed.",
        "ScriptSkills.grant" to "Gives one rank for free, whatever the skill requires; a refund never takes it back.",
        "ScriptSkills.addXp" to "Gives XP; it can pass several levels at once.",
        "ScriptSkills.addPoints" to "Gives points to spend.",
        "ScriptSkills.activate" to
            "Uses an active skill: its cost, cooldown and timed bonuses; false, with no change, when it is refused.",
        "ScriptSkills.canActivate" to
            "Empty when the skill can be used now, else why not: no_skills, unknown, passive, locked, " +
            "cooldown or cost.",
        "ScriptSkills.cooldown" to "Seconds until a skill can be used again.",
        "ScriptSkills.setSlot" to
            "Puts a skill on an input action (skill.slot1); an empty skill gives the slot back to the component's.",
        "ScriptSkills.of" to "The skills of another entity.",
        "ScriptSkills.onUnlocked" to
            "Calls the handler with each skill that gains a rank and its new rank, before a script update; " +
            "removed with the script.",
        "ScriptSkills.onLevelUp" to
            "Calls the handler with each level reached and the points it gave, before a script update; " +
            "removed with the script.",
        "ScriptSkills.onActivated" to
            "Calls the handler with each skill this entity uses and its rank, before a script update; " +
            "removed with the script.",
        "ScriptContext.stats" to
            "The attributes of this entity: get, base, setBase, addModifier, removeBySource, onChanged.",
        "ScriptStats.get" to "The final value of a stat: base, modifiers and limits applied; 0 for an unknown stat.",
        "ScriptStats.base" to "The base value of a stat, before modifiers.",
        "ScriptStats.setBase" to "Sets the base value of a declared stat.",
        "ScriptStats.addModifier" to
            "Applies a modifier (op: add, percentAdd or multiply) to a stat; a duration above 0 expires it. " +
            "The source names who applied it. Pass a ScriptStatModifier (a table or object with its fields in " +
            "Lua and TypeScript) for a buff that stacks.",
        "ScriptStatModifier.stat" to "The stat the modifier applies to.",
        "ScriptStatModifier.op" to "The operation: add, percentAdd or multiply.",
        "ScriptStatModifier.amount" to "The amount added, added as a fraction, or multiplied by.",
        "ScriptStatModifier.duration" to "Seconds until it expires; 0 or less lasts until removed.",
        "ScriptStatModifier.stackKey" to
            "Applications sharing this key stack (and are removed by it); empty: no stacking.",
        "ScriptStatModifier.maxStacks" to "How many applications of the stackKey stack; more refresh the duration.",
        "ScriptStats.removeBySource" to "Removes every modifier applied with the source; returns how many.",
        "ScriptStats.of" to "The stats of another entity.",
        "ScriptStats.onChanged" to
            "Calls the handler with the stat and its old and new values whenever one changes, before a script " +
            "update; removed with the script.",
        "ScriptContext.controls" to
            "The actions and their bindings, for players to rebind: actions, listen, conflicts, rebind, add, " +
            "remove, reset.",
        "ScriptControls.actions" to "Every action, the engine's and the project's, with its current bindings.",
        "ScriptControls.action" to "The action with that id; null when there is none.",
        "ScriptControls.listening" to "True while a script waits for a press.",
        "ScriptControls.listen" to
            "Gives the next press on the device (any, keyboard or gamepad) to onDone; it triggers nothing else. " +
            "Escape, gamepad Start, cancel and the timeout (seconds, 0: none) give null.",
        "ScriptControls.cancel" to "Stops waiting for a press.",
        "ScriptControls.conflicts" to "The other actions of the same context that use the binding.",
        "ScriptControls.rebind" to
            "Binds the action to a binding code, in place of its binding on the same device or of the " +
            "slot (0-based). onConflict: reject, swap, unbind or share. Kept for the next run; false when refused. " +
            "An input the action has in another slot is refused, except with swap: the two slots trade.",
        "ScriptControls.add" to
            "Gives the action one more binding, kept for the next run. scale -1 is the opposite direction. False " +
            "when refused, as an input the action already has always is.",
        "ScriptControls.remove" to
            "Takes the binding of the slot (0-based) from the action, kept for the next run; false when there is none.",
        "ScriptControls.reset" to "Gives the action the project's bindings back; false for an unknown action.",
        "ScriptControls.resetAll" to "Gives every action the project's bindings back.",
        "ScriptControl.id" to "The action id.",
        "ScriptControl.name" to "The action's name for the player, in the current language when it is translated.",
        "ScriptControl.context" to "The input context the action belongs to.",
        "ScriptControl.category" to "The action's group, for a menu.",
        "ScriptControl.project" to "True for an action of the project, false for one the engine defines.",
        "ScriptControl.changed" to "True when the player changed its bindings.",
        "ScriptControl.bindings" to "Its bindings; the position in the list is rebind's slot.",
        "ScriptBinding.code" to "What rebind takes: key.space, mouse.left, pad.a, axis.rt, axis.left_y.neg.",
        "ScriptBinding.device" to "keyboard (the mouse too) or gamepad.",
        "ScriptBinding.name" to "Its name for the player, in the current language.",
        "ScriptBinding.scale" to "What it gives the action: 1, or -1 for the opposite direction.",
        "ScriptContext.replay" to
            "The scene's replay: isAvailable, canExport, seconds, open its screen, export a clip to a video, cancel.",
        "ScriptReplay.isAvailable" to "True when the scene records a replay and has played a moment.",
        "ScriptReplay.canExport" to "True when this platform makes videos; false in headless runs.",
        "ScriptReplay.seconds" to "Seconds recorded, up to what the Replay component keeps.",
        "ScriptReplay.isOpen" to "True while the Replay screen is open.",
        "ScriptReplay.isExporting" to "True while an export started by a script runs.",
        "ScriptReplay.presets" to "The export presets: share (1080p, 30 fps), smooth (1080p, 60 fps), small (720p).",
        "ScriptReplay.open" to
            "Opens the Replay screen after this frame; false when there is nothing to replay or a video is exported.",
        "ScriptReplay.export" to
            "Exports from start to end seconds of the recording to a video, the game standing still meanwhile. " +
            "onProgress gets 0 to 1 and the stage (preparing, sound, picture, saving), onDone the result, once. In " +
            "Lua and TypeScript: export({preset, start, end, hud, onProgress}, onDone).",
        "ScriptReplay.cancel" to
            "Cancels the export: onDone gets the code cancelled and no file is left; false when none runs.",
        "ScriptReplayVideo.ok" to "True when the video is saved.",
        "ScriptReplayVideo.code" to
            "saved, no_replay, unsupported, busy, invalid_preset, invalid_clip, not_enough_space, disk_full, " +
            "cancelled or failed.",
        "ScriptReplayVideo.name" to "The file's name, to show the player.",
        "ScriptReplayVideo.uri" to "Where the video is.",
        "ScriptReplayVideo.neededMegabytes" to "Space the video needs, for not_enough_space.",
        "ScriptReplayVideo.freeMegabytes" to "Space left, for not_enough_space.",
        "ScriptContext.weapons" to
            "The weapons this entity carries: give, fire, reload, detonate, switchTo, ammo, onFired, onHit.",
        "ScriptWeapons.active" to "The id of the weapon in hand; empty when none.",
        "ScriptWeapons.owned" to "The ids of the carried weapons, in slot order.",
        "ScriptWeapons.has" to "Whether the weapon is carried.",
        "ScriptWeapons.give" to
            "Adds a weapon and rounds of its ammo item to the inventory; false when nothing was given.",
        "ScriptWeapons.fire" to
            "Shoots on the next update as a trigger press; hold keeps it held for an automatic weapon.",
        "ScriptWeapons.releaseFire" to "Lets go of the trigger held by fire(hold).",
        "ScriptWeapons.reload" to "Reloads the weapon in hand on the next update.",
        "ScriptWeapons.detonate" to
            "Sets off, on the next update, every remote charge (C4) this entity has out, whatever weapon is in hand.",
        "ScriptWeapons.switchTo" to "Takes a weapon in hand; false, with no change, when it is not carried.",
        "ScriptWeapons.ammo" to "The ammo of a weapon, or of the one in hand when empty.",
        "ScriptWeapons.onFired" to
            "Calls the handler with the weapon id of each shot this entity fires, before a script update; " +
            "removed with the script.",
        "ScriptWeapons.onHit" to
            "Calls the handler with the weapon, target and damage of each hit this entity lands, before a script " +
            "update; removed with the script.",
        "ScriptWeaponAmmo.magazine" to "The rounds loaded in the weapon.",
        "ScriptWeaponAmmo.reserve" to "The ammo item's count in the inventory; -1 for a weapon with no ammo item.",
        "ScriptContext.leaderboards" to
            "Online leaderboards (local board when offline): submit, top, aroundMe, setName; isOnline, name.",
        "ScriptLeaderboards.isOnline" to
            "False while the service is unreachable or not configured; the local board answers.",
        "ScriptLeaderboards.name" to "The player's display name on the boards.",
        "ScriptLeaderboards.setName" to
            "Changes the player's display name; the callback gets false when it is refused.",
        "ScriptLeaderboards.submit" to
            "Submits a score (and up to 8 details) on a declared board; the callback gets ok, online, rank, improved.",
        "ScriptLeaderboards.top" to "The best entries of a board (count 1 to 100, default 10), to the callback.",
        "ScriptLeaderboards.aroundMe" to
            "The player's entry with up to range entries above and below (0 to 25, default 4), to the callback.",
        "ScriptLeaderboardResult.online" to "False when the local board answered: label the list \"Local\".",
        "ScriptLeaderboardResult.entries" to "The rows, best first.",
        "ScriptLeaderboardEntry.rank" to "Rank on the board, 1 for the best.",
        "ScriptLeaderboardEntry.name" to "The player's display name.",
        "ScriptLeaderboardEntry.score" to "The score, in the board's unit (points, milliseconds).",
        "ScriptLeaderboardEntry.isMe" to "True for this player's own entry.",
        "ScriptLeaderboardEntry.details" to "The values submitted with the score (splits, laps).",
        "ScriptLeaderboardSubmit.ok" to "False when the score was refused (undeclared board, out of bounds).",
        "ScriptLeaderboardSubmit.online" to
            "False when the score was kept locally, to be sent when the service answers.",
        "ScriptLeaderboardSubmit.rank" to "The player's rank on the board (the local board when offline).",
        "ScriptLeaderboardSubmit.improved" to "True when the score beat the player's previous best.",
        "ScriptContext.net" to
            "The online session: host, join, players, shared state, messages, per-player input, spawning; " +
            "offline one local host.",
        "ScriptNet.status" to "offline, hosting, joining, connected or failed.",
        "ScriptNet.failure" to "Why the last join failed or the game ended; null after a clean leave.",
        "ScriptNet.failureCause" to
            "The failure as a stable code to compare (hostUnreachable, codeNotFound, serverFull, hostLeft...), " +
            "the cause of net.failed and net.disconnected; null when failure is.",
        "ScriptNet.isOnline" to "True while hosting or connected; false offline and while joining.",
        "ScriptNet.isHost" to "True on the host, and offline (the local game is its own host).",
        "ScriptNet.code" to "The hosted game's join code, null when there is none.",
        "ScriptNet.time" to "Match clock in seconds: the host's tick; clients use their estimate of it.",
        "ScriptNet.addresses" to "Host: the local and public addresses players can join by.",
        "ScriptNet.acceptingPlayers" to "Host: false refuses new players.",
        "ScriptNet.host" to
            "Starts hosting; options maxPlayers, visibility (public, friends, code), name, tags. " +
            "Then net.hosted or net.failed.",
        "ScriptNet.join" to
            "Joins by join code (Steam or the online service); option name, the player's name. " +
            "Then net.connected or net.failed.",
        "ScriptNet.joinAddress" to
            "Joins a host by address: 203.0.113.5 (the project's port) or 203.0.113.5:27016; option name, as join.",
        "ScriptNet.findGames" to
            "Lists public Steam games whose tags include the given ones, to the callback; empty without Steam.",
        "ScriptNet.joinGame" to "Joins a game from findGames; option name, as join.",
        "ScriptNet.joinLobby" to
            "Joins a Steam lobby by id, the id of net.inviteAccepted (leave a game first); option name, as join.",
        "ScriptNet.invite" to
            "Opens Steam's invite-friends dialog for the game in progress; false offline or without Steam.",
        "ScriptNet.leave" to "Ends the session (the host's leaving ends it for everyone) and goes back offline.",
        "ScriptNet.loadScene" to
            "Host: every player loads the scene; net.sceneReady once all did. Offline: a plain load.",
        "ScriptNet.players" to "The players in join order, the host first; offline only the local player.",
        "ScriptNet.localPlayer" to "This game's player.",
        "ScriptNet.player" to "The player with this id, or null.",
        "ScriptNet.setReady" to "Sets the local player's ready flag, seen by everyone.",
        "ScriptNet.setPlayerData" to
            "Sets a key of the local player's data (team, cosmetics), seen by everyone; null removes it.",
        "ScriptNet.shared" to
            "Match state the host writes and everyone reads; net.shared {key} on change. " +
            "Assign new lists or maps to change them.",
        "ScriptNet.send" to
            "Sends a reliable message: a client to the host; the host to one player id, or everyone for null.",
        "ScriptNet.on" to "Handles a message by name: the handler gets the sender's player id and the payload.",
        "ScriptNet.input" to
            "A player's actions on the host (any player); elsewhere only the local player's. Null otherwise.",
        "ScriptNet.spawn" to
            "Host: spawns a prefab for everyone, owned by a player (0 the host), at a position and rotation.",
        "ScriptNet.despawn" to "Host or offline: removes the entity for everyone.",
        "ScriptNet.owner" to "The id of the player who owns the entity; null when it is not replicated.",
        "ScriptNet.isMine" to "True when the local player owns the entity; offline always true.",
        "ScriptNet.setOwner" to "Host: gives the entity to another player (a steal).",
        "ScriptNetPlayer.id" to "The player's id: 0 for the host.",
        "ScriptNetPlayer.name" to "The player's name (Steam persona or the name option).",
        "ScriptNetPlayer.isLocal" to "True for this game's player.",
        "ScriptNetPlayer.isHost" to "True for the host.",
        "ScriptNetPlayer.pingMs" to "Round trip to the host in milliseconds.",
        "ScriptNetPlayer.ready" to "The player's ready flag.",
        "ScriptNetPlayer.data" to "What the player set with setPlayerData.",
        "ScriptNetGame.id" to "The Steam lobby id, as text.",
        "ScriptNetGame.hostName" to "The host's name.",
        "ScriptNetGame.players" to "Players in the game.",
        "ScriptNetGame.maxPlayers" to "Most players the game takes.",
        "ScriptNetGame.tags" to "The host's tags (mode, map).",
        "ScriptContext.navigation" to "Paths over the scene's baked navigation: findPath, nearestWalkable, isWalkable.",
        "ScriptEvents.publishNoise" to "Makes a noise at a position that AIs hear within loudness (m) times their hearing range.",
        "ScriptNavigation.findPath" to "Path from one point to another over the baked floor (searched now); no points when off the floor.",
        "ScriptNavigation.nearestWalkable" to "Walkable point nearest a position within maxDistance (default 2 m), or null.",
        "ScriptNavigation.isWalkable" to "True when the position stands on walkable floor.",
        "ScriptNavPath.points" to "Corner points of the path, start first.",
        "ScriptNavPath.status" to "COMPLETE, PARTIAL (ends at the reachable point nearest the goal) or FAILED (no points).",
        "ScriptNavPath.complete" to "True when the path reaches its goal.",
        "ScriptNavPath.length" to "Walking length along the points (m).",
        "ScriptNavAgent.destination" to "Where the agent walks to, or null; setting it stops following a target, null stops it.",
        "ScriptNavAgent.target" to "Entity the agent follows, or null; setting it replaces the destination.",
        "ScriptNavAgent.run" to "Runs instead of walking (character agents).",
        "ScriptNavAgent.speed" to "Speed of a kinematic agent (m/s).",
        "ScriptNavAgent.remainingDistance" to "Walking distance left along the path (m).",
        "ScriptNavAgent.status" to "IDLE, PLANNING, MOVING, ARRIVED, UNREACHABLE or NO_NAVIGATION.",
        "ScriptNavAgent.arrived" to "True once the agent stands at its destination.",
        "ScriptNavAgent.setDestination" to "Sends the agent to a position (running when run is true); false for NaN or infinite input.",
        "ScriptNavAgent.stop" to "Stops the agent and forgets its destination and target.",
        "ScriptAi.state" to "IDLE, PATROL, ALERT, INVESTIGATE, CHASE, ATTACK, FLEE or DEAD.",
        "ScriptAi.stateTime" to "Seconds in the current state.",
        "ScriptAi.target" to "Entity the AI is after, or null.",
        "ScriptAi.seesTarget" to "True while the AI sees its target.",
        "ScriptAi.lastKnownPosition" to "Where the AI last knew its target to be.",
        "ScriptAi.faction" to "The AI's side; it fights other factions (the player's is \"player\").",
        "ScriptAi.alert" to "Makes the entity the AI's target on its next update.",
        "ScriptAi.forceState" to "Enters a state by name on the next update; false for an unknown name or DEAD.",
        "ScriptAiStateChange.entity" to "The AI that changed state (event ai.state_changed).",
        "ScriptAiStateChange.from" to "The state it left.",
        "ScriptAiStateChange.to" to "The state it entered.",
        "ScriptAiTargetSpotted.entity" to "The AI that noticed a target (event ai.target_spotted).",
        "ScriptAiTargetSpotted.target" to "The entity it noticed.",
        "ScriptAnimator.hasController" to "True once the Animator runs an animation controller, so parameters have an effect.",
        "ScriptAnimator.state" to "Controller state playing on the base layer (the one being left during a crossfade); empty without a controller.",
        "ScriptAnimator.setFloat" to "Sets a float parameter of the controller; false without a controller or for NaN or infinite values.",
        "ScriptAnimator.getFloat" to "Value of a float parameter; 0 when unset or without a controller.",
        "ScriptAnimator.setBool" to "Sets a bool parameter of the controller; false without a controller.",
        "ScriptAnimator.getBool" to "Value of a bool parameter; false when unset or without a controller.",
        "ScriptAnimator.setTrigger" to "Sets a trigger, kept until a transition that uses it fires; false without a controller.",
        "ScriptAnimator.bonePosition" to
            "Where a bone is in the world, in the pose of the last frame (a copy): its name in the model, or a " +
            "humanoid name such as HEAD or LEFT_HAND; null when the model has no such bone or no skeleton yet.",
        "ScriptAnimator.boneOrientation" to "The rotation of a bone in the world as a quaternion, like bonePosition.",
        "ScriptAnimator.play" to "Asks the controller for a state (sets its bool parameter); without one, plays the clip whose name contains it.",
        "ScriptAnimationEvent.entity" to "The animated entity (event animation.event).",
        "ScriptAnimationEvent.name" to "Name of the event marker crossed (e.g. footstep).",
        "ScriptAnimationEvent.state" to "Controller state whose clip holds the marker.",
        "ScriptUiClick.entity" to "The clicked button's entity (event ui.clicked).",
        "ScriptUiFocusChange.from" to "Widget the focus or the pointer left, or null.",
        "ScriptUiFocusChange.to" to "Widget that has the focus or the pointer now, or null.",
        "ScriptLog.info" to "Logs an informational message.",
        "ScriptLog.warn" to "Logs a warning.",
        "ScriptLog.error" to "Logs an error.",
        "Vector3f.x" to "X component.",
        "Vector3f.y" to "Y component.",
        "Vector3f.z" to "Z component.",
        "Vector3f.length" to "Euclidean length.",
        "Vector3f.normalize" to "Scales to unit length (in place).",
        "Vector3f.add" to "Adds a vector (in place).",
        "Vector3f.sub" to "Subtracts a vector (in place).",
        "Vector3f.mul" to "Multiplies by a scalar (in place).",
        "Vector3f.dot" to "Dot product.",
        "Map.get" to "Value for the key, or null.",
        "Map.containsKey" to "True when the key exists.",
        "Map.put" to "Stores a value under the key.",
    ) + GAMEPLAY_FACADE_DOCS

    fun of(type: String, member: String): String? = docs["$type.$member"]
}
