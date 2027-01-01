package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.appearance.ResolvedSkeleton
import com.pafoid.skate.engine.gameplay.appearance.SkeletonConfigs
import com.pafoid.skate.engine.gameplay.appearance.SocketMath
import com.pafoid.skate.engine.getComponent
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * After animation and before world matrices are built, so `TransformSystem` composes it with the character's. Runs
 * while paused and in edit mode, so accessories stay on the head in the editor too. In Play, a socket name the
 * skeleton does not have is reported to [warn] once.
 */
class BoneAttachmentSystem(private val warn: (String) -> Unit = {}) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsBefore = listOf(TransformSystem::class)
    override val runsWhilePaused get() = true

    private val attachments = query(BoneAttachment::class, Transform::class)
    private val warned = HashSet<String>()

    override fun init(scene: Scene) {
        super.init(scene)
        warned.clear()
    }

    override fun update(dt: Float) {
        attachments.forEach { go -> placeOnBone(go) { skeleton -> if (scene.isRunning) warnOf(go, skeleton) } }
    }

    private fun warnOf(go: GameObject, skeleton: ResolvedSkeleton) {
        val socket = go.getComponent<BoneAttachment>()?.socket
        val names = skeleton.config.sockets.map { it.name }.filter { skeleton.boneOf(it) != null }
        val message = "BoneAttachment on '${go.name}': the skeleton of '${go.parent?.name}' has no socket '$socket', " +
            "so it follows no bone. Sockets: ${names.joinToString().ifEmpty { "none" }}"
        if (warned.add(message)) warn(message)
    }
}

/** Moves [go] to the socket of its [BoneAttachment]; false when its parent has no such bone. */
internal fun placeOnBone(go: GameObject, onUnknownSocket: (ResolvedSkeleton) -> Unit = {}): Boolean {
    val attachment = go.getComponent<BoneAttachment>()
    val character = go.parent
    val pose = character?.getComponent<SkeletonComponent>()?.pose
    if (attachment == null || pose == null) return false
    val resolved = SkeletonConfigs.resolve(SkeletonConfigs.configOf(character), pose.skeleton)
    val socket = resolved.config.socket(attachment.socket)
    val bone = socket?.let { resolved.boneOf(it.name) }
    if (socket == null || bone == null) onUnknownSocket(resolved)
    val transform = go.getComponent<Transform>()
    val global = bone?.let(pose.globalTransforms::getOrNull)
    val placed = if (socket == null || global == null) {
        null
    } else {
        SocketMath.attachment(global, socket, attachment.offset, attachment.rotationDeg, attachment.scale)
    }
    if (placed != null) transform?.setLocal(placed)
    return placed != null
}

private fun Transform.setLocal(matrix: Matrix4f) {
    val rotation = Quaternionf()
    SocketMath.decompose(matrix, translation, rotation, scale)
    setOrientation(rotation)
}
