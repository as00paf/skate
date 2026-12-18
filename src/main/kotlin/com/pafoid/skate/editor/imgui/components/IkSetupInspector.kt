package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.events.AnimatorAction
import com.pafoid.skate.editor.help.HelpTopics
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.animation.ik.IkChains
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.ik.matchingIkPreset
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import imgui.flag.ImGuiDir
import imgui.type.ImInt
import imgui.type.ImString
import java.util.Collections

private const val IK_SETUP = "component.IkSetup"
private const val IK_CHAIN = "component.IkChainDef"
private const val IK_HELP_TOPIC = HelpTopics.IK_SETUP

/** Opens every tree node, so a headless render test reaches each row. */
internal var ikSetupInspectorExpandAll = false

/**
 * [IkChainDef] is immutable, so every edit returns a copy that the inspector stores back in the list; nothing here
 * touches ImGui.
 */
object IkChainEditing {
    /**
     * Bones the inspector shows for a chain of [kind]: a LIMB is upper, lower and end bone, a LOOK the one bone that
     * turns, HIPS the one bone that moves, a CHAIN its start and end (the rig fills in the bones between).
     */
    fun boneCount(kind: IkChainKind) = IkChains.bonesNeeded(kind)

    private fun defaultSlots(kind: IkChainKind) = when (kind) {
        IkChainKind.LIMB -> listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT)
        IkChainKind.LOOK -> listOf(HumanoidBone.HEAD)
        IkChainKind.HIPS -> listOf(HumanoidBone.HIPS)
        IkChainKind.CHAIN -> listOf(HumanoidBone.SPINE, HumanoidBone.NECK)
    }

    fun boneRoleKey(kind: IkChainKind, index: Int) = when (kind) {
        IkChainKind.LIMB -> "component.IkChainDef.bone.limb.$index"
        IkChainKind.LOOK -> "component.IkChainDef.bone.look"
        IkChainKind.HIPS -> "component.IkChainDef.bone.hips"
        IkChainKind.CHAIN -> "component.IkChainDef.bone.chain.$index"
    }

    fun uniqueName(existing: List<IkChainDef>, base: String): String {
        val used = existing.map { it.name }.toSet()
        if (base !in used) return base
        return generateSequence(2) { it + 1 }.map { "$base $it" }.first { it !in used }
    }

    fun newChain(existing: List<IkChainDef>, baseName: String) =
        IkChainDef(uniqueName(existing, baseName), IkChainKind.LIMB, slots = defaultSlots(IkChainKind.LIMB))

    /** [def] with another [kind]: the slots keep what fits and take the kind's defaults for the rest; overrides are cut to size. */
    fun withKind(def: IkChainDef, kind: IkChainKind): IkChainDef {
        if (kind == def.kind) return def
        val n = boneCount(kind)
        return def.copy(kind = kind, slots = fit(def.slots, n, defaultSlots(kind)), boneNames = if (def.boneNames.isEmpty()) emptyList() else fit(def.boneNames, n))
    }

    fun withSlot(def: IkChainDef, index: Int, slot: HumanoidBone): IkChainDef {
        val slots = fit(def.slots, boneCount(def.kind), defaultSlots(def.kind)).toMutableList()
        if (index !in slots.indices) return def
        slots[index] = slot
        return def.copy(slots = slots)
    }

    /** Sets the bone name override of bone [index]; clearing every override goes back to the humanoid slots. */
    fun withBoneName(def: IkChainDef, index: Int, name: String): IkChainDef {
        val n = boneCount(def.kind)
        if (index !in 0 until n) return def
        val names = fit(def.boneNames, n).toMutableList().also { it[index] = name }
        return def.copy(boneNames = if (names.all { it.isBlank() }) emptyList() else names)
    }

    /** [def] renamed to [name]; null when [name] is blank or another chain has it (chains are told apart by name). */
    fun rename(existing: List<IkChainDef>, index: Int, name: String): IkChainDef? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || existing.withIndex().any { (i, c) -> i != index && c.name == trimmed }) return null
        return existing[index].copy(name = trimmed)
    }

    fun range(field: String): FieldRange = FieldRange.of(runCatching { IkChainDef::class.java.getDeclaredField(field) }.getOrNull())

    private fun <T> fit(list: List<T>, n: Int, pad: List<T>): List<T> = (list + pad.drop(list.size)).take(n)

    private fun fit(list: List<String>, n: Int): List<String> = (list + List(n) { "" }).take(maxOf(n, 0))
}

