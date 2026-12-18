package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CylinderCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScatterPrefabResolver
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.utils.UNIT_X
import com.pafoid.skate.engine.utils.UNIT_Z
import com.pafoid.skate.engine.utils.WORLD_UP
import com.pafoid.skate.engine.utils.toDegreesF
import com.pafoid.skate.engine.utils.toRadiansF
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Builds what `ctx.scene.spawn` asks for. Results are detached, with their components initialised; [resolve] loads
 * what they reference (models, textures, clips).
 */
interface ScriptSpawner {
    /** A project prefab by asset path or an engine prefab by id; null when there is none (the reason is logged). */
    fun prefab(reference: String): GameObject? = null

    /** Loads the assets [go] and its children reference; nothing without an engine. */
    fun resolve(go: GameObject) {}
}

/** No engine: prefabs are unknown, primitives keep their models as path references. */
object NoScriptSpawner : ScriptSpawner

/**
 * The engine's spawner: an engine prefab id (`crate`, `point_light`, any [PrefabType], case ignored) through
 * [enginePrefab], anything else as a project prefab asset path through [prefabs].
 */
class SceneScriptSpawner(
    private val prefabs: ScatterPrefabResolver,
    private val enginePrefab: (PrefabType) -> GameObject?,
    private val resolveAssets: (GameObject) -> Unit,
) : ScriptSpawner {
    override fun prefab(reference: String): GameObject? {
        val type = PrefabType.entries.firstOrNull { it.name.equals(reference.trim(), ignoreCase = true) }
        return if (type != null) enginePrefab(type) else prefabs.instantiate(reference)?.also(::resolve)
    }

    override fun resolve(go: GameObject) = resolveAssets(go)
}

/** The primitives of `ctx.scene.spawnPrimitive`, sized as documented there (the engine's meshes at scale 1 span ±1). */
object ScriptPrimitives {
    val shapes = listOf("cube", "sphere", "cylinder", "plane")
    val bodies = listOf("static", "dynamic", "none")

    private val bodyTypes = mapOf("static" to BodyType.Static, "dynamic" to BodyType.Dynamic, "none" to null)

    /** Model and scale of each shape. */
    private val meshes = mapOf(
        "cube" to (EngineDefaults.Models.CUBE to Vector3f(HALF_METRE)),
        "sphere" to (EngineDefaults.Models.SPHERE to Vector3f(HALF_METRE / SPHERE_RADIUS)),
        "cylinder" to (EngineDefaults.Models.CYLINDER to Vector3f(HALF_METRE, 1f / CYLINDER_HALF_HEIGHT, HALF_METRE)),
        "plane" to (EngineDefaults.Models.CUBE to Vector3f(PLANE_HALF_SIZE, PLANE_HALF_THICKNESS, PLANE_HALF_SIZE)),
    )

    /** Null for an unknown [shape] or [body]. Models are path references until [ScriptSpawner.resolve]. */
    fun build(shape: String, body: String): GameObject? {
        val key = shape.trim().lowercase()
        val bodyKey = body.trim().lowercase()
        val (modelPath, scale) = meshes[key]?.takeIf { bodyKey in bodyTypes } ?: return null
        val go = GameObject(key.replaceFirstChar { it.uppercase() })
            .addComponent(Transform(scale = Vector3f(scale)))
            .addComponent(RenderComponent(`3dModel`(modelPath), material = Material(baseColorFactor = 1f)))
        when (key) {
            "sphere" -> go.addComponent(CapsuleCollider3D(radius = SPHERE_RADIUS, height = 0.01f))
            "cylinder" -> go.addComponent(CylinderCollider3D(radius = 1f, height = CYLINDER_HALF_HEIGHT * 2f))
            else -> go.addComponent(BoxCollider3D(Vector3f(1f, 1f, 1f)))
        }
        bodyTypes[bodyKey]?.let { go.addComponent(RigidBody3D(bodyType = it)) }
        return go
    }

    private const val HALF_METRE = 0.5f
    private const val SPHERE_RADIUS = 0.7f
    private const val CYLINDER_HALF_HEIGHT = 1.425f
    private const val PLANE_HALF_SIZE = 5f
    private const val PLANE_HALF_THICKNESS = 0.005f
}

/**
 * Scene-graph moves for scripts, computed from the Transforms themselves (a just-spawned entity has no world matrix
 * yet).
 */
internal object ScriptHierarchy {

    /** The scene [go] is in; null when it is detached. */
    fun sceneOf(go: GameObject): Scene? = generateSequence(go) { it.parent }.lastOrNull() as? Scene

    /** [go]'s local matrix, as the TransformSystem builds it (translate, rotate X, Y, Z, scale). */
    private fun local(t: Transform): Matrix4f = Matrix4f()
        .translate(t.translation)
        .rotate(t.rotation.x.toRadiansF(), UNIT_X)
        .rotate(t.rotation.y.toRadiansF(), WORLD_UP)
        .rotate(t.rotation.z.toRadiansF(), UNIT_Z)
        .scale(t.scale)

    /** World matrix of [go] (identity for a scene or an object without a Transform). */
    fun world(go: GameObject?): Matrix4f {
        val chain = generateSequence(go) { it.parent }.toList().asReversed()
        val out = Matrix4f()
        chain.forEach { node -> node.getComponent<Transform>()?.let { out.mul(local(it)) } }
        return out
    }

    /** Sets [t] so that, under a parent whose world matrix is [parentWorld], its world matrix is [world]. */
    fun setWorld(t: Transform, world: Matrix4f, parentWorld: Matrix4f) {
        val m = Matrix4f(parentWorld).invert().mul(world)
        m.getTranslation(t.translation)
        m.getScale(t.scale)
        val euler = Quaternionf().setFromUnnormalized(m).normalize().getEulerAnglesXYZ(Vector3f())
        t.rotation.set(euler.x.toDegreesF(), euler.y.toDegreesF(), euler.z.toDegreesF())
    }

    /** Puts [go] at the world [position] when it will hang under [parent]; its rotation and scale stay local. */
    fun placeAt(go: GameObject, position: Vector3f, parent: GameObject) {
        val t = go.getComponent<Transform>() ?: Transform().also { go.addComponent(it) }
        world(parent).invert().transformPosition(Vector3f(position), t.translation)
    }

    /**
     * Moves [go] under [parent], keeping its world pose when [keepWorld]. False (nothing moves) when [parent] is [go]
     * or below it, they are not in the same scene, or [parent]'s scale is zero while keeping the world pose.
     */
    fun reparent(go: GameObject, parent: GameObject, keepWorld: Boolean): Boolean {
        val parentWorld = world(parent)
        val movable = canMove(go, parent) && (!keepWorld || parentWorld.determinant() != 0f)
        if (movable && go.parent !== parent) {
            go.getComponent<Transform>()?.takeIf { keepWorld }?.let { setWorld(it, world(go), parentWorld) }
            parent.addChild(go)
        }
        return movable
    }

    private fun canMove(go: GameObject, parent: GameObject): Boolean {
        val scene = sceneOf(go)
        val sameScene = scene != null && go !== scene && sceneOf(parent) === scene
        return sameScene && generateSequence(parent) { it.parent }.none { it === go }
    }
}
