package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.components.AssetRefPicker
import com.pafoid.skate.editor.imgui.components.FieldRange
import com.pafoid.skate.editor.imgui.components.StringListEditor
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfig
import com.pafoid.skate.engine.gameplay.combat.DamageMath
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import imgui.ImGui
import imgui.type.ImBoolean
import imgui.type.ImString
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

private const val ITEM = "item.file"

/** An [EquipDef] with its own vectors, so editing one copy never changes another. */
internal fun EquipDef.deepCopy(): EquipDef = copy(offset = Vector3f(offset), rotationDeg = Vector3f(rotationDeg), scale = Vector3f(scale))

/** An [ItemDef] with its own equip vectors. */
internal fun ItemDef.deepCopy(): ItemDef = copy(equip = equip?.deepCopy())

/** Edits of an [ItemDef] (GPL-36) that are more than a field copy. Pure, so they are tested. */
object ItemEdits {
    /** Adds a stat named `stat`, `stat2`, ... (the first free name) at 0. */
    fun addStat(item: ItemDef): ItemDef {
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) "stat" else "stat$it" }.first { it !in item.stats }
        return item.copy(stats = item.stats + (name to 0f))
    }

    /** Renames stat [from] to [to], keeping its place; ignored when [to] is taken by another stat. */
    fun renameStat(item: ItemDef, from: String, to: String): ItemDef {
        if (from == to || to in item.stats || from !in item.stats) return item
        return item.copy(stats = item.stats.entries.associate { (k, v) -> (if (k == from) to else k) to v })
    }

    fun setStat(item: ItemDef, key: String, value: Float): ItemDef = item.copy(stats = item.stats + (key to value))

    fun removeStat(item: ItemDef, key: String): ItemDef = item.copy(stats = item.stats - key)

    /** Adds the `resist.<type>` stat at 0 (GPL-45); unchanged when the item already has it or [type] is blank. */
    fun addResistance(item: ItemDef, type: String): ItemDef {
        val key = DamageMath.RESIST_PREFIX + type
        return if (type.isBlank() || key in item.stats) item else item.copy(stats = item.stats + (key to 0f))
    }

    /** Damage types of [types] the item has no `resist.<type>` stat for yet, to offer in Add Resistance. */
    fun missingResistances(item: ItemDef, types: List<String>): List<String> =
        types.filter { DamageMath.RESIST_PREFIX + it !in item.stats }

    /** Makes the item equippable (on [slot], the first default slot) or not. */
    fun equippable(item: ItemDef, on: Boolean, slot: String = SkeletonConfig.HUMANOID.slotIds.firstOrNull().orEmpty()): ItemDef = when {
        on && item.equip == null -> item.copy(equip = EquipDef(slot))
        !on -> item.copy(equip = null)
        else -> item
    }

    /** Whether the item wears out (starting at [durability] uses) or never does. */
    fun wearsOut(item: ItemDef, on: Boolean, durability: Int = DEFAULT_DURABILITY): ItemDef =
        item.copy(maxDurability = if (on) item.maxDurability ?: durability else null)

    const val DEFAULT_DURABILITY = 100

    /** Adds an override of material `material`, `material2`, ... (the first free name) that changes nothing yet (GPL-28). */
    fun addMaterialOverride(equip: EquipDef): EquipDef {
        val name = generateSequence(1) { it + 1 }.map { if (it == 1) "material" else "material$it" }.first { it !in equip.materialOverrides }
        return equip.copy(materialOverrides = equip.materialOverrides + (name to MaterialOverride()))
    }

    /** Renames the override of material [from] to [to], keeping its place; ignored when [to] is blank or taken. */
    fun renameMaterialOverride(equip: EquipDef, from: String, to: String): EquipDef {
        val overrides = equip.materialOverrides
        if (from == to || to.isBlank() || to in overrides || from !in overrides) return equip
        return equip.copy(materialOverrides = overrides.entries.associate { (k, v) -> (if (k == from) to else k) to v })
    }

    fun setMaterialOverride(equip: EquipDef, name: String, override: MaterialOverride): EquipDef =
        equip.copy(materialOverrides = equip.materialOverrides + (name to override))

    fun removeMaterialOverride(equip: EquipDef, name: String): EquipDef = equip.copy(materialOverrides = equip.materialOverrides - name)
}

