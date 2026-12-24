package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SceneCameraTest {
    @Test
    fun addDefault_AddsTheDefaultCameraLookingAtTheOrigin() {
        val scene = SceneCamera.addDefault(Scene("s"))

        val camera = scene.getAllComponents<CameraComponent>().single()
        assertTrue(camera.isDefault)
        assertEquals(SceneCamera.NAME, camera.gameObject.orFail().name)
        assertTrue(SceneCameraFixture.seesOrigin(scene))
    }

    @Test
    fun addDefault_KeepsACameraTheSceneAlreadyHas() {
        val own = CameraComponent(fov = 70f)
        val scene = Scene("s").apply { addChild(GameObject("Mine").addComponent(own).addComponent(Transform(Vector3f(0f, 0f, 5f)))) }

        SceneCamera.addDefault(scene)

        assertSame(own, scene.getAllComponents<CameraComponent>().single())
    }

    @Test
    fun NewScene_HasASunAndACameraThatSeesTheOrigin_AlsoOnceSaved(@TempDir dir: File) {
        val serializer = Serializer()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val manager = SceneManager(mockk<AssetsManager>(relaxed = true), EventSystem(logger), serializer, SystemManager(), logger)

        val scene = requireNotNull(manager.createNewScene("Level", dir.path)) { "the file is free" }

        assertNotNull(SceneSun.of(scene))
        assertTrue(SceneCameraFixture.seesOrigin(scene))
        val saved = serializer.decodeFile<Scene>(FileKind.SCENE, File(dir, "Level.scene").readText())
        assertEquals(listOf(SceneCamera.NAME), saved.getAllChildren().filter { it.getComponent<CameraComponent>() != null }.map { it.name })
    }
}
