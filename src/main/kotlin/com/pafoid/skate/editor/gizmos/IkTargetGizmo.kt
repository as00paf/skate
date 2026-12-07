package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.animation.ik.IkChains
import com.pafoid.skate.engine.animation.ik.ResolvedChain
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.utils.Ray
import org.joml.Quaternionf
import org.joml.Vector3f

private val SELECTED_COLOR = Vector3f(1f, 1f, 1f)
private val AXIS_COLORS = listOf(Vector3f(1f, 0.2f, 0.2f), Vector3f(0.2f, 1f, 0.2f), Vector3f(0.3f, 0.5f, 1f))
private val AXES = listOf(Vector3f(1f, 0f, 0f), Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f))

/**
 * IK target gizmos (ANI-28 §5), in edit mode: every [IkTarget] draws as a sphere in its colour with an orientation
 * tripod (X red, Y green, Z blue), and can be picked by clicking it. A selected target turns white, and the chains it
 * drives are highlighted: their bones, and a line from the end bone to the target.
 */
class IkTargetGizmo(private val debugRenderer: DebugRenderer) {
    var visible = true

    fun draw(scene: Scene, iconSizeAt: (Vector3f) -> Float) {
        if (!visible) return
        val selected = scene.selectedGameObjects
        for (go in ikTargets(scene)) {
            val target = go.getComponent<IkTarget>() ?: continue
            val pos = position(go)
            val size = iconSizeAt(pos)
            val isSelected = go in selected
            val color = if (isSelected) SELECTED_COLOR else target.color
            draw(EditorVisuals.rangeSphere(pos, size * SPHERE_RADIUS, SPHERE_SEGMENTS), color)
            val rotation = go.getComponent<Transform>()?.worldMatrix?.getNormalizedRotation(Quaternionf()) ?: Quaternionf()
            tripod(pos, rotation, size * TRIPOD_LENGTH).forEachIndexed { axis, segment -> draw(listOf(segment), AXIS_COLORS[axis]) }
            if (isSelected) chainsDrivenBy(scene, go).forEach { draw(it, SELECTED_COLOR) }
        }
    }

    /** The target whose sphere is under [ray], nearest first, or null. */
    fun pick(scene: Scene, ray: Ray, iconSizeAt: (Vector3f) -> Float): GameObject? {
        if (!visible) return null
        return ikTargets(scene)
            .map { EditorVisuals.Target(it, position(it)) }
            .filter { EditorVisuals.pick(ray.origin, ray.direction, listOf(it), iconSizeAt(it.position) * SPHERE_RADIUS * PICK_SLACK) != null }
            .minByOrNull { ray.origin.distance(it.position) }?.value
    }

    private fun draw(segments: List<EditorVisuals.Segment>, color: Vector3f) =
        segments.forEach { debugRenderer.addLine3D(it.a, it.b, color) }
}

private const val SPHERE_RADIUS = 0.35f
private const val SPHERE_SEGMENTS = 16
private const val TRIPOD_LENGTH = 0.9f
private const val PICK_SLACK = 1.4f

/** Every object with an [IkTarget] in [scene], in hierarchy order. */
fun ikTargets(scene: Scene): List<GameObject> {
    val out = ArrayList<GameObject>()
    fun walk(go: GameObject) {
        if (go !== scene && go.getComponent<IkTarget>() != null) out += go
        go.persistentChildren.forEach(::walk)
    }
    walk(scene)
    return out
}

private fun position(go: GameObject): Vector3f =
    go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()

/** Three axis segments of [length] from [origin], turned by [rotation]: X, Y, Z. */
fun tripod(origin: Vector3f, rotation: Quaternionf, length: Float): List<EditorVisuals.Segment> =
    AXES.map { axis -> EditorVisuals.Segment(Vector3f(origin), rotation.transform(Vector3f(axis)).mul(length).add(origin)) }

/**
 * The bones of every chain that reaches [target] (by name, as IkSetupSystem finds it: in the character's own
 * hierarchy, or outside any character), as world segments plus one from the end bone to the target.
 */
fun chainsDrivenBy(scene: Scene, target: GameObject): List<List<EditorVisuals.Segment>> {
    val owner = generateSequence(target.parent) { it.parent }.firstOrNull { it.getComponent<IkSetup>() != null }
    val characters = if (owner != null) listOf(owner) else scene.children.filter { it.getComponent<IkSetup>() != null }
    val targetPos = position(target)
    return characters.flatMap { character ->
        val setup = character.getComponent<IkSetup>() ?: return@flatMap emptyList()
        val pose = character.getComponent<SkeletonComponent>()?.pose ?: return@flatMap emptyList()
        val world = character.getComponent<Transform>()?.worldMatrix ?: return@flatMap emptyList()
        setup.chains.filter { it.target == target.name }.mapNotNull { def ->
            val bones = IkChains.resolve(def, pose.skeleton) as? ResolvedChain.Bones ?: return@mapNotNull null
            val points = bones.names.mapNotNull { name ->
                val index = pose.skeleton.getBoneByName(name)?.index ?: return@mapNotNull null
                pose.globalTransforms.getOrNull(index)?.getTranslation(Vector3f())?.let(world::transformPosition)
            }
            if (points.isEmpty()) return@mapNotNull null
            points.zipWithNext { a, b -> EditorVisuals.Segment(a, b) } + EditorVisuals.Segment(Vector3f(points.last()), Vector3f(targetPos))
        }
    }
}
