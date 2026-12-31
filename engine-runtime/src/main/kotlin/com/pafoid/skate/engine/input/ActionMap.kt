package com.pafoid.skate.engine.input

import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.assets.serialization.float
import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.assets.serialization.string
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.sign

/**
 * Group of actions that are active together; only contexts on the reader's [InputContextStack] are read.
 * Open set: the engine ships [GAMEPLAY], [UI] and [EDITOR]; games declare their own (`InputContext("vehicle")`).
 */
@Serializable
@JvmInline
value class InputContext(val id: String) {
    val displayOrder: Int get() = BUILT_IN.indexOf(this).let { if (it < 0) BUILT_IN.size else it }

    override fun toString(): String = id

    companion object {
        val GAMEPLAY = InputContext("gameplay")
        val UI = InputContext("ui")
        val EDITOR = InputContext("editor")
        private val BUILT_IN = listOf(GAMEPLAY, UI, EDITOR)
    }
}

enum class ActionOrigin { CODE, PROJECT }

/** UI metadata only: an axis shows "+" and "-" slots. Both kinds are read the same way, as a scaled float. */
@Serializable
enum class ActionKind {
    @SerialName("button") BUTTON,
    @SerialName("axis") AXIS,
}

@Serializable(with = ActionBindingSerializer::class)
sealed class ActionBinding {
    /** Multiplier applied to the source value; negative scales build the "negative" half of an analog action. */
    abstract val scale: Float

    data class Key(val key: Int, override val scale: Float = 1f) : ActionBinding()

    data class MouseButton(val button: Int, override val scale: Float = 1f) : ActionBinding()

    data class GamepadButton(val button: Int, override val scale: Float = 1f) : ActionBinding()

    data class GamepadAxis(val axis: Int, override val scale: Float = 1f) : ActionBinding()

    /** Physical source identity used for conflict detection (ignores magnitude, keeps axis direction). */
    fun sourceId(): String = when (this) {
        is Key -> "key:$key"
        is MouseButton -> "mouse:$button"
        is GamepadButton -> "pad:$button"
        is GamepadAxis -> "axis:$axis:${if (sign(scale) < 0f) "-" else "+"}"
    }

    /**
     * Physical source without axis direction: what a higher [ContextBlocking.CONSUME_BOUND] context takes away from
     * lower ones (an analog binding reads both directions of its axis).
     */
    fun physicalSourceId(): String = if (this is GamepadAxis) "axis:$axis" else sourceId()

    fun withScale(newScale: Float): ActionBinding = when (this) {
        is Key -> copy(scale = newScale)
        is MouseButton -> copy(scale = newScale)
        is GamepadButton -> copy(scale = newScale)
        is GamepadAxis -> copy(scale = newScale)
    }

    /**
     * This source (the scale only tells the direction an axis was pushed) with the scale that gives an action the same
     * value as [replaced] did. On an [analog] action a whole stick axis replaces a whole stick axis, whichever way it
     * was pushed to choose it.
     */
    fun inPlaceOf(replaced: ActionBinding, analog: Boolean): ActionBinding {
        val wasAxis = replaced is GamepadAxis
        val isAxis = this is GamepadAxis
        return when {
            isAxis && wasAxis && analog -> withScale(replaced.scale)
            isAxis && wasAxis -> withScale(abs(replaced.scale) * sign(scale))
            isAxis -> withScale(replaced.scale * sign(scale))
            wasAxis && !analog -> withScale(abs(replaced.scale))
            else -> withScale(replaced.scale)
        }
    }
}

@Serializable
data class ActionDefinition(
    val id: String,
    val context: InputContext,
    val category: String,
    /** Translation key for the action name; falls back to [displayName], then [id], in UIs. */
    val displayKey: String = "action.$id",
    val defaults: List<ActionBinding> = emptyList(),
    /** When true, `InputSystem` publishes an `ActionEvent` on each press and release of this action. */
    val publishEvents: Boolean = false,
    /** Runtime only: who defined the action. Project actions are edited in their asset, not as overrides. */
    @Transient val origin: ActionOrigin = ActionOrigin.CODE,
    @Transient val kind: ActionKind = ActionKind.BUTTON,
    /** Runtime only: plain name of a project action (no translation key). */
    @Transient val displayName: String? = null,
    /**
     * Runtime only: translation key naming the gamepad move that does this action when no gamepad input is bound to
     * it, such as a flick of a stick read by game code. Shown in `{action:<id>}` texts.
     */
    @Transient val gestureKey: String? = null,
    /**
     * Runtime only: the one device that plays this action, whichever was used last; bindings of the other one count for
     * nothing and cannot be added. Null: the device in use.
     */
    @Transient val device: InputScheme? = null,
)