/**
 * The guided part of the IkSetup inspector: the starters a person adds one by one ("Feet on ground", "Look at
 * target", "Hands on object"), taken from the engine's humanoid presets so they fit any humanoid rig.
 */
object IkSetupStarters {
    enum class Starter { FEET, LOOK, HANDS }

    private const val CARD = "ik.setup.card"

    fun key(starter: Starter) = "$CARD.starter.${starter.name.lowercase()}"

    /** The chains [starter] adds: the walker's feet or look-at, or the parkour hands reaching for a target object. */
    fun chains(starter: Starter): List<IkChainDef> = when (starter) {
        Starter.FEET -> IkPreset.HUMANOID_WALKER.chains.filter { it.kind == IkChainKind.LIMB }
        Starter.LOOK -> IkPreset.HUMANOID_WALKER.chains.filter { it.kind == IkChainKind.LOOK }
        Starter.HANDS -> IkPreset.PARKOUR.chains
            .filter { it.slots.any { slot -> slot == HumanoidBone.LEFT_HAND || slot == HumanoidBone.RIGHT_HAND } }
            .map { it.copy(target = "${it.name} target") }
    }

    /** [existing] plus the chains of [starter] it does not have yet (by name), so a second click adds nothing. */
    fun added(existing: List<IkChainDef>, starter: Starter): List<IkChainDef> {
        val names = existing.map { it.name }.toSet()
        return existing + chains(starter).filter { it.name !in names }
    }

    fun canAdd(existing: List<IkChainDef>, starter: Starter) = added(existing, starter).size > existing.size

    /** True for a setup with no chains: the inspector leads with the card. */
    fun needsSetup(setup: IkSetup) = setup.chains.isEmpty()

    /** "3 chains: Left foot, Right foot, Look". */
    fun summary(strings: StringManager, chains: List<IkChainDef>): String =
        strings.getString("$CARD.summary", chains.size, chains.joinToString(", ") { it.name })
}

/**
 * IkSetup inspector: a card with the starters and presets while the setup has no chains, else a summary, the starters
 * still missing and the preset row; the preview toggle; then, under Advanced, the chains as a list (add, remove,
 * reorder), each with its name, kind, bones (humanoid slots, or bone names picked from the character's skeleton),
 * target, pole, goal, weight, ramp, end alignment, look angle and axis, and its enabled toggle; then the chains the rig
 * could not set up.
 */
fun IkSetup.imgui(engine: Engine) {
    val strings = engine.stringManager
    ImGui.pushID(this.javaClass.simpleName + this.name)
    val skeleton = gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton
    val boneNames = skeleton?.getAllBones()?.map { it.name }?.sorted().orEmpty()

    val starters = IkSetupStarters.Starter.entries.map { starter ->
        SetupCard.Choice(IkSetupStarters.key(starter), IkSetupStarters.canAdd(chains, starter)) {
            val next = IkSetupStarters.added(chains, starter)
            chains.clear()
            chains += next
        }
    }
    if (IkSetupStarters.needsSetup(this)) {
        SetupCard.draw(strings, "ik.setup.card", IK_HELP_TOPIC, starters) { presetRow(strings, this) }
    } else {
        ImGui.textUnformatted(IkSetupStarters.summary(strings, chains))
        wrappedHint(strings.getString("ik.setup.card.add"))
        SetupCard.choiceRow(strings, starters)
        presetRow(strings, this)
    }
    if (MImGui.checkbox(strings.getString("$IK_SETUP.preview"), preview, "$IK_SETUP.preview")) preview = !preview
    Tooltips.showIfPresent(strings, "$IK_SETUP.preview${Tooltips.SUFFIX}")

    SetupCard.advanced(strings, "ikSetup", forceOpen = ikSetupInspectorExpandAll) { chainList(engine, boneNames) }

    if (problems.isNotEmpty()) {
        sectionHeader(strings.getString("$IK_SETUP.problems"))
        Tooltips.showIfPresent(strings, "$IK_SETUP.problems${Tooltips.SUFFIX}")
        problems.forEach { wrappedHint(it) }
    }
    ImGui.popID()
}

