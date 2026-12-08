package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.ClothingMeshes
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.ecs.systems.BoneAttachmentSystem
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import org.joml.Vector3f
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import java.io.File
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions

/** Engine-level wiring every host gets (ECS-18), kept out of [Engine] so it can be tested without a GL context. */
object EngineWiring {

    /**
     * The Frame rate row (GUI-17) for every host, so editor Play shows the same pause menu as the exported game
     * (GUI-12). The limiter here is never paced: the editor keeps its own frame loop. `GameMain` registers the option
     * again with its real limiter, which replaces this one (same id).
     */
    fun registerFrameRate(options: GameOptions) {
        options.register(FrameRateOption.option(FrameLimiter(), projectFps = 0))
    }

    /** Water reactions (PHY-16 `WaterEntered`) for every game: the player's water response (GPL-32, GPL-40d). */
    fun connectWater(respawns: RespawnSystem, eventSystem: EventSystem): RespawnSystem =
        respawns.also { it.listenTo(eventSystem) }

    /**
     * Breakable props for every game (PHY-29, ECS-40): impacts from [physicsSystem]'s contacts and explosions found
     * through its queries damage [com.pafoid.skate.engine.ecs.components.DestructibleComponent]s. [prefabs] makes a
     * SWAP prop's broken version from its `brokenPrefab` path; [warn] reports a missing one once. SHATTER props break
     * into their `.skfracture` pieces ([fractures]) through [debris] (ECS-41), with [models] for a fractured model the
     * prop doesn't render itself.
     */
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

    /**
     * The pieces of shattered props (PHY-51, ECS-41): culled past the debris distance from [cameraPosition] (written
     * into one reused vector), with the live budget of the graphics quality ([DebrisSettings]).
     */
    fun debris(cameraPosition: (Vector3f) -> Vector3f?): DebrisSystem {
        val camera = Vector3f()
        return DebrisSettings.attach(DebrisSystem(cameraPosition = { cameraPosition(camera) }))
    }

    /**
     * Attacks for every game (GPL-28): [AttackRequest][com.pafoid.skate.engine.events.AttackRequest]s and attack
     * components resolved through [physicsSystem]'s scene queries; the combat action preset (G, H, V).
     */
    fun combat(eventSystem: EventSystem, physicsSystem: PhysicsSystem): CombatSystem {
        Combat.register()
        return CombatSystem(eventSystem) { physicsSystem.queries }
    }

    /**
     * Skinned clothes whose joints were remapped onto a wearer (GPL-28, GPL-24f) are uploaded again with [vao], the
     * same arrays with the new joints, and deleted when taken off.
     */
    fun clothingMeshes(vao: VAOLoader): ClothingMeshes = object : ClothingMeshes {
        override fun upload(part: MeshPart): MeshPart = vao.loadToVAO(
            part.vertices, part.texCoords, part.normals, part.indices, part.vertices, part.tangents, part.colors,
            part.texCoords1, part.joints, part.weights, part.material, part.inverseBindMatrices,
        ).also { it.name = part.name }

        override fun delete(part: MeshPart) = vao.deleteVAO(part.vaoId)
    }

    /** The interact action preset (F, D-pad up) for every game, applied with the other presets (GPL-27, ECS-20). */
    fun registerInteraction() {
        ActionPresets.register(Interaction.PRESET, Interaction::bindDefaults)
    }

    /**
     * Items, equipment, appearance, bone attachments, health and interaction for every game (ECS-20, GPL-27), all
     * sharing [items]. The database reloads from [ItemSets], the project's item folder and, in an exported game, the
     * [packedItems] on each scene init.
     * `Equip:*` children are runtime-only, so they are never saved (AppearanceSystem, design Q3).
     */
    fun itemSystems(
        eventSystem: EventSystem,
        items: ItemDatabase,
        loadModel: (String) -> `3dModel`?,
        projectRoot: () -> File?,
        interactPressed: (GameObject) -> Boolean,
        packedItems: () -> List<String> = { emptyList() },
        loadTexture: (String) -> Texture? = { null },
        clothing: ClothingMeshes = ClothingMeshes.CPU_ONLY,
    ): List<System> = listOf(
        InventorySystem(eventSystem, items, slotsOf = SkeletonConfigs::slotsOf, reload = { ItemSets.load(it, projectRoot(), packed = packedItems()) }),
        AppearanceSystem(eventSystem, items, loadTexture, clothing, loadModel = loadModel),
        BoneAttachmentSystem(),
        HealthSystem(eventSystem, items),
        InteractionSystem(eventSystem, pressed = interactPressed),
    )
}
