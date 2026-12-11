package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** A navigation's saved `.nav` asset is used at Play when it was baked from the current level; otherwise Play bakes. */
class NavigationSavedGridTest {

    @TempDir
    lateinit var dir: File

    private val dt = 1f / 60f
    private val world = FakeNavWorld().apply {
        floor(6f)
        box(-0.25f, 0f, -6f, 0.25f, 2f, 3f)
    }
    private val scene = Scene("nav")
    private val navObject = GameObject("Navigation").addComponent(Transform())
        .addComponent(NavigationComponent(size = Vector3f(12f, 6f, 12f)))
    private val nav get() = navObject.getComponent<NavigationComponent>()!!
    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private var paths: AssetPaths? = null
    private val system = NavigationSystem(assetPaths = { paths }) { world }

    @BeforeEach
    fun setUp() {
        NavAssets.clear()
        paths = AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() }
        scene.addChild(navObject)
        system.init(scene)
    }

    @AfterEach
    fun tearDown() = NavAssets.clear()

    private fun play() {
        scene.isRunning = true
        system.update(dt)
    }

    private fun stop() {
        scene.isRunning = false
        system.update(dt)
    }

    /** Bakes at Play, saves the grid as the navigation's `.nav` asset, then stops and drops the in-memory grid. */
    private fun savedBake(): NavGrid {
        play()
        val grid = nav.grid!!
        val file = File(ProjectLayout.scenesDir(projectDir), "Main.${NavFormat.EXTENSION}")
        NavFormat.write(file, grid)
        nav.navData = AssetRegistry(projectDir).register(file).value
        stop()
        nav.grid = null
        nav.bakedCells = 0
        world.raysCast = 0
        return grid
    }

    @Test
    fun AMatchingNav_IsUsed_WithoutBaking() {
        val saved = savedBake()
        play()
        assertEquals(0, world.raysCast, "no bake")
        assertEquals(saved.sourceHash, nav.grid!!.sourceHash)
        assertEquals(saved.walkableCount, nav.bakedCells)
        assertTrue(nav.bakedCells > 0)
    }

    @Test
    fun AStaleNav_Bakes() {
        val saved = savedBake()
        nav.cellSize = 0.5f
        play()
        assertTrue(world.raysCast > 0, "baked")
        assertNotEquals(saved.sourceHash, nav.grid!!.sourceHash)
        assertEquals(nav.grid!!.walkableCount, nav.bakedCells)
    }

    @Test
    fun AMissingNav_OrNoProject_Bakes() {
        savedBake()
        val guid = nav.navData
        nav.navData = "00000000-0000-0000-0000-000000000000"
        play()
        assertTrue(world.raysCast > 0, "an unknown GUID bakes")

        stop()
        nav.navData = guid
        nav.grid = null
        world.raysCast = 0
        paths = null
        play()
        assertTrue(world.raysCast > 0, "no asset paths bakes")
    }

    @Test
    fun AFreshGridInMemory_IsKept_OverTheSavedOne() {
        savedBake()
        play()
        val loaded = nav.grid!!
        stop()
        world.raysCast = 0
        play()
        assertEquals(0, world.raysCast)
        assertTrue(loaded === nav.grid)
    }
}
