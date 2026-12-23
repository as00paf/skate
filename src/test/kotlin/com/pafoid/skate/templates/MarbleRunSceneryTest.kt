package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.water.BuoyancyMode
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class MarbleRunSceneryTest {

    private val scene = MarbleRunTemplate.game("marble.kts", "Assets/")
    private val everything = scene.children.flatMap(::withChildren)
    private val models = MarbleRunScenery.models()

    private fun withChildren(root: GameObject): List<GameObject> = listOf(root) + root.children.flatMap(::withChildren)

    private fun transform(go: GameObject) =
        requireNotNull(go.getComponent<Transform>()) { "${go.name} has no transform" }

    private fun named(name: String) = everything.single { it.name == name }

    private fun mesh(name: String) = requireNotNull(models[name]) { "no model $name" }

    @Test
    fun MarbleRun_EveryModelAndTextureTheSceneNames_IsWrittenAndListed(@TempDir dir: File) {
        val assets = File(dir, "Assets").also { it.mkdirs() }
        MarbleRunScenery.write(assets)
        val renders = everything.mapNotNull { it.getComponent<RenderComponent>() }
        val named = renders.flatMap { r ->
            listOf(r.model?.path, r.material?.baseColorTexture?.filePath, r.material?.normalMap?.filePath)
        } + everything.mapNotNull { it.getComponent<OceanComponent>()?.material }
        val own = named.filterNotNull().filterNot { it.startsWith("engine:") }.toSet()
        assertEquals(emptyList<String>(), own.filterNot { File(dir, it).isFile })
        val written = dir.walk().filter(File::isFile).map { it.relativeTo(dir).invariantSeparatorsPath }.toSet()
        assertEquals(written, MarbleRunScenery.files.toSet())
        assertEquals(written, own, "nothing is written that the scene does not use")
    }

    @Test
    fun MarbleRun_OnlyTheCourseAndTheMarbleCollide() {
        val course =
            MarbleRunTemplate.LEVELS.flatMap { level -> level.floors.map { it.name } + level.ramps.map { it.name } }
        assertEquals(
            course.toSet(), everything.filter { it.getComponent<BoxCollider3D>() != null }.map { it.name }.toSet(),
        )
        val bodies = everything.filter { it.getComponent<RigidBody3D>() != null }.map { it.name }.toSet()
        assertEquals(course.toSet() + MarbleRunTemplate.MARBLE, bodies)
    }

    @Test
    fun MarbleRun_TheDrawnSlabs_AreAsLargeAsTheirColliders() {
        for (level in MarbleRunTemplate.LEVELS) {
            for (name in level.floors.map { it.name } + level.ramps.map { it.name }) {
                val half = transform(named(name)).scale
                val slab = mesh(MarbleRunScenery.slabModel(name))
                assertTrue(slab.max.distance(half) < 0.01f, "$name: drawn up to ${slab.max}, solid up to $half")
                assertTrue(
                    slab.min.distance(Vector3f(half).negate()) < 0.01f,
                    "$name: drawn from ${slab.min}, solid from -$half",
                )
            }
        }
    }

    @Test
    fun MarbleRun_EveryPieceStandsOnAPier_FromTheSeaBedToItsUnderside() {
        for (floor in MarbleRunTemplate.LEVELS.flatMap { it.floors }) {
            val pier = mesh(MarbleRunScenery.pierModel(floor.name))
            assertEquals(floor.top - MarbleRunTemplate.SLAB_THICKNESS, pier.max.y, 0.001f, floor.name)
            assertEquals(MarbleRunPier.BED, pier.min.y, 0.001f, floor.name)
        }
        for (ramp in MarbleRunTemplate.LEVELS.flatMap { it.ramps }) {
            val pier = mesh(MarbleRunScenery.pierModel(ramp.name))
            assertEquals(ramp.top - MarbleRunTemplate.SLAB_THICKNESS, pier.max.y, 0.05f, ramp.name)
        }
    }

    @Test
    fun MarbleRun_TheSeaNeverHoldsTheMarble() {
        val ocean = requireNotNull(named("Sea").getComponent<OceanComponent>()) { "no ocean" }
        assertEquals(MarbleRunPier.SEA, ocean.seaLevel)
        assertEquals(BuoyancyMode.OFF, named(MarbleRunTemplate.MARBLE).getComponent<RigidBody3D>()?.buoyancy)
    }

    @Test
    fun MarbleRun_TheSceneryLeavesTheCourseClear() {
        val props = everything.filter { it.name.startsWith("Column_") || it.name.startsWith("Lighthouse_") }
        assertTrue(props.size > 20)
        for (prop in props) {
            val t = transform(prop)
            val model = requireNotNull(prop.getComponent<RenderComponent>()?.model?.path)
            val radius = mesh(File(model).nameWithoutExtension).max.x * t.scale.x
            val level = MarbleRunTemplate.LEVELS.minBy { kotlin.math.abs(it.start.x - t.translation.x) }
            val beside = kotlin.math.abs(t.translation.x - level.start.x) - radius > 5f
            val beyond = t.translation.z + radius < level.floors.minOf { it.zTo } - 5f
            assertTrue(beside || beyond, "${prop.name} at ${t.translation}, radius $radius")
        }
    }

    @Test
    fun MarbleRun_TheScriptsEffects_WaitForTheScript() {
        for (name in listOf("GemBurst", "GoalBurst", "Dust")) {
            val emitter = requireNotNull(named(name).getComponent<ParticleEmitter>()) { "no emitter $name" }
            assertEquals(false to 0f, emitter.playOnStart to emitter.emissionRate, name)
        }
    }

    @Test
    fun ObjMesh_NormalsPointOutwards_AndSurviveTheScale() {
        val half = Vector3f(4f, 0.5f, 2f)
        val file = File.createTempFile("box", ".obj")
        ObjMesh(half).apply { chamferedBox(half, 0.1f, MarbleRunPalette.RED) }.write(file)
        val lines = file.readLines().also { file.delete() }
        fun read(tag: String) =
            lines.filter { it.startsWith("$tag ") }.map { l -> l.split(' ').drop(1).map(String::toFloat) }
        val positions = read("v")
        val normals = read("vn")
        assertEquals(positions.size, normals.size)
        assertEquals(6 * 4 + 12 * 4 + 8 * 3, positions.size)
        assertTrue(positions.all { p -> p.take(3).all { it in -1.0001f..1.0001f } })
        positions.zip(normals).forEach { (p, n) ->
            val world = Vector3f(n[0], n[1], n[2]).mul(half).normalize()
            assertTrue(world.dot(Vector3f(p[0], p[1], p[2]).mul(half)) > 0f, "normal $world at $p")
            assertTrue(world.isFinite)
        }
    }
}
