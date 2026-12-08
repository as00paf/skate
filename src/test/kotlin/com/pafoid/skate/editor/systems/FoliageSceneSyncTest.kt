package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.foliage.DensityMask
import com.pafoid.skate.engine.assets.foliage.FoliageMasks
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabSource
import com.pafoid.skate.engine.ecs.systems.FoliageSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-160 (REN-38, AST-65): the editor gives FoliageSystem the open scene's file, so a patch reads its density masks
 * from `Scenes/<scene>.scene.foliage/<guid>/<layer>.png`, and a repaint shows after invalidateMasks().
 */
class FoliageSceneSyncTest {
    @TempDir
    lateinit var project: File

    private val sceneManager = SceneManager(mockk(relaxed = true), EventSystem(), Serializer(), mockk(relaxed = true), mockk(relaxed = true))
    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val foliage = FoliageSystem(assetPaths = { paths })
    private var hasProject = true
    private val sync = FoliageSceneSync({ foliage }, { sceneManager.currentScene }, { hasProject })

    /** A mask of one density over the whole patch. */
    private fun paint(go: GameObject, scene: String, density: Float) {
        val mask = DensityMask(8, 8)
        for (z in 0 until 8) for (x in 0 until 8) mask[x, z] = density
        FoliageMasks.write(File(project, FoliageMasks.maskPath(scene, go.guid, 0)), mask)
    }

    @Test
    fun OpeningAScene_ReadsItsMasks_AndARepaintShowsAfterInvalidate() {
        val scene = Scene("Meadow")
        val patch = FoliageComponent(areaSizeX = 16f, areaSizeZ = 16f, layers = mutableListOf(FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f)))
        val go = GameObject("Grass").addComponent(Transform()).addComponent(patch)
        scene.addChild(go)
        val transforms = TransformSystem().also { it.init(scene) }
        foliage.init(scene)
        fun plants(): Int {
            repeat(4) { transforms.update(1f / 60f); foliage.update(1f / 60f) }
            return patch.runtime.cells.sumOf { c -> c.layers.sumOf { it.count } }
        }
        paint(go, "Scenes/Meadow.scene", 0f)
        assertTrue(plants() > 100, "no scene path yet: the mask isn't read")

        sceneManager.openScene(scene)
        sync.sync()
        assertEquals("Scenes/Meadow.scene", foliage.scenePath)
        assertEquals(0, plants(), "the open scene's painted-out mask is read")

        paint(go, "Scenes/Meadow.scene", 1f)
        sync.invalidateMasks()
        assertTrue(plants() > 100, "the repaint shows at once")
    }

    @Test
    fun ThePath_FollowsTheCurrentScene() {
        val a = Scene("A")
        sceneManager.openScene(a)
        sync.sync()
        assertEquals("Scenes/A.scene", foliage.scenePath)

        a.name = "Renamed"
        sync.sync()
        assertEquals("Scenes/Renamed.scene", foliage.scenePath, "a rename or Save As moves the sidecars with it")

        hasProject = false
        sync.sync()
        assertNull(foliage.scenePath, "no project, no sidecars")
        hasProject = true

        val stage = Scene("Crate").apply { prefabSource = PrefabSource(File(project, "Assets/Prefabs/Crate.prefab"), "crate") }
        assertNull(FoliageSceneSync.scenePathOf(stage), "a prefab stage has no foliage sidecars")

        sceneManager.closeScene(a)
        sync.sync()
        assertEquals(sceneManager.currentScene?.let(FoliageSceneSync::scenePathOf), foliage.scenePath)
    }
}