private fun IkSetup.chainList(engine: Engine, boneNames: List<String>) {
    val strings = engine.stringManager
    if (ikSetupInspectorExpandAll) ImGui.setNextItemOpen(true)
    val open = ImGui.treeNode("${strings.getString("$IK_SETUP.chains")} (${chains.size})###ikSetup.chains")
    Tooltips.showIfPresent(strings, "$IK_SETUP.chains${Tooltips.SUFFIX}")
    if (!open) return
    if (chains.isEmpty()) ImGui.textDisabled(strings.getString("inspector.list.empty"))
    var edit: ChainListEdit? = null
    chains.indices.forEach { i -> chainNode(engine, i, boneNames)?.let { edit = it } }
    if (strings.tippedWith(ImGui.button("+##add"), "inspector.list.add.tooltip")) {
        chains += IkChainEditing.newChain(chains, strings.getString("$IK_SETUP.chain.default"))
    }
    when (val e = edit) {
        is ChainListEdit.Remove -> chains.removeAt(e.index)
        is ChainListEdit.SwapWithNext -> Collections.swap(chains, e.index, e.index + 1)
        null -> Unit
    }
    ImGui.treePop()
}

/** What a chain's row buttons asked for, applied after the list is drawn. */
private sealed interface ChainListEdit {
    data class Remove(val index: Int) : ChainListEdit
    data class SwapWithNext(val index: Int) : ChainListEdit
}

/** Chain [i]'s node: move up and down, remove, "Create target here", then its fields. */
private fun IkSetup.chainNode(engine: Engine, i: Int, boneNames: List<String>): ChainListEdit? {
    val strings = engine.stringManager
    var edit: ChainListEdit? = null
    ImGui.pushID(i)
    if (ikSetupInspectorExpandAll) ImGui.setNextItemOpen(true)
    if (ImGui.treeNode("${chains[i].name}###chain")) {
        if (ImGui.arrowButton("##up", ImGuiDir.Up) && i > 0) edit = ChainListEdit.SwapWithNext(i - 1)
        Tooltips.showIfPresent(strings, "inspector.list.up.tooltip")
        MImGui.sameLineIfFits(ImGui.getFrameHeight())
        if (ImGui.arrowButton("##down", ImGuiDir.Down) && i < chains.size - 1) edit = ChainListEdit.SwapWithNext(i)
        Tooltips.showIfPresent(strings, "inspector.list.down.tooltip")
        MImGui.sameLineIfFits(MImGui.buttonWidth("-"))
        if (strings.tippedWith(ImGui.button("-##remove"), "inspector.list.remove.tooltip")) {
            edit = ChainListEdit.Remove(i)
        }
        val createTarget = strings.getString("$IK_SETUP.createTarget")
        MImGui.sameLineIfFits(MImGui.buttonWidth(createTarget))
        if (strings.tippedWith(ImGui.button("$createTarget##createTarget"), "$IK_SETUP.createTarget${Tooltips.SUFFIX}")) {
            engine.eventSystem.publish(AnimatorAction.CreateIkTarget(this, chains[i].name))
        }
        chains[i] = chainFields(engine, chains, i, boneNames)
        ImGui.treePop()
    }
    ImGui.popID()
    return edit
}

private fun presetRow(strings: StringManager, setup: IkSetup) {
    val presets = IkPreset.entries
    val labels = (listOf(strings.getString("$IK_SETUP.preset.custom")) + EnumLabels.all(strings, presets)).toTypedArray()
    val current = ImInt(matchingIkPreset(setup.chains)?.let { it.ordinal + 1 } ?: 0)
    inspectorRow(strings, "ikSetup.preset", "$IK_SETUP.preset") {
        if (ImGui.combo("##value", current, labels, labels.size) && current.get() > 0) {
            setup.chains.clear()
            setup.chains += presets[current.get() - 1].chains
        }
    }
}