/**
 * Edits of one `*.item.json` until Apply or Revert (GPL-36). Reloads when another file is shown, or when the file
 * changes on disk while nothing is being edited. Pure.
 */
class ItemFileDraft {
    var file: File? = null
        private set
    private var saved: ItemDef? = null

    /** The item as edited. Equip vectors may be edited in place; they belong to this draft. */
    var item: ItemDef = ItemDef("")
        private set

    /** The file is not a readable item: nothing to edit. */
    var error: String? = null
        private set

    val dirty: Boolean get() = saved != null && item != saved

    fun show(file: File, text: String) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { CharacterConfigs.json.decodeFromString(ItemDef.serializer(), text) }
        error = parsed.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        saved = parsed.getOrNull()
        revert()
    }

    fun edit(next: ItemDef) {
        item = next
    }

    fun revert() {
        item = saved?.deepCopy() ?: ItemDef("")
    }

    fun applied() {
        saved = item.deepCopy()
    }

    /** String keys of what stops the item from being saved (blank id, a blank stat name, an equip without slot). */
    fun problems(): List<String> = buildList {
        if (item.id.isBlank()) add("$ITEM.problem.id")
        if (item.maxStack < 1) add("$ITEM.problem.maxStack")
        if ((item.maxDurability ?: 1) < 1) add("$ITEM.problem.durability")
        if (item.stats.keys.any { it.isBlank() }) add("$ITEM.problem.stat")
        if (item.equip?.slot?.isBlank() == true) add("$ITEM.problem.slot")
    }

    /**
     * The edited item as the file's text; the icon, model and override texture paths go through [relativize]
     * (project-relative, `engine:`).
     */
    fun text(relativize: (String) -> String): String {
        val equip = item.equip?.let { e ->
            e.copy(
                model = e.model.takeIf(String::isNotBlank)?.let(relativize).orEmpty(),
                materialOverrides = e.materialOverrides.mapValues { (_, o) -> o.copy(baseColorTexture = o.baseColorTexture?.takeIf(String::isNotBlank)?.let(relativize)) },
            )
        }
        val out = item.copy(iconPath = item.iconPath?.takeIf(String::isNotBlank)?.let(relativize), equip = equip)
        return CharacterConfigs.json.encodeToString(ItemDef.serializer(), out) + "\n"
    }

    companion object {
        fun handles(file: File): Boolean = file.name.lowercase().endsWith(ItemDatabase.EXTENSION)
    }
}

/**
 * The Properties window section for a `*.item.json` selected in the Project window (GPL-36): id, display name key,
 * icon, stacking, durability, tags, stats and how the item is worn, then Revert and Apply. Apply is a
 * [SaveConfigFileCommand]: undoable, and a failed write keeps the edits in the draft. Items load when the game starts.
 */
