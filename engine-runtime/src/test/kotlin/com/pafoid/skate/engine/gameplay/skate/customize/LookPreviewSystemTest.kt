package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f

class LookPreviewSystemTest {
    private val events = EventSystem(LoggerService().apply { consoleSink = { _, _ -> } })
    private val cameras = CameraManager(events)
    private var open = false
    private var look = SkateLook.DEFAULT
    private val customization = SkateCustomizationSystem(events, BoardLookMeshes.CPU_ONLY) { look }
    private val system = LookPreviewSystem(cameras) { open }
    private val boardModel = `3dModel`("engine:Models/skateboard.obj", listOf(MeshPart(name = "skateboard")))
    private val follow = CameraComponent(isDefault = true)

    private fun level(player: Boolean = true) = Scene("MainScene").apply {
        isRunning = true
        addChild(GameObject("Camera").addComponent(Transform(Vector3f(0f, 2f, -4f))).addComponent(follow))
        val skater = GameObject("Skater").addComponent(Transform()).addComponent(SkateStateComponent())
            .addComponent(MountRiderComponent(mountTargetName = "Skateboard"))
        if (player) skater.addComponent(PlayerController())
        addChild(skater)
        val board = GameObject("Skateboard").addComponent(Transform())
        board.addChild(GameObject("Model").addComponent(Transform()).addComponent(RenderComponent(boardModel)))
        addChild(board)
    }

    private fun start(scene: Scene) = listOf(cameras, customization, system).forEach { it.init(scene) }

    private fun frame() {
        customization.update(DT)
        system.update(DT)
    }

    private fun Scene.shownBoard(): RenderComponent? =
        findFirstByName(LookPreviewSystem.BOARD)?.getComponent<RenderComponent>()

    @Test
    fun opening_ActivatesItsOwnCamera_AlsoWhilePaused_AndClosingGivesTheOldOneBack() {
        val scene = level().also { it.isPaused = true }
        start(scene)
        val before = cameras.transform
        open = true
        frame()
        assertSame(system.camera, cameras.camera)
        assertNotSame(follow, cameras.camera)
        assertTrue(cameras.transform.worldMatrix.getTranslation(Vector3f()).z > 2f)
        assertTrue(system.runsWhilePaused)

        open = false
        frame()
        assertSame(follow, cameras.camera)
        assertSame(before, cameras.transform)
        assertEquals(Vector3f(0f, 2f, -4f), before.translation)
        assertNull(scene.shownBoard())
    }

    @Test
    fun theShownBoard_FollowsThePlayersColours() {
        val scene = level()
        start(scene)
        open = true
        frame()
        assertSame(boardModel, scene.shownBoard()?.model)
        look = SkateLook(board = mapOf(SkateboardShape.Part.ART to Vector3f(0f, 0f, 1f)))
        frame()
        val art = BoardLookMaterials.nameOf(SkateboardShape.Part.ART)
        val shown = requireNotNull(scene.shownBoard()?.materialOverrides?.get(art)) { "the art is not recoloured" }
        assertEquals(1f, shown.baseColor.z, 1e-3f)
        look = SkateLook.DEFAULT
        frame()
        assertSame(boardModel, scene.shownBoard()?.model)
    }

    @Test
    fun aCameraActivatedMeanwhile_IsKept() {
        start(level())
        open = true
        frame()
        val cutscene = CameraComponent()
        cameras.camera = cutscene
        open = false
        frame()
        assertSame(cutscene, cameras.camera)
    }

    @Test
    fun stoppingPlayOrLoadingAScene_EndsThePreview() {
        val scene = level()
        start(scene)
        open = true
        frame()
        scene.isRunning = false
        frame()
        assertSame(follow, cameras.camera)

        scene.isRunning = true
        frame()
        system.init(level())
        assertSame(follow, cameras.camera)
        assertNull(scene.shownBoard())
    }

    @Test
    fun aSceneWithoutAPlayerSkater_KeepsItsCamera() {
        start(level(player = false))
        open = true
        frame()
        assertSame(follow, cameras.camera)
    }
}