/**
 * Compact binding JSON: `{"type":"key","key":70}`, with `scale` only when it is not 1. Still reads the class
 * names that older profiles were written with (`com.pafoid.skate.engine.input.ActionBinding.Key`, ...).
 */
object ActionBindingSerializer : KSerializer<ActionBinding> {
    private val LEGACY_PREFIX = ActionBinding::class.qualifiedName + "."

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("ActionBinding")

    override fun serialize(encoder: Encoder, value: ActionBinding) {
        val json = encoder as? JsonEncoder ?: throw SerializationException("ActionBinding is only serializable to JSON")
        val (type, field, number) = when (value) {
            is ActionBinding.Key -> Triple("key", "key", value.key)
            is ActionBinding.MouseButton -> Triple("mouse", "button", value.button)
            is ActionBinding.GamepadButton -> Triple("pad", "button", value.button)
            is ActionBinding.GamepadAxis -> Triple("axis", "axis", value.axis)
        }
        val fields = linkedMapOf("type" to JsonPrimitive(type), field to JsonPrimitive(number))
        if (value.scale != 1f) fields["scale"] = JsonPrimitive(value.scale)
        json.encodeJsonElement(JsonObject(fields))
    }

    override fun deserialize(decoder: Decoder): ActionBinding {
        val json = decoder as? JsonDecoder ?: throw SerializationException("ActionBinding is only deserializable from JSON")
        val obj = json.decodeJsonElement() as? JsonObject ?: throw SerializationException("Binding must be an object")
        fun required(name: String) = obj.int(name) ?: throw SerializationException("Binding is missing '$name'")
        val scale = if ("scale" !in obj) 1f else obj.float("scale") ?: throw SerializationException("Bad 'scale'")
        return when (val type = obj.string("type")?.removePrefix(LEGACY_PREFIX)) {
            "key", "Key" -> ActionBinding.Key(required("key"), scale)
            "mouse", "MouseButton" -> ActionBinding.MouseButton(required("button"), scale)
            "pad", "GamepadButton" -> ActionBinding.GamepadButton(required("button"), scale)
            "axis", "GamepadAxis" -> ActionBinding.GamepadAxis(required("axis"), scale)
            else -> throw SerializationException("Unknown binding type '$type'")
        }
    }
}

/** User customizations of an [ActionMap]; only actions that differ from the defaults are stored. */
@Serializable
data class BindingProfile(
    val name: String = "Default",
    val version: Int = CURRENT_VERSION,
    val overrides: Map<String, List<ActionBinding>> = emptyMap()
) {
    fun toJson(json: Json = engineJson): String = json.encodeToString(this)

    companion object {
        const val CURRENT_VERSION = 1
        fun fromJson(text: String, json: Json = engineJson): BindingProfile = json.decodeFromString(text)
    }
}

data class ActionConflict(val actionId: String, val binding: ActionBinding)

enum class ConflictResolution {
    REJECT,
    UNBIND_OTHERS,

    /**
     * Give the other action(s) the binding that is being replaced, in the slot of the one they lose (or nothing when
     * adding a new slot). When the action itself has the input in another slot, the two slots trade their inputs.
     */
    SWAP,

    /** Leave the other action(s) as they are: one input then drives several actions. */
    SHARE,
}

/** Whose change a rebind is; a layer hides the one before it, action by action. */
enum class BindingLayer {
    /** The project's bindings, saved with the project. */
    PROJECT,

    /** The bindings the player of the running game chose; see [PlayerBindings]. */
    PLAYER,
}

sealed class RebindResult {
    data object Success : RebindResult()

    /** Refused: other actions use the input, or the action itself does in another slot. */
    data class Conflict(val conflicts: List<ActionConflict>) : RebindResult()
    data class Invalid(val reason: String) : RebindResult()
}

/**
 * Action definitions plus the user's bindings. Conflicts are only detected between actions of the same context.
 * Not thread safe; mutate from the main thread.
 */
class ActionMap {
    private val definitions = LinkedHashMap<String, ActionDefinition>()
    private val overrides = HashMap<String, List<ActionBinding>>()

