package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.audio.WeaponSoundKind
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.ReloadMode
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.type.ImString
import kotlinx.serialization.json.Json

class WeaponsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val library: () -> WeaponLibrary,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = WeaponFields(strings)

    override val icon: String = Icons.STAR
    override val relatedWindows: List<String> = listOf("window.currencies", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else content(library().all)
        }
        ImGui.end()
    }

    private fun content(definitions: List<WeaponDefinition>) {
        if (strings.tipped(ImGui.button(strings.label("weapons.add")), "weapons.add")) {
            define(definitions + WeaponDefaults.weapon(definitions))
        }
        if (definitions.isEmpty()) {
            ImGui.textDisabled(strings.getString("weapons.empty"))
            return
        }
        definitions.forEachIndexed { index, definition ->
            if (ImGui.collapsingHeader("${definition.id}###weapon_$index")) {
                ImGui.pushID(index)
                body(definitions, index, definition)
                ImGui.popID()
            }
        }
    }

    private fun body(all: List<WeaponDefinition>, index: Int, w: WeaponDefinition) {
        fun update(change: WeaponDefinition) = define(all.toMutableList().also { it[index] = change })
        fields.text("id", w.id) { update(w.copy(id = it.trim())) }
        fields.text("nameKey", w.nameKey) { update(w.copy(nameKey = it)) }
        fields.choice("kind", w.kind, WeaponKind.entries) { update(w.copy(kind = it)) }
        fields.decimal("damage", w.damage) { update(w.copy(damage = it)) }
        fields.text("damageType", w.damageType) { update(w.copy(damageType = it)) }
        fields.choice("fireMode", w.fireMode, FireMode.entries) { update(w.copy(fireMode = it)) }
        if (w.fireMode == FireMode.BURST) fields.whole("burstCount", w.burstCount) { update(w.copy(burstCount = it)) }
        fields.decimal("roundsPerMinute", w.roundsPerMinute) { update(w.copy(roundsPerMinute = it)) }
        fields.whole("pellets", w.pellets) { update(w.copy(pellets = it)) }
        fields.decimal("spreadDeg", w.spreadDeg) { update(w.copy(spreadDeg = it)) }
        fields.decimal("range", w.range) { update(w.copy(range = it)) }
        fields.decimal("falloffStart", w.falloffStart) { update(w.copy(falloffStart = it)) }
        fields.decimal("falloffEnd", w.falloffEnd) { update(w.copy(falloffEnd = it)) }
        fields.decimal("falloffMinScale", w.falloffMinScale) { update(w.copy(falloffMinScale = it)) }
        fields.whole("magazineSize", w.magazineSize) { update(w.copy(magazineSize = it)) }
        fields.text("ammoType", w.ammoType) { update(w.copy(ammoType = it.trim())) }
        fields.decimal("reloadSeconds", w.reloadSeconds) { update(w.copy(reloadSeconds = it)) }
        fields.choice("reloadMode", w.reloadMode, ReloadMode.entries) { update(w.copy(reloadMode = it)) }
        if (ImGui.checkbox(strings.label("weapons.field.autoReload"), w.autoReload)) {
            update(w.copy(autoReload = !w.autoReload))
        }
        fields.tip("autoReload")
        fields.decimal("drawSeconds", w.drawSeconds) { update(w.copy(drawSeconds = it)) }
        fields.decimal("loudness", w.loudness) { update(w.copy(loudness = it)) }
        fields.decimal("recoil", w.recoil) { update(w.copy(recoil = it)) }
        fields.decimal("muzzleOffset", w.muzzleOffset) { update(w.copy(muzzleOffset = it)) }
        fields.text("dropPrefab", w.dropPrefab) { update(w.copy(dropPrefab = it.trim())) }
        if (w.kind == WeaponKind.PROJECTILE) projectile(w) { update(w.copy(projectile = it)) }
        sounds(w) { update(w.copy(sounds = it)) }
        actions(all, index)
    }

    private fun projectile(w: WeaponDefinition, commit: (ProjectileDefinition) -> Unit) {
        val p = w.projectile
        ImGui.separatorText(strings.getString("weapons.projectile"))
        fields.text("projectile.prefab", p.prefab) { commit(p.copy(prefab = it.trim())) }
        fields.decimal("projectile.speed", p.speed) { commit(p.copy(speed = it)) }
        fields.decimal("projectile.gravityScale", p.gravityScale) { commit(p.copy(gravityScale = it)) }
        fields.decimal("projectile.lifetime", p.lifetime) { commit(p.copy(lifetime = it)) }
        fields.decimal("projectile.splashRadius", p.splashRadius) { commit(p.copy(splashRadius = it)) }
        fields.decimal("projectile.splashDamage", p.splashDamage) { commit(p.copy(splashDamage = it)) }
        fields.decimal("projectile.splashImpulse", p.splashImpulse) { commit(p.copy(splashImpulse = it)) }
        fields.text("projectile.blastPrefab", p.blastPrefab) { commit(p.copy(blastPrefab = it.trim())) }
    }

    private fun sounds(w: WeaponDefinition, commit: (Map<String, String>) -> Unit) {
        ImGui.separatorText(strings.getString("weapons.sounds"))
        for (kind in WeaponSoundKind.entries.filter { it.key.isNotEmpty() }) {
            fields.text("sounds.${kind.key}", w.sounds[kind.key].orEmpty()) { commit(withSound(w.sounds, kind, it)) }
        }
    }

    private fun actions(all: List<WeaponDefinition>, index: Int) {
        if (strings.tipped(ImGui.button(strings.label("weapons.move_up")), "weapons.move_up") && index > 0) {
            define(all.toMutableList().also { it.add(index - 1, it.removeAt(index)) })
        }
        ImGui.sameLine()
        val down = strings.tipped(ImGui.button(strings.label("weapons.move_down")), "weapons.move_down")
        if (down && index < all.lastIndex) define(all.toMutableList().also { it.add(index + 1, it.removeAt(index)) })
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("weapons.remove")), "weapons.remove")) {
            define(all.filterIndexed { i, _ -> i != index })
        }
    }

    internal fun define(weapons: List<WeaponDefinition>) {
        EditorViews.run(WeaponOps.define, Json.encodeToJsonElement(WeaponSet.serializer(), WeaponSet(weapons)))
    }

    internal fun withSound(sounds: Map<String, String>, kind: WeaponSoundKind, clip: String): Map<String, String> =
        if (clip.isBlank()) sounds - kind.key else sounds + (kind.key to clip.trim())

    companion object {
        const val NAME = "window.weapons"
        private const val FIRST_WIDTH = 520f
        private const val FIRST_HEIGHT = 480f
    }
}

