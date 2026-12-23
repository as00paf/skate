package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.PlaneClothDriver
import org.joml.Matrix4f
import java.io.File

internal object ClothSources {
    fun readItem(file: File): ItemDef {
        if (!file.isFile) throw OpFailure("File not found: ${file.path}")
        return runCatching { engineJson.decodeFromString(ItemDef.serializer(), file.readText()) }
            .getOrElse { throw OpFailure("${file.name} is not an item file: ${it.message}") }
    }

    fun garmentCloth(wearer: GameObject, slot: String): ClothComponent? =
        wearer.children.firstOrNull { it.name == APPEARANCE_PREFIX + slot }?.getComponent<ClothComponent>()

    fun itemsOf(session: EditorSession) = itemsIn(session.projectFile.parentFile)

    fun itemsIn(projectRoot: File?): ItemDatabase = ItemDatabase().also { ItemSets.load(it, projectRoot) }

    class Worn(val slot: String, val itemId: String, val equip: EquipDef)

    fun reports(
        session: EditorSession,
        go: GameObject,
        slot: String?,
        items: ItemDatabase,
    ): List<ClothReport> {
        val cloth = go.getComponent<ClothComponent>()
        if (cloth != null && hasOwnCloth(go, slot)) return listOf(plain(go, cloth))
        val worn = worn(go, slot, items)
        val wearer = skeletonOf(session, go)
        return worn.map {
            ClothReports.garment(it.itemId, it.equip, garmentOf(session, it.equip), wearer).copy(slot = it.slot)
        }
    }

    fun hasOwnCloth(go: GameObject, slot: String?) = slot == null && go.getComponent<ClothComponent>() != null

    fun worn(go: GameObject, slot: String?, items: ItemDatabase): List<Worn> {
        val worn = go.getComponent<EquipmentComponent>()?.equipped.orEmpty()
            .filterKeys { slot == null || it == slot }
            .mapNotNull { (id, stack) -> items[stack.itemId]?.equip?.let { Worn(id, stack.itemId, it) } }
            .filter { slot != null || it.equip.cloth != null }
        if (worn.isNotEmpty()) return worn
        if (slot != null) throw OpFailure("'${go.name}' wears no item in '$slot'")
        throw OpFailure("'${go.name}' has no ClothComponent and wears no cloth item")
    }

    private fun plain(go: GameObject, cloth: ClothComponent): ClothReport {
        val world = go.getComponent<Transform>()?.worldMatrix ?: Matrix4f()
        return ClothReports.of(go.name, PlaneClothDriver(cloth.width, cloth.height, cloth.profile, world).topology)
    }

    private fun skeletonOf(session: EditorSession, go: GameObject): Skeleton? {
        val model = go.getComponent<RenderComponent>()?.model
        return go.getComponent<SkeletonComponent>()?.pose?.skeleton ?: model?.skeleton ?: model?.path?.let {
            GarmentMesh.readOrNull(File(session.engine.assetsManager.paths.localPath(it)))?.skeleton
        }
    }

    fun garmentOf(session: EditorSession, equip: EquipDef): GarmentMesh? {
        val assets = session.engine.assetsManager
        val loaded = assets.getModel(equip.model)?.takeIf { it.mesh.isNotEmpty() }
        val skeleton = loaded?.skeleton
        if (loaded != null && skeleton != null) return GarmentMesh(loaded.mesh, skeleton)
        return GarmentMesh.readOrNull(File(assets.paths.localPath(equip.model)))
    }
}
