package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.followTarget
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.PauseMenuSystem

private const val PROBE_RADIUS = 0.2f

/**
 * While [isOpen] (the Customize screen), films the player's skater from the front with a camera of its own and stands
 * a copy of its board next to it, underside toward the camera, so the face and the deck art can be seen. Both exist
 * only during the preview. The camera that was active comes back when it ends, with its settings and pose untouched;
 * a camera someone else activated meanwhile stays.
 */
class LookPreviewSystem(
    private val cameras: CameraManager,
    private val probe: CameraProbe? = null,
    private val isOpen: () -> Boolean,
) : System() {

    override val phase = SystemPhase.LATE_UPDATE
    override val runsAfter = listOf(PauseMenuSystem::class, FollowCameraSystem::class)
    override val runsBefore = listOf(TransformSystem::class)
    override val runsWhilePaused: Boolean get() = true
    override val runsInEditMode: Boolean get() = true

    private class Preview(
        val previous: CameraComponent,
        val previousTransform: Transform,
        val camera: CameraComponent,
        val transform: Transform,
        val board: GameObject,
    )

    private val skaters = query(PlayerController::class, SkateStateComponent::class)
    private var preview: Preview? = null

    /** The camera filming the preview; null while it is closed. */
    val camera: CameraComponent? get() = preview?.camera

    override fun init(scene: Scene) {
        close()
        super.init(scene)
    }

    override fun update(dt: Float) {
        val skater = skaters.entities.firstOrNull()?.takeIf { scene.isRunning && isOpen() } ?: return close()
        val tuning = skater.getComponent<SkateStateComponent>()?.lookPreview ?: return close()
        film(preview ?: open(), skater, tuning)
    }

    override fun destroy() {
        close()
        super.destroy()
    }

    private fun open(): Preview {
        val board = GameObject(BOARD).apply { isRuntimeOnly = true }
            .addComponent(Transform())
            .addComponent(RenderComponent())
        scene.addChild(board)
        val opened = Preview(cameras.camera, cameras.transform, CameraComponent(), Transform(), board)
        cameras.camera = opened.camera
        cameras.transform = opened.transform
        preview = opened
        return opened
    }

    private fun close() {
        val closed = preview ?: return
        preview = null
        closed.board.parent?.removeChild(closed.board)
        closed.board.destroy()
        if (cameras.camera !== closed.camera) return
        cameras.camera = closed.previous
        cameras.transform = closed.previousTransform
    }

    private fun film(preview: Preview, skater: GameObject, tuning: LookPreviewTuning) {
        val pose = followTarget(skater)
        val own = CharacterBodies.of(skater)
        val shot = LookPreviewShot.of(tuning, pose.position, pose.yaw, preview.camera.aspectRatio) { from, to ->
            probe?.cast(from, to, PROBE_RADIUS, own) ?: 1f
        }
        preview.camera.fov = tuning.fov
        preview.transform.translation.set(shot.eye)
        preview.transform.lookAt(shot.lookAt)
        preview.transform.worldMatrix.translationRotate(shot.eye, preview.transform.orientation)
        val transform = preview.board.getComponent<Transform>() ?: return
        transform.translation.set(shot.board)
        transform.setOrientation(shot.boardRotation)
        showBoard(preview.board, scene.boardOf(skater)?.let(::drawnBoard))
    }

    private fun showBoard(copy: GameObject, drawn: RenderComponent?) {
        val render = copy.getComponent<RenderComponent>() ?: return
        render.enabled = drawn != null
        if (drawn == null) return
        if (render.model !== drawn.model) render.model = drawn.model
        render.material = drawn.material
        if (render.materialOverrides != drawn.materialOverrides) {
            render.materialOverrides.clear()
            render.materialOverrides += drawn.materialOverrides
        }
    }

    companion object {
        /** The runtime-only object that shows the board during the preview; never saved. */
        const val BOARD = "Board Preview"
    }
}
