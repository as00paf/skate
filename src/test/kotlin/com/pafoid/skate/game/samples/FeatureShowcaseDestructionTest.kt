package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.fracture.FractureMesh
import com.pafoid.skate.engine.physics3d.fracture.RuntimeFracture
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.abs

/**
 * TLG-46 (PHY-29 slice 29k): the Destruction corner's props, and the models it writes into the project, which runtime
 * fracture can cut (closed meshes). `FeatureShowcaseSmokeTest` breaks each prop in a played project.
 */
class FeatureShowcaseDestructionTest {
    @TempDir
    lateinit var dir: File

    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.logger } returns LoggerService()
    }
    private val scene by lazy { FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine)) }
    private val area = FeatureShowcase.AREAS.single { it.key == "destruction" }

    private fun obj(name: String): GameObject = scene.children.singleOrNull { it.name == name } ?: error("'$name' missing")
    private fun GameObject.destructible() = getComponent<DestructibleComponent>() ?: error("$name is not destructible")

    private val props get() = FeatureShowcase.DESTRUCTION_CRATE_STRENGTHS.map { it.first } +
        (1..FeatureShowcase.DESTRUCTION_FENCE_PANELS).map { "${FeatureShowcase.DESTRUCTION_FENCE_PREFIX}$it" } +
        listOf(FeatureShowcase.DESTRUCTION_GLASS, FeatureShowcase.DESTRUCTION_BARREL, FeatureShowcase.DESTRUCTION_STATUE)

    @Test
    fun Corner_HasEveryProp_OnItsPad_EachBreakable() {
        props.forEach { name ->
            val p = obj(name).getComponent<Transform>()!!.translation
            assertTrue(abs(p.x - area.center.x) <= area.size.x && abs(p.z - area.center.z) <= area.size.z, "$name on the Destruction pad: $p")
            assertNotNull(obj(name).getComponent<RigidBody3D>(), "$name has a body")
            assertEquals(false, obj(name).destructible().broken)
        }
        assertEquals(DestructionMode.REMOVE, obj(FeatureShowcase.DESTRUCTION_BARREL).destructible().mode)
        assertEquals("metal", obj(FeatureShowcase.DESTRUCTION_BARREL).destructible().surface)
        obj(FeatureShowcase.DESTRUCTION_BARREL).destructible().let { barrel ->
            assertTrue(barrel.explodes, "the barrel goes off when it breaks (PHY-56)")
            assertEquals(FeatureShowcase.BARREL_EXPLOSION_RADIUS, barrel.explosionRadius)
        }
        (props - FeatureShowcase.DESTRUCTION_BARREL).forEach { assertTrue(!obj(it).destructible().explodes, "$it does not explode") }
        (props - FeatureShowcase.DESTRUCTION_BARREL).forEach { name ->
            val d = obj(name).destructible()
            assertEquals(DestructionMode.SHATTER, d.mode, name)
            assertEquals(FractureSource.RUNTIME, d.fractureSource, "$name is cut at runtime")
        }
        assertEquals("glass", obj(FeatureShowcase.DESTRUCTION_GLASS).destructible().surface)
        assertEquals("stone", obj(FeatureShowcase.DESTRUCTION_STATUE).destructible().surface)
        assertTrue(obj(FeatureShowcase.DESTRUCTION_STATUE).getComponent<RenderComponent>()!!.model!!.path.endsWith(FeatureShowcase.DESTRUCTION_STATUE_FILE))
        listOf(FeatureShowcase.DESTRUCTION_GLASS, FeatureShowcase.DESTRUCTION_STATUE, "${FeatureShowcase.DESTRUCTION_FENCE_PREFIX}1").forEach {
            assertEquals(BodyType.Static, obj(it).getComponent<RigidBody3D>()!!.bodyType, "$it stands still and leaves a base")
        }
    }

    @Test
    fun Crates_AreWeakMediumAndStrong_AndFallFromTheirDropHeight() {
        val crates = FeatureShowcase.DESTRUCTION_CRATE_STRENGTHS.map { obj(it.first) }
        val strengths = crates.map { it.destructible() }
        assertTrue(strengths.zipWithNext().all { (a, b) -> a.integrity < b.integrity && a.impactThreshold < b.impactThreshold }, "weak < medium < strong")
        // Landing from the drop height: J = m * v (static floor), v = sqrt(2 g h).
        val impulse = FeatureShowcase.DESTRUCTION_CRATE_MASS * kotlin.math.sqrt(2f * 9.81f * FeatureShowcase.CRATE_DROP_HEIGHT)
        val damage = strengths.map { it.impactDamage(impulse) }
        assertTrue(damage[0] >= strengths[0].integrity * 1.5f, "the weak crate breaks on landing, with margin: ${damage[0]}")
        assertTrue(damage[1] > 0f && damage[1] < strengths[1].integrity * 0.5f, "the medium crate cracks and holds: ${damage[1]}")
        assertEquals(0f, damage[2], "the strong crate takes nothing")
        crates.forEach {
            assertEquals(FeatureShowcase.CRATE_DROP_HEIGHT + FeatureShowcase.DESTRUCTION_CRATE_HALF, it.getComponent<Transform>()!!.translation.y, 1e-4f)
            assertEquals(BodyType.Dynamic, it.getComponent<RigidBody3D>()!!.bodyType)
        }
    }

    @Test
    fun Models_AreWrittenWithGuids_AndAreClosed_SoRuntimeFractureCutsThem() {
        FeatureShowcase.writeDestructionModels(dir)
        listOf(FeatureShowcase.DESTRUCTION_BLOCK_FILE, FeatureShowcase.DESTRUCTION_STATUE_FILE).forEach { path ->
            val file = File(dir, path)
            val guid = AssetMeta.read(file)?.guid
            assertNotNull(guid, "$path has a .meta")
            FeatureShowcase.writeDestructionModels(dir)
            assertEquals(guid, AssetMeta.read(file)?.guid, "$path keeps its GUID on a rewrite")

            val mesh = CpuMeshReader.read(file.path)
            assertTrue(mesh.watertight, "$path is closed")
            val result = RuntimeFracture.fracture(RuntimeFracture.Request(
                FractureMesh(mesh.positions, mesh.normals, mesh.uvs, mesh.indices, mesh.triangleMaterials),
                Vector3f(0f, 0.5f, 0f), pieces = 8, seed = 7L))
            assertTrue(result is RuntimeFracture.Result.Pieces && result.pieces.size >= 4, "$path cuts into pieces: $result")
        }
        val statue = CpuMeshReader.read(File(dir, FeatureShowcase.DESTRUCTION_STATUE_FILE).path)
        val ys = (1 until statue.positions.size step 3).map { statue.positions[it] }
        assertEquals(0f, ys.min(), 1e-3f, "the statue's foot is its origin")
        assertEquals(1.8f, ys.max(), 1e-3f, "1.8 m tall")
    }
}