    private val playerOverrides = HashMap<String, List<ActionBinding>>()

    /** Profile overrides of actions not defined yet (e.g. game actions registered after the project loaded). */
    private val pending = HashMap<String, List<ActionBinding>>()

    /** Incremented on every change so UIs and caches can detect it. */
    var revision: Int = 0
        private set

    fun define(definition: ActionDefinition): ActionMap {
        definitions[definition.id] = definition
        pending.remove(definition.id)?.let { if (it != definition.defaults) overrides[definition.id] = it }
        revision++
        return this
    }

    /**
     * The override of a removed action is kept aside, like a profile override of an unknown action, so it comes back
     * if the action is defined again.
     */
    fun remove(id: String): Boolean {
        if (definitions.remove(id) == null) return false
        overrides.remove(id)?.let { pending[id] = it }
        revision++
        return true
    }

    fun definitions(): List<ActionDefinition> = definitions.values.toList()
    fun definitions(context: InputContext): List<ActionDefinition> = definitions.values.filter { it.context == context }
    fun definition(id: String): ActionDefinition? = definitions[id]
    val names: Set<String> get() = definitions.keys

    /** The bindings in effect: the player's when they changed them, else the project's. */
    fun bindings(id: String): List<ActionBinding> = bindings(id, BindingLayer.PLAYER)

    /** The bindings of [id] up to [layer]: [BindingLayer.PROJECT] leaves the player's changes out. */
    fun bindings(id: String, layer: BindingLayer): List<ActionBinding> {
        val definition = definitions[id] ?: return emptyList()
        val all = playerOverrides[id]?.takeIf { layer == BindingLayer.PLAYER } ?: overrides[id] ?: definition.defaults
        val device = definition.device
        return if (device == null || all.all { it.scheme() == device }) all else all.filter { it.scheme() == device }
    }

    /** True when [id] reads both directions: a stick axis bound to it is then a whole stick, not one direction. */
    fun isAnalog(id: String): Boolean = definitions[id]?.kind == ActionKind.AXIS ||
        bindings(id, BindingLayer.PROJECT).any { it !is ActionBinding.GamepadAxis && it.scale < 0f }

    /** The slot other than [index] where [id] already has the input of [binding], or null. */
    fun duplicateSlot(
        id: String,
        index: Int?,
        binding: ActionBinding,
        layer: BindingLayer = BindingLayer.PROJECT,
    ): Int? {
        val source: (ActionBinding) -> String =
            if (isAnalog(id)) ActionBinding::physicalSourceId else ActionBinding::sourceId
        val bindings = bindings(id, layer)
        return bindings.indices.firstOrNull { it != index && source(bindings[it]) == source(binding) }
    }

    fun isCustomized(id: String): Boolean = id in overrides

    /** The other actions of [id]'s context that use the same input as [binding]. */
    fun findConflicts(
        id: String,
        binding: ActionBinding,
        layer: BindingLayer = BindingLayer.PROJECT,
    ): List<ActionConflict> {
        val context = definitions[id]?.context ?: return emptyList()
        val source = binding.sourceId()
        return definitions.values
            .filter { it.id != id && it.context == context }
            .flatMap { other ->
                bindings(other.id, layer).filter { it.sourceId() == source }.map { ActionConflict(other.id, it) }
            }
    }

    /**
     * Appends when [index] is null; with [ConflictResolution.REJECT] a conflict changes nothing. An input the action
     * already has in another slot is a conflict with itself, which only [ConflictResolution.SWAP] of two slots solves:
     * the slots of the action never move.
     */
    fun rebind(
        id: String,
        index: Int?,
        binding: ActionBinding,
        resolution: ConflictResolution = ConflictResolution.REJECT,
        layer: BindingLayer = BindingLayer.PROJECT,
    ): RebindResult {
        val current = bindings(id, layer)
        val duplicate = duplicateSlot(id, index, binding, layer)
        return when {
            id !in definitions -> RebindResult.Invalid("Unknown action '$id'")
            definitions[id]?.device?.let { it != binding.scheme() } == true ->
                RebindResult.Invalid("Action '$id' is not played with that device")
            index != null && index !in current.indices -> RebindResult.Invalid("No binding slot $index for '$id'")
            duplicate == null -> bind(id, index, binding, resolution, layer)
            index == null || resolution != ConflictResolution.SWAP ->
                RebindResult.Conflict(listOf(ActionConflict(id, current[duplicate])))
            else -> {
                val traded = current[index].inPlaceOf(current[duplicate], isAnalog(id))
                val updated = current.toMutableList().also {
                    it[index] = binding
                    it[duplicate] = traded
                }
                setBindings(id, updated, layer)
                RebindResult.Success
            }
        }
    }

