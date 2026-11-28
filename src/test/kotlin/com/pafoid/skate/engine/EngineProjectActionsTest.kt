package com.pafoid.skate.engine

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.game.samples.FeatureShowcase
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.lwjgl.glfw.GLFW.GLFW_KEY_P
import org.lwjgl.glfw.GLFW.GLFW_PRESS
import org.lwjgl.glfw.GLFW.GLFW_RELEASE
import java.io.File

/**
 * ECS-26: the Feature Showcase's `showcase.ping` (P) never fired because the engine built its InputSystem without a
 * project text loader. This goes through the real wiring: [Engine.createInputSystem] -> AssetsManager.readText ->
 * ProjectActions, with keys sent through the real GLFW key callback of the engine's InputProvider.
 */
class EngineProjectActionsTest {
    private val engine = Engine()
    private val scene = Scene("Level")

    private fun inputSystem(): InputSystem = engine.createInputSystem().also { system ->
        input = system
        engine.systemManager.addSystem(system)
        engine.systemManager.start()
        engine.systemManager.loadScene(scene)
    }

    private lateinit var input: InputSystem

    /**
     * One frame in Engine order (systems, then the listeners' end of frame), with a reader querying the ping every
     * frame like the showcase's ShowcaseInput.kts. Returns whether the ping was pressed this frame.
     */
    private fun frame(): Boolean {
        engine.systemManager.update(1f / 60f)
        val pressed = input.reader.wasActionPressed(FeatureShowcase.PING_ACTION)
        engine.inputProvider.endFrame()
        return pressed
    }

    private fun press() = engine.inputProvider.keyListener.keyCallback(0L, GLFW_KEY_P, 0, GLFW_PRESS, 0)
    private fun release() = engine.inputProvider.keyListener.keyCallback(0L, GLFW_KEY_P, 0, GLFW_RELEASE, 0)

    private fun showcaseMappings() = InputMappings(actionsPath = ProjectActionSet.DEFAULT_PATH)

    @Test
    fun ProjectAction_FromTheProjectFolder_IsPressedOnItsKey(@TempDir dir: File) {
        FeatureShowcase.writeInputActions(dir)
        engine.assetsManager.paths.projectRoot = dir
        inputSystem()
        input.mappings = showcaseMappings() // the editor: project folder set, then the mappings applied
        scene.isRunning = true
        frame()

        press()
        assertTrue(frame(), "P fires the project action")
        assertFalse(frame(), "held is not a new press")

        release()
        assertFalse(frame())
        press()
        assertTrue(frame(), "a second press fires again")
    }

    @Test
    fun MappingsAppliedBeforeTheProjectCanBeRead_LoadWhenPlayStarts(@TempDir dir: File) {
        inputSystem()
        input.mappings = showcaseMappings() // no project mounted yet (the exported game mounts its pack afterwards)
        assertTrue(input.projectActions.loadPending)

        FeatureShowcase.writeInputActions(dir)
        engine.assetsManager.paths.projectRoot = dir
        scene.isRunning = true
        frame()
        assertFalse(input.projectActions.loadPending)

        press()
        assertTrue(frame(), "the action loaded on Play start")
    }

    @Test
    fun ReloadProjectActions_PicksUpAChangedProject(@TempDir first: File, @TempDir second: File) {
        engine.assetsManager.paths.projectRoot = first
        inputSystem()
        input.mappings = showcaseMappings()
        assertNull(input.actionMap.definition(FeatureShowcase.PING_ACTION), "the first project has no actions file")

        FeatureShowcase.writeInputActions(second)
        engine.assetsManager.paths.projectRoot = second
        input.reloadProjectActions()
        scene.isRunning = true
        frame()

        press()
        assertTrue(frame())
    }
}
