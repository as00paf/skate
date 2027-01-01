package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.BoneAttachmentSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.ClothingMeshes
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.ecs.systems.FlashSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.LookFrom
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.StatsSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.weapons.ImpactSurface
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.engine.ui.ScreenOverlaySystem
import org.joml.Vector3f
import java.io.File

/** Kept out of [Engine] so it can be tested without a GL context. */
object EngineWiring {

    /**
     * The limiter here is never paced: the editor keeps its own frame loop. `GameMain` registers the option again with
     * its real limiter, which replaces this one (same id).
     */
    fun registerFrameRate(options: GameOptions) {
        options.register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
    }

    fun connectWater(respawns: RespawnSystem, eventSystem: EventSystem): RespawnSystem =
        respawns.also { it.listenTo(eventSystem) }

    fun destruction(
        eventSystem: EventSystem,
        physicsSystem: PhysicsSystem,
        prefabs: (String) -> GameObject?,
        warn: (String) -> Unit,
        debris: DebrisSystem? = null,
        models: (String) -> `3dModel`? = { null },
        fractures: (String) -> FractureData? = { FractureAssets.get(it) },
    ): DestructionSystem = DestructionSystem(
        eventSystem, prefabs, warn, queries = { physicsSystem.queries }, debris = debris, fractures = fractures, models = models,
    )

    fun debris(cameraPosition: (Vector3f) -> Vector3f?): DebrisSystem {
        val camera = Vector3f()
        return DebrisSettings.attach(DebrisSystem(cameraPosition = { cameraPosition(camera) }))
    }

    fun combat(eventSystem: EventSystem, physicsSystem: PhysicsSystem): CombatSystem {
        Combat.register()
        return CombatSystem(eventSystem) { physicsSystem.queries }
    }

    fun impactSurface(physicsSystem: PhysicsSystem): ImpactSurface = ImpactSurface { hit ->
        synchronized(physicsSystem.surfaceQueries) { physicsSystem.surfaceQueries.surfaceOf(hit).id }
    }

    fun flashes(
        eventSystem: EventSystem,
        physicsSystem: PhysicsSystem,
        cameraManager: CameraManager,
        overlay: () -> ScreenOverlaySystem?,
    ): FlashSystem = FlashSystem(
        eventSystem,
        queries = { physicsSystem.queries },
        view = {
            val world = cameraManager.camera.inverseView
            LookFrom(world.getTranslation(Vector3f()), world.transformDirection(Vector3f(0f, 0f, -1f)).normalize())
        },
        whiteOut = { strength, seconds -> overlay()?.whiteOut(strength, seconds) },
    )

    fun clothingMeshes(vao: VAOLoader): ClothingMeshes = object : ClothingMeshes {
        override fun upload(part: MeshPart): MeshPart = vao.loadToVAO(
            part.vertices, part.texCoords, part.normals, part.indices, part.vertices, part.tangents, part.colors,
            part.texCoords1, part.joints, part.weights, part.material, part.inverseBindMatrices,
        ).also { it.name = part.name }

        override fun delete(part: MeshPart) = vao.deleteVAO(part.vaoId)
    }

    fun registerInteraction() {
        ActionPresets.register(Interaction.PRESET, Interaction::bindDefaults)
    }

    /** `Equip:*` children are runtime-only, so they are never saved. */
    @Suppress("LongParameterList")
    fun itemSystems(
        eventSystem: EventSystem,
        items: ItemDatabase,
        loadModel: (String) -> `3dModel`?,
        projectRoot: () -> File?,
        interactPressed: (GameObject) -> Boolean,
        packedItems: () -> List<String> = { emptyList() },
        loadTexture: (String) -> Texture? = { null },
        clothing: ClothingMeshes = ClothingMeshes.CPU_ONLY,
        warn: (String) -> Unit = {},
    ): List<System> = listOf(
        InventorySystem(eventSystem, items, slotsOf = SkeletonConfigs::slotsOf, reload = { ItemSets.load(it, projectRoot(), packed = packedItems()) }),
        AppearanceSystem(eventSystem, items, loadTexture, clothing, loadModel = loadModel),
        BoneAttachmentSystem(warn),
        HealthSystem(eventSystem, items),
        StatsSystem(eventSystem),
        InteractionSystem(eventSystem, pressed = interactPressed),
    )
}
