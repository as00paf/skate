package com.pafoid.skate.templates

import com.pafoid.skate.editor.vcs.VcsAuthor
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.scheme
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every game template's new project shows a "how to play" panel in its first scene, read back from the written scene,
 * string tables and actions file: the goal and one line per control, naming the current bindings for the keyboard and
 * for the gamepad, in English and in French.
 */
class TemplateInstructionsTest {

    private val dir: File = Files.createTempDirectory("skate-instructions").toFile()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
    private val font = SdfFont(Texture(1, 1, 1, 4), SdfFont.generate(null))
    private val gameTemplates = TemplateRegistry.ids().filter { it != EmptyTemplate.ID }

    @AfterTest
    fun cleanUp() {
        runCatching { dir.deleteRecursively() }
    }

    private class Created(val projectDir: File, val scene: Scene, val actions: ProjectActionSet)

    private fun create(templateId: String): Created {
        val name = "P_${templateId.replace('-', '_')}"
        ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create(name, dir, NewProjectSettings(templateId, copyEngineDefaults = false, versionControl = false), prefabs).getOrThrow()
        val projectDir = File(dir, name)
        val template = TemplateRegistry.require(templateId)
        val sceneFile = File(projectDir, "Scenes/${template.sceneNames.first()}.scene")
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        val scene = assertNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, sceneFile.readText()), templateId)
        val actions = ProjectActionSet.fromJson(File(projectDir, ProjectActionSet.DEFAULT_PATH).readText())
        return Created(projectDir, scene, actions)
    }

    private fun all(root: GameObject): List<GameObject> = listOf(root) + root.children.flatMap(::all)

    /** The actions of a playing project: the engine's code actions, then the project's file. */
    private fun actionMap(created: Created): ActionMap = ActionMap().also { map ->
        UiActions.bindDefaults(map)
        CharacterActions.register(map)
        SkateActions.register(map)
        val issues = ProjectActions(map, readText = { File(created.projectDir, it).takeIf(File::isFile)?.readText() })
            .apply { load(ProjectActionSet.DEFAULT_PATH) }.issues
        assertEquals(emptyList(), issues)
    }

    @Test
    fun everyGameTemplate_HasInstructions() {
        assertEquals(emptyList(), gameTemplates.filter { TemplateRegistry.require(it).instructions == null })
    }

    @Test
    fun theFirstScene_HasThePanel_WhoseLinesNameTheBindingsOfEachScheme_InEnglishAndFrench() {
        for (id in gameTemplates) {
            val created = create(id)
            val instructions = TemplateRegistry.require(id).instructions!!
            val canvas = assertNotNull(created.scene.children.singleOrNull { it.name == Instructions.CANVAS }, "$id panel")
            val texts = all(canvas).mapNotNull { go -> go.getComponent<UITextComponent>()?.takeIf { it.key.isNotEmpty() }?.let { go.name to it.key } }.toMap()
            assertEquals(
                listOf(Instructions.TITLE, Instructions.GOAL) + instructions.allLines.map { Instructions.lineName(it.id) },
                texts.keys.toList(), id,
            )
            val controller = created.scene.children.single { it.name == Instructions.CONTROLLER }
            val script = File(controller.getComponent<ScriptComponent>()!!.path).let { if (it.isAbsolute) it else File(created.projectDir, it.path) }
            assertTrue(script.isFile && script.name == Instructions.SCRIPT_FILE, "$id script ${script.path}")
            assertTrue(created.actions.actions.any { it.id == Instructions.TOGGLE_ACTION }, "$id toggle action")

            val map = actionMap(created)
            val screen = UiScreenSize(1920, 1080)
            UiLayoutSystem(screen = { screen }).layoutCanvas(canvas, screen)
            val scale = canvas.getComponent<UICanvasComponent>()!!.scale
            val rows = all(canvas).filter { it.getComponent<UITextComponent>()?.key?.isNotEmpty() == true }
            for (locale in listOf("en", "fr")) {
                val strings = StringManager(logger, logSource = "game").also { it.addStrings(Assets.Strings.GAME_STRINGS) }
                assertTrue(ProjectStrings.load(strings, created.projectDir), id)
                strings.setLocale(locale)
                val lookup = { key: String -> if (strings.hasString(key)) strings.getString(key) else null }
                for (scheme in listOf(InputScheme.KEYBOARD_MOUSE, InputScheme.GAMEPAD)) {
                    val placeholders = ActionPlaceholders({ map }, { scheme }, lookup, { locale })
                    texts.values.forEach { key -> assertTrue(strings.hasString(key), "$id $locale $key") }
                    for (row in rows) {
                        val t = row.getComponent<UITextComponent>()!!
                        val shown = placeholders.expand(strings.getString(t.key))
                        val width = row.getComponent<UIElementComponent>()!!.rect.w * scale
                        assertTrue(font.measure(shown, t.fontSize * scale) <= width, "$id $locale $scheme: too wide for the panel: '$shown'")
                    }
                    for (line in instructions.allLines) {
                        val shown = placeholders.expand(strings.getString(Instructions.lineKey(line.id)))
                        assertTrue(shown.isNotBlank() && !shown.contains(ActionPlaceholders.PREFIX), "$id $locale $scheme: $shown")
                        for (action in line.actions) {
                            val bindings = map.bindings(action)
                            val names = bindings.filter { it.scheme() == scheme }.ifEmpty { bindings }
                                .map { BindingNames.of(it, directional = true).resolve(lookup) }
                            assertTrue(names.isNotEmpty() && names.all { it in shown }, "$id $locale $scheme $action: '$shown' lacks $names")
                        }
                    }
                }
            }
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    @Test
    fun frenchLines_DifferFromEnglish_AndKeepThePlaceholders() {
        for (id in gameTemplates) {
            val instructions = TemplateRegistry.require(id).instructions!!
            val en = instructions.strings(fr = false).associate { it.substringBefore('=') to it.substringAfter('=') }
            val fr = instructions.strings(fr = true).associate { it.substringBefore('=') to it.substringAfter('=') }
            assertEquals(en.keys, fr.keys, id)
            val placeholder = Regex("""\{action:[^}]+}""")
            en.forEach { (key, text) ->
                assertEquals(placeholder.findAll(text).map { it.value }.toList(), placeholder.findAll(fr.getValue(key)).map { it.value }.toList(), "$id $key")
            }
            assertTrue(en.getValue(Instructions.GOAL_KEY) != fr.getValue(Instructions.GOAL_KEY), id)
        }
    }

    @Test
    fun withToggle_AddsTheToggleOnce() {
        val instructions = MarbleRunTemplate.instructions
        val once = instructions.withToggle(MarbleRunTemplate.inputActions)
        assertEquals(MarbleRunTemplate.inputActions.actions + Instructions.TOGGLE, once.actions)
        assertEquals(once, instructions.withToggle(once))
    }
}
