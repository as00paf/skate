package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothShape
import org.joml.Vector3f
import java.io.File

object ShowcaseCloth {
    const val FLAG_POLE = "[Nature] Flag (cloth: Cycle wind)"
    const val CAPED_FIGURE = "[Nature] Caped figure (cloth: Cycle wind)"

    const val FLAG_ITEM = "showcase.flag"
    const val CAPE_ITEM = "showcase.cape"
    const val FLAG_SLOT = "FLAG"
    const val CAPE_SLOT = "TORSO"

    const val FLAG_MODEL = "ShowcaseFlag.glb"
    const val POLE_MODEL = "ShowcaseFlagPole.glb"
    const val CAPE_MODEL = "ShowcaseCape.glb"
    val MODEL_FILES = listOf(FLAG_MODEL, POLE_MODEL, CAPE_MODEL)

    const val FLAG_X = 7.8f
    const val FLAG_Z = 0.5f
    const val FIGURE_X = 1f
    const val FIGURE_Z = 5.6f
    const val FACING_THE_WIND = 225f
    private const val POLE_UPRIGHT = 90f
    private const val SIMULATE_DISTANCE = 60f

    fun items(): List<ItemDef> = listOf(
        ItemDef(
            id = FLAG_ITEM,
            nameKey = "showcase.item.flag",
            equip = EquipDef(FLAG_SLOT, modelPath(FLAG_MODEL), skinned = true, cloth = flagCloth()),
        ),
        ItemDef(
            id = CAPE_ITEM,
            nameKey = "showcase.item.cape",
            tags = setOf("torso", "cosmetic"),
            equip = EquipDef(CAPE_SLOT, modelPath(CAPE_MODEL), skinned = true, cloth = capeCloth()),
        ),
    )

    private fun flagCloth() = ClothProfile(
        rows = 8,
        columns = 5,
        shape = ClothShape.PLANE,
        freeBelowBone = "Pole",
        freeBelowOffset = -0.03f,
        blendBand = 0.05f,
        colliderBones = emptyList(),
        maxDistanceTop = 0f,
        maxDistanceBottom = 10f,
        inertiaScale = 1f,
        mass = 0.3f,
        simulateDistance = SIMULATE_DISTANCE,
    )

    private fun capeCloth() = ClothProfile(
        rows = 7,
        columns = 5,
        shape = ClothShape.PLANE,
        freeBelowBone = "Spine2",
        freeBelowOffset = 0.05f,
        colliderBones = listOf(
            "Hips", "Spine", "Spine1", "Spine2", "LeftUpLeg", "RightUpLeg", "LeftLeg", "RightLeg",
        ),
        maxDistanceTop = 0.02f,
        maxDistanceBottom = 2f,
        mass = 0.6f,
        simulateDistance = SIMULATE_DISTANCE,
    )

    private fun modelPath(file: String) = "Assets/${AssetFolder.MODELS.dirName}/$file"

    private fun itemPath(item: ItemDef) =
        "Assets/${AssetFolder.ITEMS.dirName}/${item.id}${ItemDatabase.EXTENSION}"

    val OWNED_FILES: List<String> = MODEL_FILES.map(::modelPath) + items().map(::itemPath)

    fun writeFiles(projectDir: File) {
        MODEL_FILES.forEach { name ->
            val resource = "/templates/showcase/models/$name"
            val source = checkNotNull(ShowcaseCloth::class.java.getResourceAsStream(resource)) { "Missing $resource" }
            val target = File(projectDir, modelPath(name)).also { it.parentFile.mkdirs() }
            source.use { input -> target.outputStream().use(input::copyTo) }
        }
        items().forEach { item ->
            File(projectDir, itemPath(item)).also { it.parentFile.mkdirs() }
                .writeText(engineJson.encodeToString(ItemDef.serializer(), item))
        }
    }

    fun flagPole(projectAssets: String, at: Vector3f): GameObject = GameObject(FLAG_POLE)
        .addComponent(Transform(at, rotation = Vector3f(0f, 0f, POLE_UPRIGHT)))
        .addComponent(RenderComponent(`3dModel`("$projectAssets${AssetFolder.MODELS.dirName}/$POLE_MODEL")))
        .addComponent(Animator())
        .addComponent(EquipmentComponent(linkedMapOf(FLAG_SLOT to ItemStack(FLAG_ITEM, 1))))

    fun capedFigure(prefabs: PrefabsGenerator, at: Vector3f): GameObject =
        prefabs.spawnAnimatedCharacter(CAPED_FIGURE, at, EngineDefaults.Animations.IDLE_0).apply {
            getComponent<Transform>()?.rotation?.y = FACING_THE_WIND
            addComponent(EquipmentComponent(linkedMapOf(CAPE_SLOT to ItemStack(CAPE_ITEM, 1))))
        }
}
