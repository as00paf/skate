package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.PatrolMode
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.type.ImInt
import imgui.type.ImString
import java.lang.reflect.Field

/**
 * The settings of an AI profile (`.aiprofile`, GPL-74 §4.1) as inspector rows (EDT-167): grouped as the design lists
 * them, each with its range (the profile is a plain data class, without the `@Range` the generic rows read). Pure
 * metadata; [AiProfileRows] draws it.
 */
object AiProfileFields {
    enum class Group { SIGHT, HEARING, COMBAT, COURAGE, PATROL }

    enum class Kind { FLOAT, INT, BOOL, LAYERS, OBJECT, ENUM }

    class Spec(val name: String, val group: Group, val kind: Kind, val range: FieldRange = FieldRange.NONE, val unit: String = "") {
        internal val field: Field = AiProfile::class.java.getDeclaredField(name).apply { isAccessible = true }

        fun get(profile: AiProfile): Any? = field.get(profile)

        /** A copy of [profile] with this setting at [value] (clamped to the range). */
        fun with(profile: AiProfile, value: Any?): AiProfile {
            val clamped = when (value) {
                is Float -> range.clamp(value)
                is Int -> if (kind == Kind.INT) range.clamp(value) else value
                else -> value
            }
            return profile.copy().also { field.set(it, clamped) }
        }

        /** String key of its label (`component.AiProfile.<name>`, with a `.tooltip`). */
        val labelKey: String get() = "$PROFILE.$name"
    }

    private fun range(min: Double, max: Double, step: Double) = FieldRange(min, max, step)

    val ALL: List<Spec> = listOf(
        Spec("sightRange", Group.SIGHT, Kind.FLOAT, range(0.0, 200.0, 0.5)),
        Spec("fieldOfView", Group.SIGHT, Kind.FLOAT, range(1.0, 360.0, 1.0)),
        Spec("eyeHeight", Group.SIGHT, Kind.FLOAT, range(0.0, 5.0, 0.05)),
        Spec("sightLayers", Group.SIGHT, Kind.LAYERS),
        Spec("reactionTime", Group.SIGHT, Kind.FLOAT, range(0.0, 5.0, 0.05)),
        Spec("memoryTime", Group.SIGHT, Kind.FLOAT, range(0.0, 60.0, 0.1)),
        Spec("hearing", Group.HEARING, Kind.BOOL),
        Spec("hearingRange", Group.HEARING, Kind.FLOAT, range(0.0, 10.0, 0.05)),
        Spec("preferredRange", Group.COMBAT, Kind.FLOAT, range(0.0, 100.0, 0.25)),
        Spec("aimError", Group.COMBAT, Kind.FLOAT, range(0.0, 45.0, 0.1)),
        Spec("burstShots", Group.COMBAT, Kind.INT, range(1.0, 50.0, 0.2)),
        Spec("burstPause", Group.COMBAT, Kind.FLOAT, range(0.0, 10.0, 0.05)),
        Spec("strafe", Group.COMBAT, Kind.BOOL),
        Spec("fleeHealth", Group.COURAGE, Kind.FLOAT, range(0.0, 1.0, 0.01)),
        Spec("fleeTime", Group.COURAGE, Kind.FLOAT, range(0.0, 60.0, 0.1)),
        Spec("alertAllies", Group.COURAGE, Kind.FLOAT, range(0.0, 100.0, 0.5)),
        Spec("patrolRoute", Group.PATROL, Kind.OBJECT),
        Spec("patrolMode", Group.PATROL, Kind.ENUM),
        Spec("wanderRadius", Group.PATROL, Kind.FLOAT, range(0.0, 100.0, 0.25)),
        Spec("idleTime", Group.PATROL, Kind.FLOAT, range(0.0, 60.0, 0.1)),
    )

    /** Profile fields that are not settings (the file's format version). */
    val NOT_SETTINGS = setOf("version")

    fun spec(name: String): Spec = ALL.first { it.name == name }

    /** String key of [group]'s section title. */
    fun groupKey(group: Group): String = "$PROFILE.group.${group.name.lowercase()}"

    /** The settings whose values differ between [a] and [b]. */
    fun changed(a: AiProfile, b: AiProfile): List<Spec> = ALL.filter { it.get(a) != it.get(b) }

    /** The settings [own] sets apart from the defaults: those that override a profile (`AiTuning.resolve`). */
    fun overrides(own: AiProfile): List<Spec> = changed(own, AiProfile())

