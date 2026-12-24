package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.MotionIntent
import com.pafoid.skate.engine.ecs.components.NativeScriptComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriveComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.ui.skills.SkillBarComponent
import com.pafoid.skate.engine.ui.skills.SkillTreeComponent
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateContext
import com.pafoid.skate.templates.pathEchoAssets
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

private val EXCLUDED = mapOf(
    MotionIntent::class to "runtime only: the character systems add and consume it, nothing is saved",
    NativeScriptComponent::class to "Kotlin lambdas set from code, not saved data; scenes use ScriptComponent (.kts)",
    VehicleDriveComponent::class to "the Racing template's car has it (RacingCarFiguresTest)",
    VehicleWheelComponent::class to
        "the toy car is one unevenly scaled box; the Racing template's car shows it (TLG-58, RacingTemplateTest)",
    SwimComponent::class to
        "swimming needs a basin deeper than the Nature pool (1.5 m): TLG adds it in GPL-29 slice t1",
    ClothComponent::class to
        "on its own it draws nothing; the showcase flag and cape are cloth items, so the component comes with the " +
        "garment at runtime (FeatureShowcaseClothTest)",
    WalletComponent::class to "the currency demo room is GPL-89f (SMP): merchants and chests carrying wallets",
    SkillsComponent::class to "the skills area of the Showcase is GPL-97 slice 97l (SMP), after the Skills window",
    SkillTreeComponent::class to "the Showcase's Skills station shows it (SMP-62)",
    SkillBarComponent::class to "the Showcase's Skills station shows it (SMP-62)",
    ProjectileComponent::class to "runtime only: the weapon system spawns it with each projectile shot",
    CloudLayerComponent::class to
        "the showcase cloud demo is its own slice (SMP-59), after the flat layer lands",
    SpriteRenderer::class to
        "2D sprite pipeline (Renderable2D): the showcase is a 3D scene; no sample uses it yet " +
        "(docs/samples.md, missing)",
).keys

/** A new component fails this test until it has a demo or a reason: the coverage list of docs/samples.md. */
class ShowcaseCoverageTest {
    private val assets = pathEchoAssets()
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

        val gaps = ComponentRegistry.builtIn.filter { it.addable && it.type.java !in shown && it.type !in EXCLUDED }
            .map { it.type.java.simpleName }
        dir.deleteRecursively()
        assertTrue(gaps.isEmpty(), "components with no showcase demo and no reason: $gaps")
    }
}
