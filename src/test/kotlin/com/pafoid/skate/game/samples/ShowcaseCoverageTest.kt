package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateContext
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

/** Components with no scene demo, each with the reason. */
private val EXCLUDED = mapOf(
    ComponentType.MOTION_INTENT to "runtime only: the character systems add and consume it, nothing is saved",
    ComponentType.NATIVE_SCRIPT to "Kotlin lambdas set from code, not saved data; scenes use ScriptComponent (.kts)",
    ComponentType.VEHICLE_WHEEL to "the toy car is one unevenly scaled box; the Racing template's car shows it (TLG-58, RacingTemplateTest)",
    ComponentType.SWIM to "swimming needs a basin deeper than the Nature pool (1.5 m): TLG adds it in GPL-29 slice t1",
    ComponentType.NAVIGATION to "nothing to see until agents walk on it (GPL-74b); the showcase's [AI] area places it with them (GPL-74 slice TLG-a)",
    ComponentType.NAV_AGENT to "the showcase's [AI] area (GPL-74 slice TLG-a) places agents with their Navigation",
    ComponentType.AI to "the showcase's [AI] area (GPL-74 slice TLG-a) places the patrol guard and the Rusher",
    ComponentType.SPRITE_RENDERER to "2D sprite pipeline (Renderable2D): the showcase is a 3D scene; no sample uses it yet (docs/samples.md, missing)",
).keys

/**
 * Every engine component an editor user can add appears in the Feature Showcase or in the Skate Game scene
 * (the skater, its HUD and its park), or is listed in [EXCLUDED] with the reason. A new component fails this test
 * until it has a demo or a reason, which is the "no gaps" coverage list of docs/samples.md.
 */
class ShowcaseCoverageTest {
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val engine = mockk<Engine>(relaxed = true).also {
        every { it.assetsManager } returns assets
        every { it.logger } returns LoggerService()
    }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }

    private fun classesIn(scene: Scene): Set<Class<*>> {
        fun walk(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap { walk(it) }
        return (scene.components + scene.children.flatMap { walk(it) }.flatMap { it.components }).map { it.javaClass }.toSet()
    }

    @Test
    fun ShowcaseCoverage_EveryAddableComponentHasADemoOrAReason() {
        val showcase = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val dir = Files.createTempDirectory("coverage").toFile()
        val skate = SkateGameTemplate.buildScenes(TemplateContext(dir, "G", NewProjectSettings(SkateGameTemplate.ID)), prefabs).single()
        val shown = classesIn(showcase) + classesIn(skate)

        val gaps = ComponentType.values().filter { it.addable }
            .mapNotNull { type -> type.instantiate()?.javaClass?.takeIf { it !in shown && type !in EXCLUDED } }
            .map { it.simpleName }
        dir.deleteRecursively()
        assertTrue(gaps.isEmpty(), "components with no showcase demo and no reason: $gaps")
    }
}