    /**
     * [own] after the user changed the shown (resolved) settings from [shown] to [edited]: the changed settings become
     * [own]'s values, so they override the profile.
     */
    fun edit(own: AiProfile, shown: AiProfile, edited: AiProfile): AiProfile =
        changed(shown, edited).fold(own) { acc, spec -> spec.with(acc, spec.get(edited)) }

    private const val PROFILE = "component.AiProfile"
}

/** Draws [AiProfileFields] (EDT-167). */
internal object AiProfileRows {

    /** Called with each row's setting name as it is drawn (tests). */
    internal var probe: ((String) -> Unit)? = null

    /**
     * The rows of [profile], under one section title per group; returns the edited profile, or null when nothing
     * changed this frame. [overridden] marks the settings that override a profile. [objectPicker] draws a scene object
     * picker after the patrol route's text field (the component inspector), or nothing (the profile file).
     */
    fun draw(
        strings: StringManager,
        id: String,
        profile: AiProfile,
        overridden: Set<String> = emptySet(),
        objectPicker: ((String, (String) -> Unit) -> Unit)? = null,
    ): AiProfile? {
        var result: AiProfile? = null
        ImGui.pushID(id)
        AiProfileFields.Group.entries.forEach { group ->
            val key = AiProfileFields.groupKey(group)
            sectionHeader(strings.getString(key))
            Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
            AiProfileFields.ALL.filter { it.group == group }.forEach { spec ->
                probe?.invoke(spec.name)
                val current = result ?: profile
                row(strings, spec, current, spec.name in overridden, objectPicker)?.let { result = spec.with(current, it) }
            }
        }
        ImGui.popID()
        return result
    }

    private fun row(
        strings: StringManager,
        spec: AiProfileFields.Spec,
        profile: AiProfile,
        overridden: Boolean,
        objectPicker: ((String, (String) -> Unit) -> Unit)?,
    ): Any? {
        val label = strings.getString(spec.labelKey).let { if (overridden) "$it $OVERRIDE_MARK" else it }
        val value = spec.get(profile)
        var edited: Any? = null
        when (spec.kind) {
            AiProfileFields.Kind.FLOAT -> {
                val v = floatArrayOf(value as Float)
                MImGui.row(label, spec.name, labelExtra = { tip(strings, spec) }) {
                    if (MImGui.dragFloatRanged("##value", v, 0.1f, spec.range)) edited = spec.range.clamp(v[0])
                }
            }
            AiProfileFields.Kind.INT -> {
                val v = intArrayOf(value as Int)
                MImGui.row(label, spec.name, labelExtra = { tip(strings, spec) }) {
                    if (MImGui.dragIntRanged("##value", v, 0.2f, spec.range)) edited = spec.range.clamp(v[0])
                }
            }
            AiProfileFields.Kind.BOOL -> {
                MImGui.row(label, spec.name, labelExtra = { tip(strings, spec) }) {
                    if (ImGui.checkbox("##value", value as Boolean)) edited = !value
                }
            }
            AiProfileFields.Kind.LAYERS -> {
                val mask = LayerMaskField.draw(strings, label, spec.name, value as Int)
                if (mask != value) edited = mask
            }
            AiProfileFields.Kind.ENUM -> {
                val mode = value as PatrolMode
                val labels = EnumLabels.all(strings, PatrolMode.entries)
                val index = ImInt(mode.ordinal)
                MImGui.row(label, spec.name, labelExtra = { tip(strings, spec) }) {
                    ImGui.setNextItemWidth(-1f)
                    if (ImGui.combo("##value", index, labels, labels.size)) edited = PatrolMode.entries[index.get()]
                }
            }
            AiProfileFields.Kind.OBJECT -> {
                val buffer = ImString(value as String, TEXT_CAPACITY)
                MImGui.row(label, spec.name, labelExtra = { tip(strings, spec) }) {
                    ImGui.setNextItemWidth(-1f)
                    if (ImGui.inputText("##value", buffer)) edited = buffer.get()
                    objectPicker?.invoke(spec.name) { edited = it }
                }
            }
        }
        tip(strings, spec)
        return edited
    }

    private fun tip(strings: StringManager, spec: AiProfileFields.Spec) = Tooltips.showIfPresent(strings, spec.labelKey + Tooltips.SUFFIX)

    /** Marks a setting that overrides the profile. */
    const val OVERRIDE_MARK = "*"

    private const val TEXT_CAPACITY = 256
}
