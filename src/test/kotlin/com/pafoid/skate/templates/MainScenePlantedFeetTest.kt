package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterSystemsChain
import com.pafoid.skate.engine.ecs.systems.FootIkSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.ik.FootIkLegs
import com.pafoid.skate.engine.gameplay.ik.LegIk
import com.pafoid.skate.engine.gameplay.ik.Sole
import com.pafoid.skate.engine.gameplay.ik.SolePoint
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class MainScenePlantedFeetTest {
    private val dir: File = kotlin.io.path.createTempDirectory("ani96").toFile()
    private val debug = mockk<DebugRenderer>(relaxed = true)
    private val world = NativeLibraryLoader().loadNativeLibrary().let { BulletPhysics3D(debug) }

    @AfterEach
    fun cleanup() {
        world.destroy()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun MainScene_SkaterOnFoot_HisPlantedFootDoesNotSlide() {
        val physics = PhysicsSystem(debug, physics3d = world)
        val running = listOf(GameObjectManager(), TransformSystem(), physics)
        val scene = DiskSceneRig(dir, RepoSkaterAssets().manager()).load(running = running)
        val skater = scene.children.single { it.name == "Skater" }
        val probe = GroundProbeSystem(physics.groundQueries).also { it.init(scene) }
        val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
        val chain = CharacterSystemsChain(cameras).init(scene)
        val shown = listOf(TransformSystem(), AnimationSystem(), FootIkSystem(physics.groundQueries))
        shown.forEach { it.init(scene) }
        scene.start()
        scene.isRunning = true
        val dt = 1f / 60f
        fun frames(n: Int): List<PlantedFeet.Seen> = (0 until n).map {
            physics.fixedUpdate(dt)
            physics.onFrame(dt, 1f)
            probe.fixedUpdate(dt)
            chain.update(dt)
            shown.forEach { it.update(dt) }
            physics.recordTransforms()
            val pose = skater.requireComponent<SkeletonComponent>().pose
            val parents = IkPass.parentsOf(pose.skeleton)
            val model = skater.requireComponent<Transform>().worldMatrix
            val soles = LegIk.humanoid().flatMap { leg ->
                val sole = Sole(pose.skeleton, FootIkLegs.resolve(leg, pose.skeleton).orFail())
                val points = List(sole.count) { SolePoint() }
                sole.place(parents, pose.localTransforms, model, points)
                points.map { it.at }
            }
            PlantedFeet.Seen(model.getTranslation(Vector3f()), soles)
        }
        val input = skater.requireComponent<InputStateComponent>()
        frames(30)
        for ((name, stick, count) in listOf(Triple("walk", 0.64f, 90), Triple("run", -1f, 50))) {
            input.moveDirection.set(0f, stick)
            frames(30)
            val seen = frames(count)
            val lowest = seen.minOf { frame -> frame.soles.minOf { it.y } }
            val slides = PlantedFeet.slides(seen, lowest)
            assertTrue(slides.size > count / 4, "$name: planted in ${slides.size} frames")
            assertTrue(slides.max() <= 0.15f, "$name: a planted foot slides by ${slides.max()} of the speed")
        }
    }
}
