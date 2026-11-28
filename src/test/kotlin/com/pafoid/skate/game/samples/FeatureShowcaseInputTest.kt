package com.pafoid.skate.game.samples

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.TemplateContext
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** TLG-21: the showcase demos project input actions (INP-11) and ships them as a project asset (AST-48). */
class FeatureShowcaseInputTest {

    @Test
    fun InputActions_DefineThePingActionOnPAndGamepadY_AndLoadWithoutIssues() {
        val set = FeatureShowcase.inputActions()
        val ping = set.action(FeatureShowcase.PING_ACTION)!!
        assertEquals(listOf(ActionBinding.Key(80), ActionBinding.GamepadButton(3)), ping.defaults)

        val codeIds = UiNavigationActions.register(ActionMap()).definitions().mapTo(HashSet()) { it.id }
        val validation = ProjectActionSet.fromJson(set.toJson()).validate(codeIds)
        assertEquals(emptyList(), validation.issues)
        assertEquals(set, validation.valid)
    }

    @Test
    fun Template_WritesTheActionsAsset_ListsIt_AndPointsTheProjectAtIt(@TempDir dir: File) {
        val ctx = TemplateContext(dir, "P", NewProjectSettings(template = FeatureShowcaseTemplate.ID))
        FeatureShowcaseTemplate.writeFiles(ctx)

        val file = File(dir, ProjectActionSet.DEFAULT_PATH)
        assertEquals(FeatureShowcase.inputActions(), ProjectActionSet.fromJson(file.readText()))
        assertTrue(File(ctx.assetsDir, "Scripts/${FeatureShowcase.INPUT_SCRIPT}").isFile)
        assertTrue(ProjectActionSet.DEFAULT_PATH in FeatureShowcaseTemplate.ownFiles)

        val project = Project(name = "P", projectPath = "P.skateproject", defaultScene = "", scenesPath = emptyList())
        FeatureShowcaseTemplate.configure(project)
        assertEquals(ProjectActionSet.DEFAULT_PATH, project.gameplaySettings.inputMappings.actionsPath)
    }

    @Test
    fun InputScript_CountsPressesOfThePingActionInTheLabel() {
        val text = FeatureShowcase::class.java.getResourceAsStream("/samples/showcase/${FeatureShowcase.INPUT_SCRIPT}")!!
            .bufferedReader().use { it.readText() }
        val label = UITextComponent("showcase.input", listOf("0"))
        val root = Scene().apply { addChild(GameObject(FeatureShowcase.INPUT_LABEL).addComponent(label)) }
        var pressed = false
        val input = object : ScriptInput {
            override fun isKeyDown(key: Int) = false
            override fun isKeyPressed(key: Int) = false
            override fun isKeyReleased(key: Int) = false
            override fun isMouseButtonDown(button: Int) = false
            override fun action(name: String) = 0f
            override fun wasActionPressed(name: String) = pressed && name == FeatureShowcase.PING_ACTION
        }
        val errors = mutableListOf<ScriptError>()
        val component = ScriptComponent(FeatureShowcase.INPUT_SCRIPT)
            .also { GameObject("e").apply { addComponent(Transform()); addComponent(it) } }
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) },
            services = ScriptServices(input = input),
            sceneRoot = { root },
            onError = { errors += it },
            readSource = { text },
        )

        runtime.update(listOf(component), 0.1f)
        assertEquals(listOf("0"), label.args)
        pressed = true
        runtime.update(listOf(component), 0.1f)
        runtime.update(listOf(component), 0.1f)
        pressed = false
        runtime.update(listOf(component), 0.1f)

        assertEquals(emptyList(), errors)
        assertEquals(listOf("2"), label.args)
    }
}
