package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.BoneAttachmentSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.InteractionSystem
import com.pafoid.skate.engine.ecs.systems.InventorySystem
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.PlayerMotionSystem
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.FrameLimiter
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameOptions
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** ECS-18: engine-level wiring every host gets, without game-specific code. */
class EngineWiringTest {

    @Test
    fun FrameRate_EveryEngineShowsTheFrameRateRow() {
        val options = GameOptions()

        EngineWiring.registerFrameRate(options)

        val row = options.all.single()
        assertEquals(FrameRateOption.OPTION_ID, row.id)
        assertEquals(FrameRateOption.VALUES, row.values)
        // The editor's limiter is never paced; choosing any value must be harmless.
        FrameRateOption.VALUES.forEach(row.apply)
    }

    @Test
    fun FrameRate_GameMainRegistrationReplacesTheEditorRow() {
        val options = GameOptions()
        EngineWiring.registerFrameRate(options)
        val limiter = FrameLimiter()

        options.register(FrameRateOption.option(limiter, projectFps = 75))
        options.all.single().apply("120")

        assertEquals(1, options.all.size)
        assertEquals(120, limiter.targetFps)
    }

    @Test
    fun Water_ConnectedPlayerMotionHearsWaterEntered() {
        val events = EventSystem()
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val motion = spyk(PlayerMotionSystem(cameras))

        EngineWiring.connectWater(motion, events)
        val event = WaterEntered(GameObject("Pool"), GameObject("Player"))
        events.publish(event)

        verify(exactly = 1) { motion.onWaterEntered(event) }
    }

    private fun itemSystems(items: ItemDatabase, projectRoot: File? = null) = EngineWiring.itemSystems(
        EventSystem(), items, loadModel = { `3dModel`(it) }, projectRoot = { projectRoot }, interactPressed = { false },
    )

    @Test
    fun Items_EveryEngineGetsInventoryAppearanceAttachmentsHealthAndInteraction() {
        val items = ItemDatabase()

        val systems = itemSystems(items)

        assertEquals(
            listOf(InventorySystem::class, AppearanceSystem::class, BoneAttachmentSystem::class, HealthSystem::class, InteractionSystem::class),
            systems.map { it::class },
        )
        assertSame(items, (systems[0] as InventorySystem).items, "one database for every item system")
    }

    /** A character as a scene file stores it: what it wears, no `Equip:*` children. */
    private fun savedCharacter(): GameObject {
        val hips = Bone(0, "Hips", Matrix4f().translation(0f, 1f, 0f))
        val neck = Bone(1, "Neck", Matrix4f().translation(0f, 0.5f, 0f)).also(hips::addChild)
        Bone(2, "Head", Matrix4f().translation(0f, 0.1f, 0f)).also(neck::addChild)
        return GameObject("Hero")
            .addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(Skeleton(hips, 3))))
            .addComponent(InventoryComponent(4))
            .addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack("t.hat", 1))))
    }

    @Test
    fun Items_ProjectItemsLoadOnSceneInitAndEquippedItemsAreNeverSaved(@TempDir project: File) {
        File(project, "Assets/Items").mkdirs()
        File(project, "Assets/Items/hat.item.json").writeText("""{ "id": "t.hat", "equip": { "slot": "HEAD", "model": "hat.obj" } }""")
        val items = ItemDatabase()
        val systems = itemSystems(items, project)
        val hero = savedCharacter()
        val scene = Scene("s").apply { addChild(hero) }

        systems.forEach { it.init(scene) }
        systems.forEach { it.update(0.016f) }

        assertEquals("hat.obj", items["t.hat"]!!.equip!!.model, "the item database reloads from the project on scene init")
        val shown = hero.children.single { it.name == AppearanceSystem.PREFIX + "HEAD" }
        assertTrue(shown.isRuntimeOnly)
        val serializer = Serializer()
        val saved = serializer.decode<GameObject>(serializer.encode(hero))
        assertTrue(saved.children.none { it.name.startsWith(AppearanceSystem.PREFIX) }, "equipped items are never saved")
        assertEquals("t.hat", saved.getComponent<EquipmentComponent>()!!.equipped["HEAD"]!!.itemId, "what is worn is saved")
    }
}