private fun chainFields(engine: Engine, chains: List<IkChainDef>, index: Int, skeletonBones: List<String>): IkChainDef {
    val strings = engine.stringManager
    var def = chains[index]

    inspectorRow(strings, "ikChain.name", "$IK_CHAIN.name") {
        val text = ImString(def.name, 128)
        if (ImGui.inputText("##value", text)) IkChainEditing.rename(chains, index, text.get())?.let { def = it }
    }
    inspectorRow(strings, "ikChain.kind", "$IK_CHAIN.kind") {
        val kinds = IkChainKind.entries
        val labels = EnumLabels.all(strings, kinds)
        val current = ImInt(def.kind.ordinal)
        if (ImGui.combo("##value", current, labels, labels.size)) def = IkChainEditing.withKind(def, kinds[current.get()])
    }

    val slotLabels = EnumLabels.all(strings, HumanoidBone.entries)
    for (bone in 0 until IkChainEditing.boneCount(def.kind)) {
        val role = strings.getString(IkChainEditing.boneRoleKey(def.kind, bone))
        ImGui.pushID("bone$bone")
        MImGui.row(role, "slot") {
            val current = ImInt((def.slots.getOrNull(bone) ?: HumanoidBone.HIPS).ordinal)
            if (ImGui.combo("##value", current, slotLabels, slotLabels.size)) def = IkChainEditing.withSlot(def, bone, HumanoidBone.entries[current.get()])
            Tooltips.showIfPresent(strings, "$IK_CHAIN.slots${Tooltips.SUFFIX}")
        }
        MImGui.row(strings.getString("ik.setup.boneName", role), "name") {
            val value = def.boneNames.getOrElse(bone) { "" }
            if (skeletonBones.isEmpty()) {
                val text = ImString(value, 128)
                if (ImGui.inputText("##value", text)) def = IkChainEditing.withBoneName(def, bone, text.get())
            } else {
                val options = (listOf(strings.getString("ik.setup.boneName.none")) + skeletonBones).toTypedArray()
                val current = ImInt(skeletonBones.indexOf(value) + 1)
                if (ImGui.combo("##value", current, options, options.size)) {
                    def = IkChainEditing.withBoneName(def, bone, if (current.get() == 0) "" else skeletonBones[current.get() - 1])
                }
            }
            Tooltips.showIfPresent(strings, "$IK_CHAIN.boneNames${Tooltips.SUFFIX}")
        }
        ImGui.popID()
    }

    textRow(strings, "target", def.target) { def = def.copy(target = it) }
    if (def.kind == IkChainKind.LIMB) textRow(strings, "pole", def.pole) { def = def.copy(pole = it) }
    textRow(strings, "goal", def.goal) { def = def.copy(goal = it) }
    floatRow(strings, "weight", def.weight) { def = def.copy(weight = it) }
    floatRow(strings, "rampSeconds", def.rampSeconds) { def = def.copy(rampSeconds = it) }
    when (def.kind) {
        IkChainKind.LIMB -> inspectorRow(strings, "ikChain.alignRotation", "$IK_CHAIN.alignRotation") {
            if (ImGui.checkbox("##value", def.alignRotation)) def = def.copy(alignRotation = !def.alignRotation)
        }
        IkChainKind.LOOK -> {
            floatRow(strings, "maxAngleDegrees", def.maxAngleDegrees) { def = def.copy(maxAngleDegrees = it) }
            MImGui.drawVec3Control(strings.getString("$IK_CHAIN.axis"), def.axis)
            Tooltips.showIfPresent(strings, "$IK_CHAIN.axis${Tooltips.SUFFIX}")
        }
        IkChainKind.HIPS -> floatRow(strings, "maxReach", def.maxReach) { def = def.copy(maxReach = it) }
        IkChainKind.CHAIN -> floatRow(strings, "maxBendDegrees", def.maxBendDegrees) { def = def.copy(maxBendDegrees = it) }
    }
    inspectorRow(strings, "ikChain.enabled", "$IK_CHAIN.enabled") {
        if (ImGui.checkbox("##value", def.enabled)) def = def.copy(enabled = !def.enabled)
    }
    return def
}

private fun textRow(strings: StringManager, field: String, value: String, set: (String) -> Unit) {
    inspectorRow(strings, "ikChain.$field", "$IK_CHAIN.$field") {
        val text = ImString(value, 128)
        if (ImGui.inputText("##value", text)) set(text.get())
    }
}

private fun floatRow(strings: StringManager, field: String, value: Float, set: (Float) -> Unit) {
    val range = IkChainEditing.range(field)
    inspectorRow(strings, "ikChain.$field", "$IK_CHAIN.$field") {
        val v = floatArrayOf(value)
        if (MImGui.dragFloatRanged("##value", v, 0.1f, range)) set(range.clamp(v[0]))
    }
}
