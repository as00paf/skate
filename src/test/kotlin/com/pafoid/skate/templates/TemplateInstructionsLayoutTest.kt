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
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiActions
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.templates.showcase.FeatureShowcase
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
 * The "how to play" panel names a binding for every action it lists, also in a project the Feature Showcase
 * was added to (the run lane's pack), and no other visible widget of the first scene lies under it at the usual
 * aspect ratios.
 */
class TemplateInstructionsLayoutTest {

    private val dir: File = Files.createTempDirectory("skate-instructions-layout").toFile()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val assets = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } answers { `3dModel`(firstArg(), skeleton = Skeleton(Bone(0, "root"), 1)) }
        every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
        every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
    }
    private val prefabs = PrefabsGenerator(mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets })
    private val gameTemplates = TemplateRegistry.ids().filter { it != EmptyTemplate.ID }

    @AfterTest
    fun cleanUp() {
        runCatching { dir.deleteRecursively() }
    }

    private fun create(templateId: String): Pair<File, Scene> {
        val name = "P_${templateId.replace('-', '_')}"
        ProjectCreator(Serializer(), author = { VcsAuthor("Test", "test@example.com") })
            .create(name, dir, NewProjectSettings(templateId, copyEngineDefaults = false, versionControl = false), prefabs).getOrThrow()
        val projectDir = File(dir, name)
        val sceneFile = File(projectDir, "Scenes/${TemplateRegistry.require(templateId).sceneNames.first()}.scene")
        val serializer = Serializer(AssetPaths().apply { projectRoot = projectDir })
        return projectDir to assertNotNull(serializer.decodeFile<Scene?>(FileKind.SCENE, sceneFile.readText()), templateId)
    }

    /** The actions of a playing project: the engine's code actions, then the project's file. */
    private fun actionMap(projectDir: File): ActionMap = ActionMap().also { map ->
        UiActions.bindDefaults(map)
        CharacterActions.register(map)
        SkateActions.register(map)
        val issues = ProjectActions(map, readText = { File(projectDir, it).takeIf(File::isFile)?.readText() })
            .apply { load(ProjectActionSet.DEFAULT_PATH) }.issues
        assertEquals(emptyList(), issues)
    }

    private fun assertEveryPlaceholderResolves(label: String, projectDir: File, instructions: TemplateInstructions) {
        val map = actionMap(projectDir)
        for (locale in listOf("en", "fr")) {
            val strings = StringManager(logger, logSource = "game").also { it.addStrings(Assets.Strings.GAME_STRINGS) }
            assertTrue(ProjectStrings.load(strings, projectDir), label)
            strings.setLocale(locale)
            val lookup = { key: String -> if (strings.hasString(key)) strings.getString(key) else null }
            for (scheme in listOf(InputScheme.KEYBOARD_MOUSE, InputScheme.GAMEPAD)) {
                val placeholders = ActionPlaceholders({ map }, { scheme }, lookup, { locale })
                for (line in instructions.allLines) {
                    val shown = placeholders.expand(strings.getString(Instructions.lineKey(line.id)))
                    assertTrue(!shown.contains(ActionPlaceholders.PREFIX), "$label $locale $scheme: '$shown'")
                }
            }
        }
    }

    @Test
    fun aSkateProject_WithTheShowcaseAdded_StillResolvesTheToggle() {
        // The run lane's pack: a skate project, then the Feature Showcase written into it (DefaultScenesFixture)
        val (projectDir, _) = create(SkateGameTemplate.ID)
        addShowcaseFiles(TemplateContext(projectDir, projectDir.name, NewProjectSettings()))
        val actions = ProjectActionSet.fromJson(File(projectDir, ProjectActionSet.DEFAULT_PATH).readText())
        assertNotNull(actions.action(Instructions.TOGGLE_ACTION), "the toggle was dropped")
        FeatureShowcase.inputActions().actions.forEach { assertNotNull(actions.action(it.id), it.id) }
        assertEveryPlaceholderResolves("skate+showcase", projectDir, SkateGameTemplate.instructions)
    }

    @Test
    fun everyTemplate_ResolvesEveryPlaceholderOfItsInstructions() {
        for (id in gameTemplates) {
            val (projectDir, _) = create(id)
            assertEveryPlaceholderResolves(id, projectDir, TemplateRegistry.require(id).instructions!!)
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    /** A widget that draws something: any UI component but the element and canvas, and text with a key. */
    private fun drawn(go: GameObject): Boolean = go.components.any { c ->
        when (c) {
            is UITextComponent -> c.key.isNotEmpty()
            is UIElementComponent, is UICanvasComponent -> false
            else -> c::class.simpleName.orEmpty().startsWith("UI")
        }
    }

    /** Screen rects of the visible, drawn widgets under [go] (hidden subtrees skipped). */
    private fun widgets(go: GameObject, scale: Float, out: MutableList<Pair<String, UiRectF>>) {
        val element = go.getComponent<UIElementComponent>()
        if (element != null && !element.visible) return
        if (element != null && drawn(go)) {
            val r = element.rect
            out += go.name to UiRectF(r.x * scale, r.y * scale, r.w * scale, r.h * scale)
        }
        go.children.forEach { widgets(it, scale, out) }
    }

    private fun intersects(a: UiRectF, b: UiRectF) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom

    @Test
    fun noOtherWidget_LiesUnderThePanel_At16by9_16by10_4by3_And21by9() {
        val screens = listOf(UiScreenSize(1920, 1080), UiScreenSize(1920, 1200), UiScreenSize(1440, 1080), UiScreenSize(2560, 1080))
        for (id in gameTemplates) {
            val (_, scene) = create(id)
            val canvases = scene.children.filter { it.getComponent<UICanvasComponent>()?.visible == true }
            for (screen in screens) {
                val layout = UiLayoutSystem(screen = { screen })
                canvases.forEach { layout.layoutCanvas(it, screen) }
                val panelCanvas = canvases.single { it.name == Instructions.CANVAS }
                val panelGo = panelCanvas.children.single { it.name == Instructions.PANEL }
                val scale = panelCanvas.getComponent<UICanvasComponent>()!!.scale
                val panel = panelGo.getComponent<UIElementComponent>()!!.rect.let { UiRectF(it.x * scale, it.y * scale, it.w * scale, it.h * scale) }
                assertTrue(panel.x >= 0f && panel.y >= 0f && panel.right <= screen.width && panel.bottom <= screen.height, "$id $screen: panel $panel off screen")
                val others = ArrayList<Pair<String, UiRectF>>()
                canvases.filter { it !== panelCanvas }.forEach { c -> widgets(c, c.getComponent<UICanvasComponent>()!!.scale, others) }
                val under = others.filter { (_, r) -> r.w > 0f && r.h > 0f && intersects(r, panel) }
                assertEquals(emptyList(), under.map { it.first }, "$id ${screen.width}x${screen.height}: under the panel $panel: $under")
            }
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}