class ItemFileInspector(
    private val engine: Engine,
    /** Runs the save as an undoable command; the editor's undo manager reports a failure in the error dialog. */
    private val execute: (Command) -> Unit = { it.execute() },
) : FileInspector {
    internal val draft = ItemFileDraft()
    private var loadedFor: Pair<File, Long>? = null

    override fun handles(file: File): Boolean = ItemFileDraft.handles(file)

    /** Loads [file] into the draft when it is new or changed on disk. */
    internal fun refresh(file: File) {
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it) }
    }

    /** Saves the draft to [file]; false when the item has problems or the write failed. */
    internal fun apply(file: File): Boolean {
        if (draft.problems().isNotEmpty()) return false
        val command = SaveConfigFileCommand(file, draft.text(engine.assetsManager.paths::relativize))
        execute(command)
        if (!command.wasSuccessful()) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }

    override fun render(file: File) {
        refresh(file)
        val strings = engine.stringManager
        ImGui.text("${Icons.SLIDERS} ${file.name}")
        MImGui.textDisabled(strings.getString("$ITEM.hint"))
        ImGui.separator()
        ImGui.spacing()
        draft.error?.let {
            MImGui.warningText("${Icons.INFO} ${strings.getString("$ITEM.invalid", it)}")
            return
        }
        val item = draft.item
        row(strings, "id") { text("##id", item.id) { draft.edit(draft.item.copy(id = it)) } }
        row(strings, "nameKey") { text("##nameKey", item.nameKey) { draft.edit(draft.item.copy(nameKey = it)) } }
        row(strings, "iconPath") {
            assetField("icon", item.iconPath.orEmpty(), AssetFolder.TEXTURES) { draft.edit(draft.item.copy(iconPath = it.ifBlank { null })) }
        }
        row(strings, "maxStack") { int("##maxStack", item.maxStack) { draft.edit(draft.item.copy(maxStack = it)) } }
        row(strings, "wearsOut") {
            val on = ImBoolean(item.maxDurability != null)
            if (ImGui.checkbox("##wearsOut", on)) draft.edit(ItemEdits.wearsOut(draft.item, on.get()))
        }
        item.maxDurability?.let { durability ->
            row(strings, "maxDurability") { int("##maxDurability", durability) { draft.edit(draft.item.copy(maxDurability = it)) } }
        }
        StringListEditor.draw(engine, "item.tags", strings.getString("$ITEM.tags"), "$ITEM.tags${Tooltips.SUFFIX}", item.tags.toList())
            ?.let { tags -> draft.edit(draft.item.copy(tags = tags.toCollection(LinkedHashSet()))) }
        stats(strings, item)
        equip(strings, item)

        draft.problems().forEach { MImGui.warningText("${Icons.INFO} ${strings.getString(it)}") }
        ImGui.spacing()
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.config.revert", "${Icons.UNDO} ")), "btn.config.revert")) draft.revert()
        ImGui.sameLine()
        ImGui.beginDisabled(draft.problems().isNotEmpty())
        if (strings.tipped(ImGui.button(strings.label("btn.config.apply", "${Icons.CHECK} ")), "btn.config.apply")) apply(file)
        ImGui.endDisabled()
        ImGui.endDisabled()
    }

    private fun stats(strings: StringManager, item: ItemDef) {
        ImGui.spacing()
        ImGui.textUnformatted("${strings.getString("$ITEM.stats")} (${item.stats.size})")
        Tooltips.showIfPresent(strings, "$ITEM.stats${Tooltips.SUFFIX}")
        ImGui.separator()
        var edit: ((ItemDef) -> ItemDef)? = null
        item.stats.entries.forEachIndexed { i, (key, value) ->
            ImGui.pushID("item.stat.$i")
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.5f)
            val name = ImString(key, 128)
            if (ImGui.inputText("##key", name)) edit = { ItemEdits.renameStat(it, key, name.get()) }
            Tooltips.showIfPresent(strings, "$ITEM.stats.key${Tooltips.SUFFIX}")
            ImGui.sameLine()
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - MImGui.buttonWidth("-") - ImGui.getStyle().itemSpacingX)
            val v = floatArrayOf(value)
            if (ImGui.dragFloat("##value", v, 0.01f)) edit = { ItemEdits.setStat(it, key, v[0]) }
            Tooltips.showIfPresent(strings, "$ITEM.stats.value${Tooltips.SUFFIX}")
            ImGui.sameLine()
            if (strings.tipped(ImGui.button("-##remove"), "inspector.list.remove")) edit = { ItemEdits.removeStat(it, key) }
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("$ITEM.stats.add", "+ ")), "$ITEM.stats.add")) edit = ItemEdits::addStat
        // GPL-45: a resistance to one of the project's damage types (read when the list opens)
        ImGui.sameLine()
        ImGui.setNextItemWidth(ImGui.getContentRegionAvailX())
        if (ImGui.beginCombo("##resist", strings.getString("$ITEM.stats.resist"))) {
            val types = ItemEdits.missingResistances(item, DamageTypes.ids(engine.assetsManager.paths.projectRoot))
            if (types.isEmpty()) ImGui.textDisabled(strings.getString("$ITEM.stats.resist.none"))
            types.forEach { type -> if (ImGui.selectable("$type##resist_$type")) edit = { ItemEdits.addResistance(it, type) } }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(strings, "$ITEM.stats.resist${Tooltips.SUFFIX}")
        edit?.let { draft.edit(it(draft.item)) }
    }

    private fun equip(strings: StringManager, item: ItemDef) {
        ImGui.spacing()
        ImGui.textUnformatted(strings.getString("$ITEM.equip"))
        Tooltips.showIfPresent(strings, "$ITEM.equip${Tooltips.SUFFIX}")
        ImGui.separator()
        row(strings, "equippable") {
            val on = ImBoolean(item.equip != null)
            if (ImGui.checkbox("##equippable", on)) draft.edit(ItemEdits.equippable(draft.item, on.get()))
        }
        val equip = item.equip ?: return
        fun set(next: EquipDef) = draft.edit(draft.item.copy(equip = next))
        row(strings, "slot") {
            ImGui.setNextItemWidth(-1f)
            if (ImGui.beginCombo("##slot", equip.slot.ifBlank { strings.getString("inspector.string_field.none") })) {
                SkeletonConfig.HUMANOID.slotIds.forEach { slot -> if (ImGui.selectable("$slot##$slot", slot == equip.slot)) set(equip.copy(slot = slot)) }
                ImGui.endCombo()
            }
            text("##slotText", equip.slot) { set(equip.copy(slot = it)) }
        }
        row(strings, "model") { assetField("model", equip.model, AssetFolder.MODELS) { set(equip.copy(model = it)) } }
        row(strings, "skinned") {
            val on = ImBoolean(equip.skinned)
            if (ImGui.checkbox("##skinned", on)) set(equip.copy(skinned = on.get()))
        }
        StringListEditor.draw(engine, "item.hidesParts", strings.getString("$ITEM.hidesParts"), "$ITEM.hidesParts${Tooltips.SUFFIX}", equip.hidesParts)
            ?.let { set(equip.copy(hidesParts = it)) }
        // In place: the vectors belong to the draft (dirty compares them by value).
        MImGui.drawVec3Control(strings.getString("$ITEM.offset"), equip.offset)
        Tooltips.showIfPresent(strings, "$ITEM.offset${Tooltips.SUFFIX}")
        MImGui.drawVec3Control(strings.getString("$ITEM.rotationDeg"), equip.rotationDeg)
        Tooltips.showIfPresent(strings, "$ITEM.rotationDeg${Tooltips.SUFFIX}")
        MImGui.drawVec3Control(strings.getString("$ITEM.scale"), equip.scale, resetValue = 1f)
        Tooltips.showIfPresent(strings, "$ITEM.scale${Tooltips.SUFFIX}")
        materialOverrides(strings, equip, ::set)
    }

    /** GPL-28: per material name, a colour, roughness, metallic and texture, each set only when ticked. */
    private fun materialOverrides(strings: StringManager, equip: EquipDef, set: (EquipDef) -> Unit) {
        val key = "$ITEM.materialOverrides"
        ImGui.spacing()
        ImGui.textUnformatted("${strings.getString(key)} (${equip.materialOverrides.size})")
        Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
        var next: EquipDef? = null
        equip.materialOverrides.entries.forEachIndexed { i, (name, o) ->
            ImGui.pushID("item.override.$i")
            ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - MImGui.buttonWidth("-") - ImGui.getStyle().itemSpacingX)
            val buffer = ImString(name, 128)
            if (ImGui.inputText("##name", buffer)) next = ItemEdits.renameMaterialOverride(equip, name, buffer.get())
            Tooltips.showIfPresent(strings, "$key.name${Tooltips.SUFFIX}")
            ImGui.sameLine()
            if (strings.tipped(ImGui.button("-##remove"), "inspector.list.remove")) next = ItemEdits.removeMaterialOverride(equip, name)
            fun put(changed: MaterialOverride) { next = ItemEdits.setMaterialOverride(equip, name, changed) }
            optional(strings, "baseColor", o.baseColor != null, { put(o.copy(baseColor = if (it) Vector4f(1f) else null)) }) {
                val c = o.baseColor!!.let { floatArrayOf(it.x, it.y, it.z, it.w) }
                if (ImGui.colorEdit4("##baseColor", c)) put(o.copy(baseColor = Vector4f(c[0], c[1], c[2], c[3])))
            }
            optional(strings, "roughness", o.roughness != null, { put(o.copy(roughness = if (it) 0.5f else null)) }) {
                val v = floatArrayOf(o.roughness!!)
                if (ImGui.sliderFloat("##roughness", v, 0f, 1f)) put(o.copy(roughness = v[0]))
            }
            optional(strings, "metallic", o.metallic != null, { put(o.copy(metallic = if (it) 0f else null)) }) {
                val v = floatArrayOf(o.metallic!!)
                if (ImGui.sliderFloat("##metallic", v, 0f, 1f)) put(o.copy(metallic = v[0]))
            }
            row(strings, "materialOverrides.baseColorTexture") {
                assetField("baseColorTexture", o.baseColorTexture.orEmpty(), AssetFolder.TEXTURES) { put(o.copy(baseColorTexture = it.ifBlank { null })) }
            }
            ImGui.separator()
            ImGui.popID()
        }
        if (strings.tipped(ImGui.button(strings.label("$key.add", "+ ")), "$key.add")) next = ItemEdits.addMaterialOverride(equip)
        next?.let(set)
    }

    /** A row with a tick box ([on]: the value is set) and, when ticked, its [widget]. */
    private inline fun optional(strings: StringManager, field: String, on: Boolean, crossinline toggle: (Boolean) -> Unit, crossinline widget: () -> Unit) =
        row(strings, "materialOverrides.$field") {
            val b = ImBoolean(on)
            if (ImGui.checkbox("##set_$field", b)) toggle(b.get())
            if (on) {
                ImGui.sameLine()
                ImGui.setNextItemWidth(-1f)
                widget()
            }
        }

    private inline fun row(strings: StringManager, field: String, crossinline widget: () -> Unit) {
        val key = "$ITEM.$field"
        MImGui.row(strings.getString(key), "item.$field", labelExtra = { Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX) }) {
            widget()
            Tooltips.showIfPresent(strings, key + Tooltips.SUFFIX)
        }
    }

    private fun text(id: String, value: String, set: (String) -> Unit) {
        val buffer = ImString(value, 256)
        ImGui.setNextItemWidth(-1f)
        if (ImGui.inputText(id, buffer)) set(buffer.get())
    }

    private fun int(id: String, value: Int, set: (Int) -> Unit) {
        val v = intArrayOf(value)
        ImGui.setNextItemWidth(-1f)
        if (MImGui.dragIntRanged(id, v, 1f, MIN_ONE)) set(MIN_ONE.clamp(v[0]))
    }

    /** A path field with a picker of [kind] files and a drop target; [set] gets the new path ("" clears it). */
    private fun assetField(id: String, value: String, kind: AssetFolder, set: (String) -> Unit) {
        text("##$id", value, set)
        AssetRefPicker.dropTarget(kind) { set(it) }
        AssetRefPicker.combo(engine, "item.$id", value.ifBlank { null }, kind) { set(it.orEmpty()) }
    }

    private companion object {
        val MIN_ONE = FieldRange(1.0, Double.MAX_VALUE, 0.0)
    }
}
