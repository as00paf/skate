package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.showcase.FeatureShowcase
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** A headless session runs the engine's input system, so binding and project-action edits work from tools. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HeadlessInputSystemTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-headless-input").toFile()
    private val projectFile: File = run {
        val engine = Engine()
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Input", dir, settings, PrefabsGenerator(engine, loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val input: InputSystem by lazy {
        session.engine.systemManager.getSystem<InputSystem>() ?: error("the headless session runs no input system")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun Headless_RegistersTheBuiltInActions() {
        val map = input.actionMap
        assertNotNull(map.definition(UiNavigationActions.CONFIRM), "UI navigation")
        CharacterActions.ids.forEach { assertNotNull(map.definition(it), "character action $it") }
        assertNotNull(map.definition(Interaction.ACTION), "the interact action")
        assertTrue(map.bindings(CharacterActions.JUMP).isNotEmpty(), "built-in actions keep their default bindings")
    }

    @Test
    fun Headless_AppliesTheProjectsMappingsAndLoadsItsActions() {
        assertSame(session.project.gameplaySettings.inputMappings, input.mappings)
        assertFalse(input.projectActions.loadPending, "the project folder is mounted before the mappings apply")
        assertTrue(input.projectActions.current.actions.any { it.id == FeatureShowcase.PING_ACTION }, "${input.projectActions.current.actions}")
        assertNotNull(input.actionMap.definition(FeatureShowcase.PING_ACTION), "project actions are defined on the map")
    }
}
