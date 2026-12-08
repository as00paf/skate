package com.pafoid.skate.cli

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.TerrainScatterEntitySystem
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.streaming.StreamingRings
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.BigIslandTemplate
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executor
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val B = 66
private const val T = 84
private const val F6 = 295
private const val F9 = 298
private const val DT = 1f / 60f
private const val MAX_SETTLE_FRAMES = 600

/**
 * TLG-20 slice 2: the generated *Big Island* project, loaded from disk, plays its stateful props round trip the way the
 * human does in Play. Terrain building, streaming and scatter spawning run the engine's systems (chunks built inline),
 * and the project's real `bigisland.kts` breaks and throws crates from the camera and saves and loads the game.
 * Taking a crate calls `ScatterItem.detach()` directly: scripts have no facade for it yet.
 */
class BigIslandSampleTest {

    private class FakeInput : ScriptInput {
        val pressed = mutableSetOf<Int>()
        override fun isKeyDown(key: Int) = false
        override fun isKeyPressed(key: Int) = key in pressed
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String) = 0f
    }

    /** Downward rays against the island's height field, as the terrain's ground collider answers them in Play. */
    private class GroundPhysics(val terrain: () -> TerrainComponent) : ScriptPhysics {
        override val gravity = Vector3f(0f, -9.81f, 0f)
        override fun raycast(from: Vector3f, to: Vector3f): Float? {
            val h = terrain().runtime.heightField?.heightAt(to.x, to.z) ?: return null
            return if (from.y >= h && to.y <= h) from.y - h else null
        }
    }

    /** One run of the game: the project's scene with its terrain systems and script runtime. */
    private inner class Session {
        val scene: Scene = loadScene()
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        val camera = scene.children.single { it.name == BigIslandTemplate.CAMERA }.getComponent<Transform>()!!
        val input = FakeInput()
        val errors = mutableListOf<ScriptError>()
        private val build = TerrainSystem(debounceSeconds = 0f)
        private val stream = TerrainStreamingSystem(
            cameraPosition = { camera.translation }, executor = Executor { it.run() },
            rings = StreamingRings(physics = 128f, detail = 256f),
        )
        val scatter = TerrainScatterEntitySystem(PrefabFileResolver(serializer, paths::localPath))
        private val controller = scene.children.single { it.name == BigIslandTemplate.CONTROLLER }.getComponent<ScriptComponent>()!!
        private val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) },
            ScriptServices(input = input, physics = GroundPhysics { terrain }, saves = { saves }),
            sceneRoot = { scene }, onError = { errors += it },
        )

        init {
            scene.isRunning = true
            listOf(build, stream, scatter).forEach { it.init(scene) }
        }

        fun frame(vararg keys: Int) {
            input.pressed.clear()
            input.pressed.addAll(keys.toList())
            build.update(DT)
            stream.update(DT)
            scatter.update(DT)
            runtime.update(listOf(controller), DT)
            assertTrue(errors.isEmpty(), "script errors: $errors")
        }

        /** Runs frames until [done], failing after [MAX_SETTLE_FRAMES]. */
        fun until(what: String, done: () -> Boolean) {
            var frames = 0
            while (!done()) {
                check(frames++ < MAX_SETTLE_FRAMES) {
                    "never happened: $what (${terrain.runtime.chunks.size} chunks, ${crates.size} crates, ${plateauCrates().size} on the plateau, " +
                        "${terrain.runtime.chunks.sumOf { it.scatter.size }} scatter items)"
                }
                frame()
            }
        }

        val crates get() = scatter.spawned(terrain)

        fun onPlateau(go: GameObject): Boolean {
            val p = go.getComponent<Transform>()!!.translation
            return p.distance(BigIslandTemplate.PLATEAU_X, p.y, BigIslandTemplate.PLATEAU_Z) < 100f
        }

        fun plateauCrates() = crates.filter(::onPlateau)

        fun keyOf(go: GameObject): ScatterItemKey = go.getComponent<ScatterItem>()!!.key!!

        fun spawnedKeys() = crates.mapNotNull { it.getComponent<ScatterItem>()?.key }.toSet()

        /** Puts the camera 8 m behind and 6 m above [crate], looking at its centre. */
        fun lookAt(crate: GameObject) {
            val target = Vector3f(crate.getComponent<Transform>()!!.translation).add(0f, BigIslandTemplate.CRATE_SIZE / 2f, 0f)
            camera.translation.set(target).add(0f, 6f, 8f)
            val dir = Vector3f(target).sub(camera.translation).normalize()
            camera.rotation.set(Math.toDegrees(asin(-dir.y).toDouble()).toFloat(), Math.toDegrees(atan2(dir.x, -dir.z).toDouble()).toFloat(), 0f)
        }

        fun text(name: String): GameObject = scene.children.single { it.name == "Hud" }.children.single { it.name == name }

        fun stop() = runtime.stop()
    }

    private lateinit var dir: File
    private lateinit var project: File
    private lateinit var root: File
    private lateinit var paths: AssetPaths
    private lateinit var serializer: Serializer
    private lateinit var saves: GameSaves

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("skate-bigisland").toFile()
        project = SkateCliService(out = {}).createSample(BigIslandTemplate.ID, dir)
        root = project.parentFile
        paths = AssetPaths().apply { projectRoot = root }
        serializer = Serializer(paths)
        saves = GameSaves(SaveGameStore(File(dir, "saves")))
    }

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun loadScene(): Scene {
        val service = SkateCliService(out = {})
        val scene = service.loadScenes(service.loadProject(project.path)).single { it.name == BigIslandTemplate.SCENE_NAME }
        // Mirrors scene loading: parent links restored, then components bound (SceneManager.resolveSceneReferences)
        fun bind(go: GameObject) {
            go.components.forEach { it.init(go) }
            go.children.forEach { bind(it) }
        }
        scene.linkChildren()
        scene.children.forEach { bind(it) }
        return scene
    }

    @Test
    fun Project_ShowsTheStreamingOverlay_ShipsTheCratePrefabAndScript_AndAHud() {
        val scene = loadScene()
        assertTrue(scene.getComponent<EnvironmentComponent>()!!.streamingStatsOverlay, "the stats overlay is on")
        assertTrue(File(root, BigIslandTemplate.CRATE_PREFAB).isFile, "the crate prefab is written")
        val script = File(root, "Assets/Scripts/${BigIslandTemplate.SCRIPT_FILE}")
        assertEquals(BigIslandTemplate::class.java.getResource(BigIslandTemplate.SCRIPT_RESOURCE)!!.readText(), script.readText())
        val terrain = scene.children.single { it.name == BigIslandTemplate.TERRAIN }.getComponent<TerrainComponent>()!!
        terrain.biomes.forEachIndexed { i, biome ->
            val rule = biome.scatter.single { it.id == "${BigIslandTemplate.CRATE_RULE}$i" }
            assertEquals(BigIslandTemplate.CRATE_PREFAB, rule.prefab, "crate rule of ${biome.name}")
        }
        val hud = scene.children.single { it.name == "Hud" }
        listOf("Crosshair", BigIslandTemplate.STATUS_TEXT, BigIslandTemplate.MESSAGE_TEXT, "Controls").forEach { name ->
            assertNotNull(hud.children.single { it.name == name }.getComponent<UITextComponent>(), name)
        }
        val strings = File(root, "Assets/strings.properties").readText()
        assertTrue("bigisland.aim.crate=" in strings && "bigisland.saved=" in strings, "the HUD strings are written")
    }

    @Test
    fun BrokenThrownAndTakenCrates_StayThatWay_AcrossUnloadSaveAndLoad() {
        val play = Session()
        play.until("crates spawn on the plateau") { play.plateauCrates().size >= 3 }
        val (broken, thrown, taken) = play.plateauCrates().sortedBy { it.getComponent<Transform>()!!.translation.x }.let {
            Triple(it.first(), it.last(), it[it.size / 2])
        }
        val brokenKey = play.keyOf(broken)
        val thrownKey = play.keyOf(thrown)
        val takenKey = play.keyOf(taken)
        val store = play.terrain.runtime.scatterState

        // Break: aim and press B
        play.lookAt(broken)
        play.frame()
        val status = play.text(BigIslandTemplate.STATUS_TEXT).getComponent<UITextComponent>()!!
        assertEquals("bigisland.aim.crate", status.key, "the crosshair is on a crate")
        play.frame(B)
        assertTrue(broken.isDead, "B broke the crate under the crosshair")
        assertEquals(ScatterRecordKind.DESTROYED, store.record(brokenKey)?.kind)
        assertEquals("bigisland.broken", play.text(BigIslandTemplate.MESSAGE_TEXT).getComponent<UITextComponent>()!!.key)
        assertTrue(play.text(BigIslandTemplate.MESSAGE_TEXT).getComponent<UIElementComponent>()!!.visible)

        // Throw: aim, press T, let it fly and land
        val start = Vector3f(thrown.getComponent<Transform>()!!.translation)
        play.lookAt(thrown)
        play.frame(T)
        repeat(240) { play.frame() }
        val landed = Vector3f(thrown.getComponent<Transform>()!!.translation)
        assertTrue(landed.distance(start) > 5f, "T threw the crate: from $start to $landed")
        val ground = play.terrain.runtime.heightField!!.heightAt(landed.x, landed.z)
        assertEquals(ground, landed.y, 0.3f, "the thrown crate rests on the ground")

        // Take: no script facade yet, so the engine call a pick-up would make
        assertTrue(taken.getComponent<ScatterItem>()!!.detach())
        assertEquals(ScatterRecordKind.TAKEN, store.record(takenKey)?.kind)

        // Fly 2 km away: the plateau's chunks unload, its crates despawn and the thrown one's move is recorded
        val plateauView = Vector3f(play.camera.translation)
        play.camera.translation.set(BigIslandTemplate.PLATEAU_X, 80f, BigIslandTemplate.PLATEAU_Z - 2000f)
        play.until("the plateau unloads") { play.plateauCrates().isEmpty() }
        assertTrue(store.record(thrownKey) != null, "the throw was recorded when its chunk unloaded")
        // ... and back: the others respawn, the broken and taken ones do not, the thrown one lies where it landed
        play.camera.translation.set(plateauView)
        play.until("the plateau's crates respawn") { play.plateauCrates().size >= 3 && play.crates.any { it.near(landed) } }
        assertTrue(brokenKey !in play.spawnedKeys(), "the broken crate stays gone")
        assertTrue(takenKey !in play.spawnedKeys(), "the taken crate is not respawned")
        assertTrue(taken.parent === play.scene, "the taken crate is a scene object")

        // Save (F6), quit
        play.frame(F6)
        assertTrue(saves.store.slots().contains(BigIslandTemplate.SAVE_SLOT), "F6 saved slot ${BigIslandTemplate.SAVE_SLOT}")
        play.stop()

        // A new run from the project on disk: before loading, every crate is back
        val next = Session()
        next.until("crates spawn on the plateau") { next.plateauCrates().size >= 3 && brokenKey in next.spawnedKeys() && takenKey in next.spawnedKeys() }
        next.frame(F9)
        assertEquals("bigisland.loaded", next.text(BigIslandTemplate.MESSAGE_TEXT).getComponent<UITextComponent>()!!.key)
        next.until("the loaded state respawns the plateau") { next.plateauCrates().size >= 3 && next.crates.any { it.near(landed) } }
        assertTrue(brokenKey !in next.spawnedKeys(), "the broken crate stays gone after load")
        assertTrue(takenKey !in next.spawnedKeys(), "the taken crate stays gone after load")
        assertNull(next.crates.firstOrNull { it.near(start) }, "nothing is left where the thrown crate started")
        next.stop()
    }

    private fun GameObject.near(p: Vector3f) = getComponent<Transform>()!!.translation.distance(p) < 0.5f
}
