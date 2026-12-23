package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.cloth.JacketModels
import com.pafoid.skate.engine.animation.replay.replayTracksWithPose
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.replay.ReplayRecorder
import com.pafoid.skate.engine.events.ItemEquipped
import com.pafoid.skate.engine.events.ItemUnequipped
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.render.renderer.SkinSource
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val DT = 1f / 60f
private const val SLOT = "TORSO"

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AppearanceClothTest {
    private val models = JacketModels()
    private val database = ItemDatabase().also { ItemSets.load(it, null) }
    private val jacketItem = checkNotNull(database[SkateItems.JACKET]) { "no jacket item" }

    private inner class Game(item: ItemDef = jacketItem) {
        val events = EventSystem()
        val live = ArrayList<MeshPart>()
        val meshes = object : ClothingMeshes {
            private var next = 100
            override fun upload(part: MeshPart) = part.copy(vaoId = next++).also { live += it }
            override fun delete(part: MeshPart) {
                assertTrue(live.removeIf { it.vaoId == part.vaoId }, "freed twice")
            }
        }
        val items = ItemDatabase().also { it.register(item) }
        val appearance = AppearanceSystem(events, items, meshes = meshes) { path ->
            models.jacket.takeIf { path == EngineDefaults.Models.SKATE_JACKET }
        }
        val transforms = TransformSystem()
        val cloths = ClothSystem()
        var scene = newScene()
        val skater get() = scene.children.single()

        init {
            load(scene)
        }

        fun newScene() = Scene("park").also { scene ->
            scene.isRunning = true
            scene.addComponent(EnvironmentComponent().apply { windSpeed = 0f })
            scene.addChild(
                GameObject("Skater").addComponent(Transform())
                    .addComponent(RenderComponent(`3dModel`("body.glb", emptyList())))
                    .addComponent(SkeletonComponent(SkeletonPose(models.james.copy())))
                    .addComponent(EquipmentComponent().also { it.equipped[SLOT] = ItemStack(jacketItem.id, 1) }),
            )
        }

        fun load(next: Scene) {
            scene = next
            listOf(appearance, transforms, cloths).forEach { it.init(next) }
            frames(1)
        }

        fun frames(count: Int, move: (Transform) -> Unit = {}) = repeat(count) {
            move(checkNotNull(skater.getComponent<Transform>()) { "no transform" })
            if (!scene.isPaused) {
                appearance.update(DT)
                scene.getComponent<EnvironmentComponent>()?.runtime?.step(DT, running = true, animateInEditor = false)
            }
            transforms.update(DT)
            cloths.update(DT)
        }

        fun takeOff() {
            val worn = checkNotNull(equipment().equipped.remove(SLOT)) { "nothing worn" }
            events.publish(ItemUnequipped(skater, SLOT, worn))
        }

        fun putOn() {
            val stack = ItemStack(jacketItem.id, 1)
            equipment().equipped[SLOT] = stack
            events.publish(ItemEquipped(skater, SLOT, stack))
        }

        private fun equipment() = checkNotNull(skater.getComponent<EquipmentComponent>()) { "no equipment" }

        fun garments() = skater.children.filter { it.name == APPEARANCE_PREFIX + SLOT }
        fun garment() = garments().single()
        fun cloth() = checkNotNull(garment().getComponent<ClothComponent>()) { "no cloth" }
        fun palette() = checkNotNull(garment().getComponent<SkeletonComponent>()) { "no skeleton" }

        fun hemOffset(): Float {
            val solver = checkNotNull(cloths.solverOf(cloth())) { "no solver" }
            val columns = cloth().profile.columns
            val first = solver.particleCount - columns
            val at = Vector3f()
            return (first until solver.particleCount).map { i ->
                cloth().positions[i * 3 + 2] - solver.target(i, at).z
            }.average().toFloat()
        }
    }

    @Test
    fun Jacket_GetsItsOwnClothSkeletonWithinTheGlEsLimit() {
        val game = Game()
        val garment = game.garment()
        val model = checkNotNull(garment.getComponent<RenderComponent>()?.model) { "no model" }
        assertTrue(garment.isRuntimeOnly)
        assertSame(game.palette(), SkinSource.skeletonOf(garment, model))
        assertSame(game.palette().pose.skeleton, model.skeleton)
        assertTrue(game.palette().pose.skeleton.boneCount <= 56, "${game.palette().pose.skeleton.boneCount} bones")
        assertEquals("Jacket", model.mesh.single().name)
        assertEquals(1, game.live.size)
        assertEquals(jacketItem.equip?.cloth, game.cloth().profile)
        assertNotSame(jacketItem.equip?.cloth, game.cloth().profile, "tuning one jacket leaves the item alone")
    }

    @Test
    fun Speed_BlowsTheHemBack_AndWindMovesItAtRest() {
        val game = Game()
        game.frames(120)
        val still = game.hemOffset()
        game.frames(120) { it.translation.z += 8f * DT }
        val riding = game.hemOffset()
        assertTrue(riding < still - 0.03f, "hem at $riding m riding +Z, $still m standing")

        val windy = Game()
        windy.scene.getComponent<EnvironmentComponent>()?.apply {
            windSpeed = 10f
            windDirection = 0f
        }
        val before = windy.cloth().positions.copyOf()
        windy.frames(60)
        val gust = windy.cloth().positions.copyOf()
        windy.frames(10)
        val later = windy.cloth().positions
        assertTrue(gust.indices.maxOf { abs(gust[it] - before[it]) } > 0.03f, "the wind moves the hem")
        assertTrue(gust.indices.maxOf { abs(gust[it] - later[it]) } > 0.001f, "and it keeps moving")
    }

    @Test
    fun TakingItOff_LeavesNoClothBehind() {
        val game = Game()
        val old = game.cloth()
        game.takeOff()
        game.frames(1)
        assertTrue(game.garments().isEmpty())
        assertTrue(game.skater.children.isEmpty())
        assertTrue(game.live.isEmpty(), "its meshes are freed")
        assertNull(game.cloths.solverOf(old))
    }

    @Test
    fun ChangingItWhilePaused_ReplacesTheRigAndPosesTheNewOneAtOnce() {
        val game = Game()
        game.frames(30) { it.translation.x += 0.1f }
        val old = game.cloth()
        game.scene.isPaused = true
        game.takeOff()
        game.frames(1)
        assertNull(game.cloths.solverOf(old), "the old cloth is gone while still paused")
        assertTrue(game.live.isEmpty())

        val body = checkNotNull(game.skater.getComponent<SkeletonComponent>()) { "no body" }
        body.matrixPalette.forEach { it.set(Matrix4f().rotateY(1f)) }
        game.putOn()
        game.frames(1)
        assertNotSame(old, game.cloth())
        assertEquals(1, game.garments().size)
        assertEquals(1, game.live.size)
        for (bone in game.palette().matrixPalette) {
            assertTrue(bone.equals(Matrix4f().rotateY(1f), 2e-3f), "a bone is off the frozen pose")
        }
        val held = game.cloth().positions.copyOf()
        game.frames(5)
        assertTrue(held.contentEquals(game.cloth().positions), "frozen while paused")

        game.scene.isPaused = false
        game.frames(5) { it.translation.x += 0.1f }
        assertTrue(game.cloth().simulating)
    }

    @Test
    fun ReloadingTheScene_FreesTheOldGarmentAndBuildsOneNewCloth() {
        val game = Game()
        val old = game.cloth()
        val oldMesh = game.live.single().vaoId
        game.load(game.newScene())
        assertNull(game.cloths.solverOf(old))
        assertNotNull(game.cloths.solverOf(game.cloth()))
        assertEquals(1, game.live.size)
        assertTrue(game.live.single().vaoId != oldMesh)

        val again = game.cloth()
        game.load(game.scene)
        assertEquals(1, game.garments().size, "loading the same scene again rebuilds the garment")
        assertNull(game.cloths.solverOf(again))
        assertEquals(1, game.live.size)
    }

    @Test
    fun InAReplay_TheClothFollowsTheReplayedSkater_AndHoldsWhileItStandsStill() {
        val game = Game()
        val recorder = ReplayRecorder(tracks = replayTracksWithPose()).also { it.init(game.scene) }
        val player = ReplayPlayer().also { it.init(game.scene) }
        repeat(60) {
            game.frames(1) { it.translation.z += 5f * DT }
            recorder.update(DT)
        }
        game.scene.isPaused = true
        val playback = recorder.playback()
        game.scene.replay = playback
        fun replay(count: Int) = repeat(count) {
            player.update(DT)
            game.transforms.update(DT)
            game.cloths.update(DT)
        }
        replay(30)
        val body = checkNotNull(game.skater.getComponent<Transform>()) { "no transform" }.worldMatrix.m32()
        assertTrue(body < 4f, "the skater is back at $body m")
        assertTrue(game.cloth().simulating)
        for (i in game.cloth().positions.indices step 3) {
            assertEquals(body, game.cloth().positions[i + 2], 0.4f, "the jacket is with the replayed skater")
        }
        playback.playing = false
        replay(1)
        val held = game.cloth().positions.copyOf()
        replay(5)
        assertTrue(held.contentEquals(game.cloth().positions))
    }

    @Test
    fun AProfileThatDoesNotFit_IsWornWithoutCloth() {
        val equip = checkNotNull(jacketItem.equip) { "not equippable" }
        val game = Game(jacketItem.copy(equip = equip.copy(cloth = ClothProfile(freeBelowBone = "Tail"))))
        assertNull(game.garment().getComponent<ClothComponent>())
        assertNull(game.garment().getComponent<SkeletonComponent>())
        val model = game.garment().getComponent<RenderComponent>()?.model
        assertSame(game.skater.getComponent<SkeletonComponent>(), SkinSource.skeletonOf(game.garment(), model))
        assertFalse(model?.mesh.isNullOrEmpty())
    }
}
