package com.pafoid.skate.engine.render.clouds

import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.render.FrameBuffer

/** What the cloud passes draw over: [frameBuffer], or the window without [useFbo], seen by [cameraManager]. */
class CloudView(val frameBuffer: FrameBuffer, val cameraManager: CameraManager, val useFbo: Boolean = true)
