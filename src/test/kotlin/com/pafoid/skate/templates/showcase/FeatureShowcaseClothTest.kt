package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.systems.APPEARANCE_PREFIX
import com.pafoid.skate.engine.ecs.systems.AppearanceSystem
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.RepoSkaterAssets
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.math.sqrt

private const val DT = 1f / 60f
private const val SETTLE_FRAMES = 360
private const val SAMPLE_FRAMES = 240
private const val FLAG_LENGTH = 1.57f

class FeatureShowcaseClothTest {
    @TempDir
    lateinit var project: File

    private val loader = AssimpLoader(mockk(relaxed = true), RepoSkaterAssets.keepingVao())
    private val downwind = Vector3f(sqrt(0.5f), 0f, sqrt(0.5f))

    private fun GameObject.modelled(model: `3dModel`): GameObject {
        checkNotNull(getComponent<RenderComponent>()) { "$name draws nothing" }.model = model
        val skeleton = checkNotNull(model.skeleton) { "${model.path} has no skeleton" }
        return addComponent(SkeletonComponent(SkeletonPose(skeleton)))
    }

    private inner class Demo(wearer: GameObject, slot: String, windSpeed: Float) {
        val cloth: ClothComponent
        private val environment = EnvironmentComponent(windSpeed = windSpeed)
        private val scene = Scene("Cloth")
        private val systems: List<(Float) -> Unit>

        init {
            scene.addComponent(environment)
            scene.addChild(wearer)
            val items = ItemDatabase().also { ItemSets.load(it, project) }
            val appearance = AppearanceSystem(EventSystem(), items) { loader.loadModel(File(project, it).path) }
            val transforms = TransformSystem()
            val cloths = ClothSystem()
            listOf(appearance, transforms, cloths).forEach { it.init(scene) }
            scene.isRunning = true
            systems = listOf(transforms::update, appearance::update, transforms::update, cloths::update)
            frame()
            val garment = wearer.children.single { it.name == APPEARANCE_PREFIX + slot }
            cloth = checkNotNull(garment.getComponent<ClothComponent>()) { "$slot is worn without cloth" }
        }

        private fun frame() {
            environment.runtime.step(DT, running = true, animateInEditor = false)
            systems.forEach { it(DT) }
        }

        fun freeEdge(): Vector3f {
            repeat(SETTLE_FRAMES) { frame() }
            val sum = Vector3f()
            repeat(SAMPLE_FRAMES) {
                frame()
                assertTrue(cloth.positions.all { it.isFinite() }, "the cloth exploded")
                sum.add(rowCentre(cloth.profile.rows - 1))
            }
            assertTrue(cloth.simulating)
            return sum.div(SAMPLE_FRAMES.toFloat()).sub(rowCentre(0))
        }

        private fun rowCentre(row: Int): Vector3f {
            val columns = cloth.profile.columns
            val centre = Vector3f()
            for (i in row * columns until (row + 1) * columns) {
                centre.add(cloth.positions[i * 3], cloth.positions[i * 3 + 1], cloth.positions[i * 3 + 2])
            }
            return centre.div(columns.toFloat())
        }
    }

    private fun flag(windSpeed: Float): Vector3f {
        val pole = ShowcaseCloth.flagPole(File(project, "Assets").path + File.separator, Vector3f())
        val path = checkNotNull(pole.getComponent<RenderComponent>()?.model?.path) { "the pole has no model" }
        return Demo(pole.modelled(loader.loadModel(path)), ShowcaseCloth.FLAG_SLOT, windSpeed).freeEdge()
    }

    private fun cape(windSpeed: Float): Vector3f {
        val figure = ShowcaseCloth.capedFigure(PrefabsGenerator(mockk(relaxed = true), loadAssets = false), Vector3f())
        val james = loader.loadModel("assets/Models/james.glb")
        return Demo(figure.modelled(james), ShowcaseCloth.CAPE_SLOT, windSpeed).freeEdge()
    }

    @Test
    fun ShowcaseCloth_FlagHangsInACalmAndFliesDownwindInAStorm() {
        ShowcaseCloth.writeFiles(project)
        val steps = listOf(WindField.CALM, WindField.BREEZE, WindField.STORM).map(::flag)
        val reach = steps.map { it.dot(downwind) }

        assertTrue(reach[0] < 0.5f * FLAG_LENGTH && steps[0].y < -0.5f * FLAG_LENGTH, "calm: $steps")
        assertTrue(reach[1] > reach[0] + 0.15f, "a breeze lifts it: $steps")
        assertTrue(reach[2] > 0.85f * FLAG_LENGTH, "a storm stretches it out: $steps")
    }

    @Test
    fun ShowcaseCloth_CapeHangsBehindTheFigureAndBlowsAwayFromItInAStorm() {
        ShowcaseCloth.writeFiles(project)
        val steps = listOf(WindField.CALM, WindField.BREEZE, WindField.STORM).map(::cape)
        val reach = steps.map { it.dot(downwind) }

        assertTrue(steps[0].y < -0.9f && reach[0] in -0.1f..0.35f, "calm: $steps")
        assertTrue(reach[1] > reach[0] + 0.05f, "a breeze moves it: $steps")
        assertTrue(reach[2] > 0.6f, "a storm lifts it: $steps")
    }

    @Test
    fun ShowcaseCloth_EveryItemModelIsOneOfTheTemplatesOwnFiles() {
        ShowcaseCloth.writeFiles(project)
        val missing = ShowcaseCloth.OWNED_FILES.filterNot { File(project, it).isFile }
        assertEquals(emptyList<String>(), missing)
        val models = ShowcaseCloth.items().mapNotNull { it.equip?.model }
        assertTrue(models.all { it in ShowcaseCloth.OWNED_FILES }, "$models")
    }
}
