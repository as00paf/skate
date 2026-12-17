package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import org.joml.Vector4f
import kotlin.math.abs

/** Camera checks shared by the scene tests of the engine and of the templates. */
object SceneCameraFixture {
    /** True when the scene's active camera has the world origin inside its view frustum. */
    fun seesOrigin(scene: Scene): Boolean {
        TransformSystem().apply { init(scene); update(0f) }
        val cameras = CameraManager(EventSystem()).apply { init(scene); update(0f) }
        val clip = Vector4f(0f, 0f, 0f, 1f).mul(cameras.camera.view).mul(cameras.camera.projection)
        if (clip.w <= 0f) return false
        return abs(clip.x / clip.w) < 1f && abs(clip.y / clip.w) < 1f && abs(clip.z / clip.w) < 1f
    }
}