    private fun bind(
        id: String,
        index: Int?,
        binding: ActionBinding,
        resolution: ConflictResolution,
        layer: BindingLayer,
    ): RebindResult {
        val current = bindings(id, layer)
        val conflicts = if (resolution == ConflictResolution.SHARE) emptyList() else findConflicts(id, binding, layer)
        if (conflicts.isNotEmpty() && resolution == ConflictResolution.REJECT) return RebindResult.Conflict(conflicts)
        val given = index?.let { current[it] }?.takeIf { resolution == ConflictResolution.SWAP }
        conflicts.map { it.actionId }.distinct().forEach { takeInput(it, binding, given, layer) }
        val updated = if (index == null) current + binding else current.toMutableList().also { it[index] = binding }
        setBindings(id, updated, layer)
        return RebindResult.Success
    }

    /** [id] loses the input of [taken] and gets [given] in its slot, unless it already has that one. */
    private fun takeInput(id: String, taken: ActionBinding, given: ActionBinding?, layer: BindingLayer) {
        val source = taken.sourceId()
        val current = bindings(id, layer)
        val slot = current.indexOfFirst { it.sourceId() == source }
        val replacement = given?.inPlaceOf(current[slot], isAnalog(id))?.takeIf { new ->
            current.none { it.sourceId() != source && it.sourceId() == new.sourceId() }
        }
        val updated = current.mapIndexedNotNull { i, old ->
            if (old.sourceId() != source) old else replacement.takeIf { i == slot }
        }
        setBindings(id, updated, layer)
    }

    fun addBinding(id: String, binding: ActionBinding, resolution: ConflictResolution = ConflictResolution.REJECT) =
        rebind(id, null, binding, resolution)

    fun removeBinding(id: String, index: Int, layer: BindingLayer = BindingLayer.PROJECT): Boolean {
        val current = bindings(id, layer)
        if (id !in definitions || index !in current.indices) return false
        setBindings(id, current.filterIndexed { i, _ -> i != index }, layer)
        return true
    }

    fun clearBindings(id: String) {
        if (id in definitions) setBindings(id, emptyList())
    }

    fun reset(id: String) {
        if (overrides.remove(id) != null) revision++
    }

    fun resetContext(context: InputContext) = definitions(context).forEach { reset(it.id) }

    fun resetAll() {
        overrides.clear()
        pending.clear()
        revision++
    }

    /** Customizations, including those kept for actions that are not defined (yet). */
    fun toProfile(name: String = "Default"): BindingProfile =
        BindingProfile(name, overrides = LinkedHashMap<String, List<ActionBinding>>(pending).apply { putAll(overrides) })

    /**
     * Replaces all customizations. Overrides of unknown actions are kept aside and applied if the action is defined
     * later, and saved again by [toProfile], so a profile survives actions registered after it was loaded.
     */
    fun loadProfile(profile: BindingProfile) {
        overrides.clear()
        pending.clear()
        for ((id, list) in profile.overrides) {
            val def = definitions[id]
            if (def == null) pending[id] = list
            else if (list != def.defaults) overrides[id] = list
        }
        revision++
    }

    /** The player's changes by action id, including those of actions that are not defined (yet). */
    fun playerBindings(): Map<String, List<ActionBinding>> = playerOverrides.toMap()

    /** Replaces the player's changes; the project's bindings are not touched. */
    fun loadPlayerBindings(bindings: Map<String, List<ActionBinding>>) {
        if (playerOverrides == bindings) return
        playerOverrides.clear()
        playerOverrides.putAll(bindings)
        revision++
    }

    private fun setBindings(
        id: String,
        list: List<ActionBinding>,
        layer: BindingLayer = BindingLayer.PROJECT,
    ) {
        val (target, below) = when (layer) {
            BindingLayer.PROJECT -> overrides to definitions[id]?.defaults
            BindingLayer.PLAYER -> playerOverrides to bindings(id, BindingLayer.PROJECT)
        }
        if (list == below) target.remove(id) else target[id] = list
        revision++
    }
}
