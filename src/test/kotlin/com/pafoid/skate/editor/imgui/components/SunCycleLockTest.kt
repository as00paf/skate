package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.SetComponentEnabledCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.systems.DayNightCycleSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateContext
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** EDT-139: the inspector locks the sun's colour, intensity and direction while the Day/Night cycle drives them. */
class SunCycleLockTest {
    @TempDir
    lateinit var dir: File

    /** The skate game's MainScene, as a new project gets it: Day/Night cycle on, a "Sun" entity. */
    private fun mainScene(): Scene = SkateGameTemplate.buildScenes(
        TemplateContext(dir, "G", NewProjectSettings(SkateGameTemplate.ID)),
        mockk<PrefabsGenerator>(relaxed = true),
    ).single()

    private fun Scene.cycle() = getComponent<DayNightCycleComponent>()!!

    @Test
    fun mainSceneSun_IsDrivenByTheEnabledCycle() {
        val scene = mainScene()
        assertEquals(SkateGameTemplate.SCENE_NAME, scene.name)
        val sun = SceneSun.of(scene)!!

        assertSame(scene.cycle(), sun.drivingDayNightCycle())
    }

    @Test
    fun otherDirectionalLight_IsNotLocked() {
        val scene = mainScene()
        val other = DirectionalLightComponent()
        scene.addChild(GameObject("Fill").addComponent(other))

        assertNull(other.drivingDayNightCycle())
    }

    @Test
    fun disabledCycle_UnlocksTheSun_AndUndoLocksItAgain() {
        val scene = mainScene()
        val sun = SceneSun.of(scene)!!
        val disable = SetComponentEnabledCommand(scene.cycle(), false)

        disable.execute()
        assertNull(sun.drivingDayNightCycle())

        disable.undo()
        assertSame(scene.cycle(), sun.drivingDayNightCycle())
    }

    @Test
    fun sceneWithoutCycle_OrDetachedLight_IsNotLocked() {
        val scene = Scene("NoCycle")
        val sun = DirectionalLightComponent()
        scene.addChild(SceneSun.create(sun))
        assertNull(sun.drivingDayNightCycle())

        assertNull(DirectionalLightComponent().drivingDayNightCycle())
    }

    @Test
    fun afterDisableCycle_SunEditsStick_AfterUndo_TheCycleOverwritesThem() {
        val scene = mainScene()
        val sun = SceneSun.of(scene)!!
        val system = DayNightCycleSystem().also { it.init(scene) }
        val disable = SetComponentEnabledCommand(scene.cycle(), false)

        disable.execute()
        sun.intensity = 0.25f
        sun.color.set(1f, 0f, 0f)
        system.update(1f)
        assertEquals(0.25f, sun.intensity)
        assertEquals(1f, sun.color.x)
        assertEquals(0f, sun.color.y)

        disable.undo()
        system.update(1f)
        assertEquals(1f, sun.intensity, 1e-4f, "noon: the cycle drives the sun again")
    }
}
