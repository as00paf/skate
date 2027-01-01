package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothShape
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

object ShowcaseCloth {
    const val FLAG_POLE = "[Nature] Flag (cloth: Cycle wind)"
    const val CAPED_FIGURE = "[Nature] Caped figure (cloth: Cycle wind)"

    const val BANNER = "[Nature] Banner (cloth: Cycle wind)"

    const val FLAG_ITEM = "showcase.flag"
    const val CAPE_ITEM = "showcase.cape"
    const val JACKET_ITEM = "showcase.jacket"
    const val FLAG_SLOT = "FLAG"
    const val CAPE_SLOT = "TORSO"

    const val FLAG_MODEL = "ShowcaseFlag.glb"
    const val POLE_MODEL = "ShowcaseFlagPole.glb"
    const val CAPE_MODEL = "ShowcaseCape.glb"
    const val JACKET_MODEL = "ShowcaseJacket.glb"
    val MODEL_FILES = listOf(FLAG_MODEL, POLE_MODEL, CAPE_MODEL, JACKET_MODEL)

    private val SLEEVED_PARTS = listOf("upper_arm_left", "upper_arm_right")

    const val FLAG_X = 7.8f
    const val FLAG_Z = 0.5f
    const val FIGURE_X = 1f
    const val FIGURE_Z = 5.6f
    const val BANNER_X = 4.5f
    const val BANNER_Z = 5.6f
    const val FACING_THE_WIND = 225f
    private const val POLE_UPRIGHT = 90f
    private const val SIMULATE_DISTANCE = 60f
    private const val BANNER_WIDTH = 1.2f
    private const val BANNER_HEIGHT = 1.6f
    private const val FRAME_HEIGHT = 2.5f
    private const val FRAME_HALF_WIDTH = 0.75f
    private const val BEAM = 0.03f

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
        ItemDef(
            id = JACKET_ITEM,
            nameKey = "showcase.item.jacket",
            tags = setOf("torso", "cosmetic"),
            equip = EquipDef(
                CAPE_SLOT, modelPath(JACKET_MODEL), skinned = true, hidesParts = SLEEVED_PARTS,
                cloth = ClothPreset.JACKET.profile(),
            ),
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

    fun banner(at: Vector3f): GameObject {
        val profile = ClothPreset.FLAG.profile().apply { simulateDistance = SIMULATE_DISTANCE }
        val fabric = Material(baseColor = Vector4f(0.12f, 0.25f, 0.6f, 1f), roughnessFactor = 0.9f)
        val banner = GameObject(BANNER)
            .addComponent(Transform(Vector3f(at).add(0f, FRAME_HEIGHT, 0f)))
            .addComponent(RenderComponent(material = fabric))
            .addComponent(ClothComponent(profile, BANNER_WIDTH, BANNER_HEIGHT))
        banner.addChild(beam("[Nature] Banner bar", Vector3f(), Vector3f(FRAME_HALF_WIDTH, BEAM, BEAM)))
        listOf("left" to -FRAME_HALF_WIDTH, "right" to FRAME_HALF_WIDTH).forEach { (side, x) ->
            val half = FRAME_HEIGHT / 2f
            banner.addChild(beam("[Nature] Banner post $side", Vector3f(x, -half, 0f), Vector3f(BEAM, half, BEAM)))
        }
        return banner
    }

    private fun beam(name: String, at: Vector3f, half: Vector3f): GameObject {
        val wood = Material(baseColor = Vector4f(0.45f, 0.3f, 0.18f, 1f), roughnessFactor = 0.8f)
        return GameObject(name).addComponent(Transform(at, half))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), wood))
    }

    fun capedFigure(prefabs: PrefabsGenerator, at: Vector3f): GameObject =
        prefabs.spawnAnimatedCharacter(CAPED_FIGURE, at, EngineDefaults.Animations.IDLE_0).apply {
            getComponent<Transform>()?.rotation?.y = FACING_THE_WIND
            addComponent(EquipmentComponent(linkedMapOf(CAPE_SLOT to ItemStack(CAPE_ITEM, 1))))
        }
}
