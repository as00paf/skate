package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FovAxis
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiInsets
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenMatch
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.templates.pathEchoAssets
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Screen ratios station, on the showcase saved and loaded back: its corner HUD stays inside the
 * root rect (safe area, max 21:9) and its EXPAND panel stays whole on a phone (9:19.5) and on 32:9; its FIT camera
 * keeps the board framed on both; the toolbar button shows and hides both canvases.
 */
class FeatureShowcaseRatiosTest {

    private val scene: Scene = run {
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.assetsManager } returns pathEchoAssets()
            every { it.logger } returns LoggerService()
        }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P/Assets/" }
        val serializer = Serializer()
        val built = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
        val text = serializer.encodeFile(FileKind.SCENE, built)
        serializer.decodeFile<Scene>(FileKind.SCENE, text)
    }

    private fun obj(name: String): GameObject = scene.demoObjects().single { it.name == name }

    /** The editor's phone presets inset 44 px on the notch's edge; the ultrawide has none. */
    private val screens = listOf(
        "9:19.5 (notch on top)" to UiScreenSize(1080, 2340, UiInsets(top = 44)),
        "19.5:9 (notch on the left)" to UiScreenSize(2340, 1080, UiInsets(left = 44)),
        "32:9" to UiScreenSize(3840, 1080),
        "16:9" to UiScreenSize(1920, 1080),
    )

    private fun layout(canvasGo: GameObject, size: UiScreenSize): UICanvasComponent {
        UiLayoutSystem({ size }).layoutCanvas(canvasGo, size)
        return canvasGo.getComponent<UICanvasComponent>()!!
    }

    private fun element(canvasGo: GameObject, name: String): UiRectF =
        canvasGo.getAllChildren().single { it.name == name }.getComponent<UIElementComponent>()!!.rect

    private fun inside(inner: UiRectF, outer: UiRectF, eps: Float = 0.01f) =
        inner.x >= outer.x - eps && inner.y >= outer.y - eps &&
            inner.right <= outer.right + eps && inner.bottom <= outer.bottom + eps

    /** The screen minus its safe area, in the canvas's units. */
    private fun safeRect(canvas: UICanvasComponent, size: UiScreenSize): UiRectF {
        val s = canvas.scale
        val safe = size.safe
        val w = size.width - safe.left - safe.right
        val h = size.height - safe.top - safe.bottom
        return UiRectF(safe.left / s, safe.top / s, w / s, h / s)
    }

    @Test
    fun RatiosHud_KeepsItsSafeAreaAndMaxAspect_AfterSaveAndLoad() {
        val hud = obj(FeatureShowcase.RATIOS_HUD_CANVAS).getComponent<UICanvasComponent>()!!
        assertTrue(hud.useSafeArea)
        assertEquals(FeatureShowcase.RATIOS_MAX_ASPECT, hud.maxAspect)
        assertFalse(hud.visible, "the station's canvases wait for the toolbar button")
        val panel = obj(FeatureShowcase.RATIOS_PANEL_CANVAS).getComponent<UICanvasComponent>()!!
        assertEquals(UiScreenMatch.EXPAND, panel.screenMatch)
        assertFalse(panel.visible)
        assertEquals(FovAxis.FIT, obj(FeatureShowcase.RATIOS_CAMERA).getComponent<CameraComponent>()!!.fovAxis)
    }

    @Test
    fun RatiosHud_CornersStayInsideTheRootRect_OnAPhoneAndOn32By9() {
        val hudGo = obj(FeatureShowcase.RATIOS_HUD_CANVAS)
        for ((label, size) in screens) {
            val canvas = layout(hudGo, size)
            val root = canvas.rootRect
            assertTrue(inside(root, safeRect(canvas, size)), "$label: root $root leaves the safe area")
            val maxAspect = FeatureShowcase.RATIOS_MAX_ASPECT
            assertTrue(root.w / root.h <= maxAspect + 1e-3f, "$label: root $root is wider than 21:9")
            val corners = FeatureShowcase.RATIOS_CORNERS.map { element(hudGo, it) }
            corners.forEach { c -> assertTrue(inside(c, root), "$label: corner $c leaves the root rect $root") }
            // Each sits in its own corner of the root.
            val (tl, tr, bl) = corners
            val br = corners[3]
            assertEquals(root.x, tl.x, 0.01f, label)
            assertEquals(root.y, tl.y, 0.01f, label)
            assertEquals(root.right, tr.right, 0.01f, label)
            assertEquals(root.bottom, bl.bottom, 0.01f, label)
            assertEquals(root.right, br.right, 0.01f, label)
            assertEquals(root.bottom, br.bottom, 0.01f, label)
            assertTrue(tl.right <= tr.x && tl.bottom <= bl.y, "$label: the corners overlap: $corners")
        }
        // On 32:9 the root is a centred 21:9 band, not the whole screen.
        val wide = layout(hudGo, UiScreenSize(3840, 1080))
        assertEquals(FeatureShowcase.RATIOS_MAX_ASPECT, wide.rootRect.w / wide.rootRect.h, 1e-3f)
        assertEquals(wide.width / 2f, wide.rootRect.x + wide.rootRect.w / 2f, 0.01f)
    }

    @Test
    fun RatiosPanel_StaysWholeInsideTheRootRect_OnAPhoneAndOn32By9() {
        val panelGo = obj(FeatureShowcase.RATIOS_PANEL_CANVAS)
        for ((label, size) in screens) {
            val canvas = layout(panelGo, size)
            val root = canvas.rootRect
            assertTrue(inside(root, safeRect(canvas, size)), "$label: root $root leaves the safe area")
            val panel = element(panelGo, FeatureShowcase.RATIOS_PANEL)
            assertTrue(inside(panel, root), "$label: panel $panel leaves the root rect $root")
            val lines = panelGo.getAllChildren()
                .filter { it.name.startsWith("RatiosPanel") && it.name != FeatureShowcase.RATIOS_PANEL }
            assertEquals(4, lines.size)
            lines.forEach {
                val line = it.getComponent<UIElementComponent>()!!.rect
                assertTrue(inside(line, panel), "$label: ${it.name} $line leaves the panel $panel")
            }
        }
    }

    /** Where [point] lands in normalized device coordinates for the station's camera on a [width] x [height] screen. */
    private fun ndc(width: Int, height: Int, point: Vector3f, axis: FovAxis = FovAxis.FIT): Vector3f {
        val camGo = obj(FeatureShowcase.RATIOS_CAMERA)
        val manager = CameraManager(EventSystem())
        manager.camera = camGo.getComponent<CameraComponent>()!!.copy(fovAxis = axis).apply {
            viewportWidth = width
            viewportHeight = height
        }
        val t = camGo.getComponent<Transform>()!!
        manager.transform = Transform(Vector3f(t.translation), rotation = Vector3f(t.rotation))
            .also { it.worldMatrix.translation(it.translation) }
        manager.update(0f)
        val clip = Vector4f(point, 1f).mul(manager.camera.view).mul(manager.camera.projection)
        assertTrue(clip.w > 0f, "$point is behind the camera")
        return Vector3f(clip.x / clip.w, clip.y / clip.w, clip.z / clip.w)
    }

    private fun boardCorners(): List<Vector3f> {
        val board = obj(FeatureShowcase.RATIOS_BOARD).getComponent<Transform>()!!
        val c = board.translation
        val h = FeatureShowcase.RATIOS_BOARD_HALF
        return listOf(-1f to 1f, 1f to 1f, -1f to -1f, 1f to -1f)
            .map { (sx, sy) -> Vector3f(c.x + sx * h.x, c.y + sy * h.y, c.z + h.z) }
    }

    @Test
    fun RatiosCamera_FitKeepsTheWholeBoardFramed_OnAPhoneAndOn32By9() {
        for ((label, size) in listOf("16:9" to (1920 to 1080), "9:19.5" to (1080 to 2340), "32:9" to (3840 to 1080))) {
            val points = boardCorners().map { ndc(size.first, size.second, it) }
            points.forEach { p -> assertTrue(abs(p.x) < 1f && abs(p.y) < 1f, "$label: board corner $p is off screen") }
            // Framed, not lost in the distance: at least half the screen along one axis.
            val spanX = points.maxOf { it.x } - points.minOf { it.x }
            val spanY = points.maxOf { it.y } - points.minOf { it.y }
            assertTrue(maxOf(spanX, spanY) > 1f, "$label: the board spans only $spanX x $spanY of 2 x 2")
        }
        // Without FIT (fixed vertical FOV) a phone crops the board's sides: the reason the station's camera uses FIT.
        assertTrue(boardCorners().any { abs(ndc(1080, 2340, it, FovAxis.VERTICAL).x) > 1f })
    }

    @Test
    fun RatiosScript_ToolbarButtonShowsThenHidesBothCanvases() {
        val source = FeatureShowcase::class.java
            .getResourceAsStream("/templates/showcase/${FeatureShowcase.RATIOS_SCRIPT}")!!
            .bufferedReader().use { it.readText() }
        val errors = mutableListOf<ScriptError>()
        val station = obj(FeatureShowcase.RATIOS_STATION)
        val script = station.getComponent<ScriptComponent>()!!.also { it.init(station) }
        assertEquals(FeatureShowcase.RATIOS_SCRIPT, script.path.substringAfterLast('/'))
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(KotlinScriptHost()) },
            sceneRoot = { scene },
            onError = { errors += it },
            readSource = { source },
        )
        val button = scene.getAllChildren().single { it.name == FeatureShowcase.RATIOS_BUTTON }
        val canvases = listOf(FeatureShowcase.RATIOS_HUD_CANVAS, FeatureShowcase.RATIOS_PANEL_CANVAS)
            .map { obj(it).getComponent<UICanvasComponent>()!! }
        fun step() = repeat(2) { runtime.update(listOf(script), 1f / 60f) }

        step()
        assertEquals(listOf(false, false), canvases.map { it.visible })
        runtime.postUiClick(button)
        step()
        assertEquals(listOf(true, true), canvases.map { it.visible }, "the first click shows both")
        runtime.postUiClick(scene.getAllChildren().single { it.name == FeatureShowcase.REROLL_BUTTON })
        step()
        assertEquals(listOf(true, true), canvases.map { it.visible }, "another button changes nothing")
        runtime.postUiClick(button)
        step()
        assertEquals(listOf(false, false), canvases.map { it.visible }, "the second click hides both")
        runtime.stop()
        assertEquals(emptyList(), errors)
    }
}
