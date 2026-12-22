package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CameraFov
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenSize
import org.joml.Matrix4f
import org.joml.Vector3f
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val MIN_GAP = 8f

class TetrisPhoneLayoutTest {
    private val dir: File = Files.createTempDirectory("skate-tetris-phone").toFile()
    private val scenes = TetrisTemplate.buildScenes(
        TemplateContext(dir, "Tetris", NewProjectSettings()), prefabsOver(pathEchoAssets()),
    )
    private val phones = listOf(
        UiScreenSize(1920, 1080), UiScreenSize(2160, 1080), UiScreenSize(2244, 1008), UiScreenSize(2400, 1080),
        UiScreenSize(2532, 1170), UiScreenSize(2560, 1080),
    )

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun scene(name: String) = scenes.first { it.name == name }

    private fun all(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap(::all)

    private fun find(root: GameObject, name: String) = all(root).first { it.name == name }

    private inline fun <reified T : Component> GameObject.required(): T =
        requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

    private fun rects(scene: Scene, canvas: String, screen: UiScreenSize): Map<String, UiRectF> {
        val root = find(scene, canvas)
        UiLayoutSystem(screen = { screen }).layoutCanvas(root, screen)
        val scale = root.required<UICanvasComponent>().scale
        return all(root).filter { it.getComponent<UIElementComponent>() != null }.associate {
            val r = it.required<UIElementComponent>().rect
            it.name to UiRectF(r.x * scale, r.y * scale, r.w * scale, r.h * scale)
        }
    }

    private fun screenEdge(scene: Scene, box: String, side: Float, screen: UiScreenSize, lens: UiScreenSize): Float {
        val camera = find(scene, "Camera").required<CameraComponent>()
        camera.viewportWidth = lens.width
        camera.viewportHeight = lens.height
        val eye = find(scene, "Camera").required<Transform>().translation
        val at = find(scene, box).required<Transform>()
        val projection = CameraFov.projection(camera, Matrix4f())
        val edges = listOf(-1f, 1f).map { depth ->
            val point = Vector3f(at.translation).add(side * at.scale.x, 0f, depth * at.scale.z).sub(eye)
            (projection.transformProject(point).x + 1f) / 2f * screen.width
        }
        return if (side > 0f) edges.max() else edges.min()
    }

    private fun overlap(a: UiRectF, b: UiRectF) = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom

    @Test
    fun TetrisHud_CardsClearTheWellsWalls_AtPhoneRatios_AlsoWithTheCamerasDefaultRatio() {
        val game = scene(TetrisTemplate.SCENE_NAME)
        for (screen in phones) {
            val hud = rects(game, "Hud", screen)
            for (lens in listOf(screen, UiScreenSize(1920, 1080))) {
                val label = "${screen.width}x${screen.height}, camera ${lens.width}x${lens.height}"
                val right = screenEdge(game, "WallRight", 1f, screen, lens)
                val left = screenEdge(game, "WallLeft", -1f, screen, lens)
                val best = hud.getValue("BestPanel")
                val stats = hud.getValue("StatsPanel")
                assertTrue(best.x >= right + MIN_GAP, "$label: BEST at ${best.x}, the wall ends at $right")
                assertTrue(stats.right <= left - MIN_GAP, "$label: SCORE ends at ${stats.right}, the wall is at $left")
            }
        }
    }

    @Test
    fun TetrisHud_TheRightColumnIsCentredOnTheNextBox_AndClearOfTheTouchPad() {
        val game = scene(TetrisTemplate.SCENE_NAME)
        for (screen in phones) {
            val hud = rects(game, "Hud", screen)
            val pad = rects(game, "TouchPad", screen).filterKeys { it in TetrisTemplate.TOUCH_BUTTONS }
            val left = screenEdge(game, "NextFrame", -1f, screen, screen)
            val right = screenEdge(game, "NextFrame", 1f, screen, screen)
            for (name in listOf("BestPanel", "NextLabel")) {
                assertEquals((left + right) / 2f, hud.getValue(name).centerX, 6f, "$name at $screen")
            }
            assertEquals(TetrisTemplate.TOUCH_BUTTONS.size, pad.size)
            val cards = listOf("BestPanel", "StatsPanel").map(hud::getValue)
            val under = pad.filterValues { button -> cards.any { overlap(it, button) } }
            assertEquals(emptySet(), under.keys, "$screen")
        }
    }

    @Test
    fun TetrisMenu_TheTouchHelpIsOnScreen_AndCoversNoMenuWidget() {
        val menu = scene(TetrisTemplate.MENU_SCENE)
        for (screen in phones + UiScreenSize(1620, 1080)) {
            val help = rects(menu, TetrisTemplate.TOUCH_HELP, screen)
            val panel = help.getValue("TouchHelpPanel")
            assertTrue(panel.x >= 0f && panel.y >= 0f, "$screen: $panel")
            assertTrue(panel.right <= screen.width && panel.bottom <= screen.height, "$screen: $panel")
            val last = help.getValue("TouchHelpLine_${TetrisTemplate.TOUCH_HELP_LINES.lastIndex}")
            assertTrue(last.bottom <= panel.bottom, "$screen: the last line ends under the panel")
            val under = rects(menu, "MenuUi", screen).filterValues { overlap(it, panel) }
            assertEquals(emptySet(), under.keys, "$screen")
        }
    }

    @Test
    fun TetrisTouchHints_NameNoInputAction_InEnglishAndFrench() {
        val keys = TetrisTemplate.TOUCH_HELP_LINES + listOf("tetris.paused.touch", "tetris.gameover.hint.touch")
        for (key in keys) {
            val (en, fr) = TetrisTemplate.STRINGS.getValue(key)
            assertTrue("{action:" !in en && "{action:" !in fr, "$key names a key: '$en' / '$fr'")
            assertTrue(en != fr, "$key is not translated")
        }
    }
}