/** The labelled, tooltipped inputs of one weapon; a field is committed when its input loses focus. */
class WeaponFields(private val strings: StringManager) {
    private val texts = HashMap<String, ImString>()

    fun tip(field: String) = Tooltips.showIfPresent(strings, "weapons.field.$field.tooltip")

    fun text(field: String, value: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(value, TEXT_LIMIT) }
        ImGui.inputText(strings.label("weapons.field.$field"), buffer)
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) commit(buffer.get()) else if (!ImGui.isItemActive()) buffer.set(value)
    }

    fun decimal(field: String, value: Float, commit: (Float) -> Unit) =
        number(field, value.toString()) { raw -> raw.toFloatOrNull()?.takeIf { it.isFinite() }?.let(commit) }

    fun whole(field: String, value: Int, commit: (Int) -> Unit) =
        number(field, value.toString()) { raw -> raw.toIntOrNull()?.let(commit) }

    private fun number(field: String, shown: String, commit: (String) -> Unit) {
        val buffer = texts.getOrPut(bufferKey(field)) { ImString(shown, TEXT_LIMIT) }
        ImGui.inputText(strings.label("weapons.field.$field"), buffer)
        tip(field)
        if (ImGui.isItemDeactivatedAfterEdit()) {
            commit(buffer.get().trim())
        } else if (!ImGui.isItemActive()) {
            buffer.set(shown)
        }
    }

    fun <T : Enum<T>> choice(field: String, value: T, options: List<T>, commit: (T) -> Unit) {
        val key = "weapons.field.$field"
        MImGui.combo(key, strings.label(key), strings.getString("weapons.$field.${value.name}")) {
            for (option in options) {
                val entry = "${strings.getString("weapons.$field.${option.name}")}###weapons.$field.${option.name}"
                if (MImGui.comboItem(entry, option == value)) commit(option)
            }
        }
        tip(field)
    }

    private fun bufferKey(field: String) = ImGui.getID(field).toString()

    private companion object {
        const val TEXT_LIMIT = 256
    }
}

internal object WeaponDefaults {
    fun weapon(existing: List<WeaponDefinition>): WeaponDefinition {
        val taken = existing.map { it.id }.toSet()
        val id = generateSequence(1) { it + 1 }.map { "weapon_$it" }.first { it !in taken }
        return WeaponDefinition(id, "weapon.$id")
    }
}
