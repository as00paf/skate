package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.operations.AssetOps.projectFile
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object ClothOps {
    private val SCENE = OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name, with 'entity'")
    private val ENTITY = OpParam(
        "entity", OpParamType.ENTITY, required = false,
        doc = "Entity path, Parent/Child: one with a ClothComponent, or a character wearing cloth items",
    )
    private val SLOT = OpParam(
        "slot", OpParamType.STRING, required = false, doc = "Only this equipment slot (default: every worn cloth item)",
    )
    private val ITEM = OpParam(
        "item", OpParamType.PATH, required = false,
        doc = "An .item.json file relative to the project folder, instead of 'scene' and 'entity'",
    )

    sealed interface Target

    data class OnEntity(val entity: Ref<GameObject>, val slot: String? = null) : Target

    data class InItem(val file: Ref<File>) : Target

    private fun target(args: OpArgs, slot: String? = null): Target {
        val item = args.optString("item")
        val onEntity = args.optString("scene") != null || args.optString("entity") != null
        if ((item != null) == onEntity) throw OpFailure("Give either 'item', or 'scene' and 'entity'")
        if (item != null) return InItem(Ref { it.projectFile(item) })
        return OnEntity(OpTargets.entityRef(args), slot)
    }

    data class PresetArgs(val target: Target, val preset: ClothPreset)

    val applyPreset = object : Operation<PresetArgs>(
        "cloth.applyPreset",
        "Sets every cloth setting of a ClothComponent, or of an equipment item's file, to a preset, as one undo " +
            "step. Jacket, shirt, cape and skirt are for items skinned to a humanoid; flag also suits a plain " +
            "ClothComponent",
        OpKind.EDIT,
        listOf(
            OpParam("preset", OpParamType.STRING, required = true, doc = ClothPreset.entries.joinToString("|")),
            SCENE, ENTITY.copy(doc = "Entity path, Parent/Child, of an entity with a ClothComponent"), ITEM,
        ),
    ) {
        override fun parse(args: OpArgs) = PresetArgs(target(args), args.enum("preset"))

        override fun run(session: EditorSession, args: PresetArgs): OpResult = when (val target = args.target) {
            is OnEntity -> onComponent(session, target.entity.resolve(session), args.preset)
            is InItem -> onItem(session, target.file.resolve(session), args.preset)
        }
    }

    private val profileField by lazy {
        ComponentValues.fields(ClothComponent::class.java).first { it.name == "profile" }
    }

    private fun onComponent(session: EditorSession, go: GameObject, preset: ClothPreset): OpResult {
        val cloth = go.getComponent<ClothComponent>()
            ?: throw OpFailure("'${go.name}' has no ClothComponent; for a worn item, give its file as 'item'")
        val wanted = ClothComponent(preset.profile())
        val change = Change(ComponentValues.capture(cloth, profileField), ComponentValues.capture(wanted, profileField))
        if (change.before == change.after) return edited(false)
        session.execute(EditComponentFieldsCommand(cloth, mapOf(profileField to change)))
        ComponentValues.sceneOf(cloth)?.isDirty = true
        return edited(true)
    }

    private fun onItem(session: EditorSession, file: File, preset: ClothPreset): OpResult {
        val item = ClothSources.readItem(file)
        val equip = item.equip ?: throw OpFailure("'${item.id}' cannot be equipped, so it has no cloth")
        if (!equip.skinned) throw OpFailure("'${item.id}' is not skinned: only a skinned item can be cloth")
        val profile = preset.profile()
        if (equip.cloth == profile) return edited(false)
        val text = engineJson.encodeToString(ItemDef.serializer(), item.copy(equip = equip.copy(cloth = profile)))
        session.execute(SaveConfigFileCommand(file, text + "\n"))
        return edited(true)
    }

    val inspect = object : Operation<Target>(
        "cloth.inspect",
        "Builds the cloth of an entity's ClothComponent, of the items a character wears, or of an item file (on the " +
            "garment's own skeleton, so its collider bones are not checked), and reports particles, pinned bones, " +
            "constraints, palette bones against the phones' limit, and problems such as no vertices below the cut",
        OpKind.QUERY,
        listOf(SCENE, ENTITY, SLOT, ITEM),
    ) {
        override fun parse(args: OpArgs) = target(args, args.optString("slot"))

        override fun run(session: EditorSession, args: Target): OpResult = when (args) {
            is InItem -> {
                val item = ClothSources.readItem(args.file.resolve(session))
                val equip = item.equip ?: throw OpFailure("'${item.id}' cannot be equipped, so it has no cloth")
                val garment = ClothSources.garmentOf(session, equip)
                result(listOf(ClothReports.alone(item.id, equip, garment)))
            }
            is OnEntity -> {
                val items = ClothSources.itemsOf(session)
                result(ClothSources.reports(session, args.entity.resolve(session), args.slot, items))
            }
        }
    }

    val rebuild = object : Operation<OnEntity>(
        "cloth.rebuild",
        "Rebuilds the cloth of an entity's ClothComponent (rest lengths from its scale now) or puts the cloth items " +
            "a character wears on again from their files, then reports as cloth.inspect does. Only the running " +
            "editor shows clothes in its scene; elsewhere 'rebuilt' is false and the report is the check",
        OpKind.QUERY,
        listOf(OpTargets.SCENE, OpTargets.ENTITY, SLOT),
    ) {
        override fun parse(args: OpArgs) = OnEntity(OpTargets.entityRef(args), args.optString("slot"))

        override fun run(session: EditorSession, args: OnEntity): OpResult {
            val go = args.entity.resolve(session)
            val items = ClothSources.itemsOf(session)
            val worn = if (ClothSources.hasOwnCloth(go, args.slot)) null else ClothSources.worn(go, args.slot, items)
            val shown = generateSequence(go) { it.parent }.last() === session.engine.sceneManager.currentScene
            val rebuilt = when {
                !shown -> false
                worn == null -> rebuildComponent(session, go)
                else -> rebuildWorn(session, go, worn.map { it.slot }, items)
            }
            return result(ClothSources.reports(session, go, args.slot, items), rebuilt)
        }
    }

    private fun rebuildComponent(session: EditorSession, go: GameObject): Boolean {
        val system = session.engine.systemManager.getSystem<ClothSystem>()
        val cloth = go.getComponent<ClothComponent>()
        if (system == null || cloth == null) return false
        system.rebuild(cloth)
        return true
    }

    private fun rebuildWorn(
        session: EditorSession,
        wearer: GameObject,
        slots: List<String>,
        items: ItemDatabase,
    ): Boolean {
        val appearance = session.engine.systemManager.getSystem<AppearanceSystem>() ?: return false
        session.engine.items.clear()
        items.all.forEach(session.engine.items::register)
        slots.forEach { slot ->
            val simulated = ClothSources.garmentCloth(wearer, slot)?.simulateInEditor == true
            appearance.rebuild(wearer, slot)
            ClothSources.garmentCloth(wearer, slot)?.simulateInEditor = simulated
        }
        return true
    }

    private fun result(reports: List<ClothReport>, rebuilt: Boolean? = null): OpResult = OpResult.Ok(
        buildJsonObject {
            rebuilt?.let { put("rebuilt", it) }
            putJsonArray("cloths") { reports.forEach { add(it.toJson()) } }
        },
    )

    val all: List<Operation<*>> = listOf(applyPreset, inspect, rebuild)
}
