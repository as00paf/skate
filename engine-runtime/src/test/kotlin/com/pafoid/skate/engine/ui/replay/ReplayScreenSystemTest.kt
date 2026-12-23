package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.video.DesktopVideoStore
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.replay.ReplayPlayer
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.replay.SceneReplaySystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.PauseMenuSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiDirection
import com.pafoid.skate.engine.ui.UiFactory
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.engine.ui.isShowing
import org.joml.Matrix4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URI
import kotlin.io.path.createTempDirectory

class ReplayScreenSystemTest {
    private class Walk(private val walked: Transform) : System() {
        override fun update(dt: Float) {
            walked.translation.x += dt
        }
    }

    private val dir = createTempDirectory("replay-screen").toFile()
    private val walked = Transform()
    private val skater = GameObject("Skater").addComponent(walked)
    private val camera = GameObject("Camera").addComponent(Transform()).addComponent(CameraComponent())
    private val hudCanvas = GameObject("Hud").addComponent(UICanvasComponent()).addComponent(UIElementComponent())
    private val scene = level(records = true)
    private val manager = SystemManager()
    private val contexts = InputContextStack.withDefaults()
    private val recording = SceneReplaySystem(activeCamera = { camera })
    private val cameras = ReplayCameraSystem(recording = recording::playback)
    private val passes = FakePasses()
    private var free = Long.MAX_VALUE
    private val video = ReplayVideoExport(passes, { scene.replay === it }, { _, _ -> }, DirectDisk())
    private val pause = PauseMenuSystem(setFrozen = { manager.paused = it }, inputContexts = { contexts })
    private val screen = ReplayScreenSystem(
        pause, video, ReplayScreenSources({ recording }, { cameras }, { contexts }),
    )
    private var frame = UiInputFrame()
    private var size = UiScreenSize(1920, 1080)

    init {
        pause.replay = screen
        video.store = DesktopVideoStore("Game", File(dir, "videos"), File(dir, "cache"), usableSpace = { free })
        listOf(
            Walk(walked), TransformSystem(), recording, ReplayPlayer(), cameras, pause, screen,
            UiLayoutSystem({ size }), UiInputSystem { frame },
        ).forEach(manager::addSystem)
        manager.start()
        manager.loadScene(scene)
        repeat(300) { tick() }
    }

    @AfterEach
    fun cleanUp() {
        video.close()
        dir.deleteRecursively()
    }

    private fun level(records: Boolean) = Scene("Main").apply {
        isRunning = true
        if (records) addComponent(ReplayComponent(seconds = 20f, targetName = "Skater"))
        addChild(skater)
        addChild(camera)
        addChild(hudCanvas)
        addChild(UiFactory.create(UiKind.PAUSE_MENU))
    }

    private fun tick(input: UiInputFrame = UiInputFrame()) {
        frame = input
        manager.update(video.beforeFrame(STEP))
        frame = UiInputFrame()
    }

    private fun root() = checkNotNull(scene.children.firstOrNull { it.name == ReplayScreen.NAME }) { "no screen" }

    private fun find(name: String) = checkNotNull(ReplayScreen.find(root(), name)) { "no $name" }

    private fun elements() = UiTree.elements(if (screen.isOpen) root() else checkNotNull(pause.menu))

    private fun focused(): String? = elements().firstOrNull { it.element.focused }?.go?.name

    private fun press(direction: UiDirection) = tick(UiInputFrame(navigate = setOf(direction)))
    private fun confirm() = tick(UiInputFrame(confirm = true)).also { tick() }
    private fun cancel() = tick(UiInputFrame(cancel = true)).also { tick() }

    private fun goTo(name: String) {
        repeat(MAX_MOVES) { if (focused() != name) press(directionTo(name)) }
        assertEquals(name, focused(), "reached with the arrows")
    }

    private fun directionTo(name: String): UiDirection {
        val elements = elements()
        val from = elements.first { it.element.focused }.element.rect
        val to = elements.first { it.go.name == name }.element.rect
        return when {
            to.y > from.y + 1f -> UiDirection.DOWN
            to.y < from.y - 1f -> UiDirection.UP
            to.x > from.x -> UiDirection.RIGHT
            else -> UiDirection.LEFT
        }
    }

    private fun openScreen() {
        pause.open()
        tick()
        tick()
        goTo(PauseMenu.REPLAY)
        confirm()
    }

    private fun label(name: String) = find(name).getComponent<UIButtonComponent>()?.labelKey

    private fun text(name: String) = checkNotNull(find(name).getComponent<UITextComponent>())

    @Test
    fun PauseMenu_OpensTheReplay_AndClosingItReturnsToTheMenuWithTheGameWhereItWas() {
        val live = walked.translation.x
        openScreen()
        assertEquals(ReplayPage.WATCH, screen.page)
        assertFalse(pause.isOpen)
        assertEquals(ReplayScreen.PLAY, focused())
        repeat(5) { tick() }
        assertTrue(walked.translation.x < live - 1f, "the replay starts at the beginning")

        cancel()
        assertFalse(screen.isOpen)
        assertTrue(pause.isOpen)
        assertEquals(PauseMenu.REPLAY, focused())
        assertNull(scene.replay)
        assertEquals(live, walked.translation.x, 1e-4f)
        assertTrue(scene.children.none { it.name == ReplayScreen.NAME })
        repeat(5) { tick() }
        assertEquals(live, walked.translation.x, 1e-4f, "still paused")
        pause.close()
        tick()
        assertTrue(walked.translation.x > live)
        assertTrue(contexts.isActive(InputContext.GAMEPLAY))
    }

    @Test
    fun ARecordingCutShortByItsMemory_ShowsTheKeptAndTheAskedTime() {
        openScreen()
        assertEquals("replay.time", text(ReplayScreen.TIME).key)
        screen.close()
        pause.close()

        val root = Bone(0, "root", Matrix4f())
        for (i in 1 until CROWD_BONES) root.addChild(Bone(i, "bone$i", Matrix4f()))
        skater.addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, CROWD_BONES))))
        scene.getComponent<ReplayComponent>()?.poseMemoryMb = 1
        manager.loadScene(scene)
        repeat(300) { tick() }
        openScreen()

        assertEquals("replay.time.limited", text(ReplayScreen.TIME).key)
        val (_, kept, asked) = text(ReplayScreen.TIME).args
        assertEquals("20.0", asked)
        assertTrue(kept < "0:03", "kept $kept")
    }

    @Test
    fun ReplayRow_IsMissing_WhenTheSceneRecordsNothing() {
        val silent = level(records = false)
        manager.loadScene(silent)
        silent.isRunning = true
        pause.open()
        assertNull(PauseMenu.find(checkNotNull(pause.menu), PauseMenu.REPLAY))
        screen.open()
        assertFalse(screen.isOpen)
    }

    @Test
    fun Controls_WorkWithNavigationOnly() {
        openScreen()
        confirm()
        assertEquals("replay.play", label(ReplayScreen.PLAY))
        val playback = checkNotNull(scene.replay)

        goTo(ReplayScreen.SPEED)
        confirm()
        assertEquals(2f, playback.speed)
        confirm()
        assertEquals(0.25f, playback.speed)

        press(UiDirection.DOWN)
        goTo(ReplayScreen.MARK_START)
        press(UiDirection.UP)
        press(UiDirection.UP)
        assertEquals(ReplayScreen.TIMELINE, focused())
        repeat(4) { press(UiDirection.RIGHT) }
        val at = playback.time - playback.startTime
        assertTrue(at > 0.9, "the timeline moved to $at")

        press(UiDirection.DOWN)
        press(UiDirection.DOWN)
        goTo(ReplayScreen.MARK_START)
        confirm()
        assertTrue(text(ReplayScreen.CLIP).args.first() != "0:00.0", "${text(ReplayScreen.CLIP).args}")
        goTo(ReplayScreen.CLEAR_MARKS)
        confirm()
        assertEquals("0:00.0", text(ReplayScreen.CLIP).args.first())
    }

    @Test
    fun CameraButton_GoesThroughTheReplayCameras() {
        openScreen()
        goTo(ReplayScreen.CAMERA)
        confirm()
        assertEquals(ReplayCameraMode.FOLLOW, cameras.mode)
        assertEquals("replay.camera.follow", label(ReplayScreen.CAMERA))
        repeat(2) { confirm() }
        assertEquals(ReplayCameraMode.FREE, cameras.mode)
        confirm()
        assertEquals(ReplayCameraMode.GAME, cameras.mode)
    }

    @Test
    fun Hud_IsHiddenUntilShown_AndTheScreenIsNeverInTheVideo() {
        assertTrue(screen.shows(hudCanvas))
        openScreen()
        assertFalse(screen.shows(hudCanvas))
        assertTrue(screen.shows(root()))
        find(ReplayScreen.HUD).getComponent<UIButtonComponent>()?.onClick?.invoke()
        assertTrue(screen.shows(hudCanvas))

        var checked = false
        passes.onStep = {
            assertFalse(screen.shows(root()))
            assertTrue(screen.shows(hudCanvas))
            checked = true
        }
        startExport()
        repeat(4) { tick() }
        assertTrue(checked)
        assertTrue(passes.requests.single().ui)
    }

    @Test
    fun HiddenControls_LeaveTheCameraToThePlayer_AndAnyWayBackShowsThem() {
        openScreen()
        goTo(ReplayScreen.HIDE_CONTROLS)
        confirm()
        assertEquals(ReplayPage.CLEAR, screen.page)
        assertTrue(cameras.acceptsInput)
        confirm()
        assertEquals(ReplayPage.WATCH, screen.page)
        assertEquals(ReplayScreen.HIDE_CONTROLS, focused())
        confirm()
        cancel()
        assertEquals(ReplayPage.WATCH, screen.page)
    }

    private fun startExport() {
        goTo(ReplayScreen.EXPORT)
        confirm()
        assertEquals(ReplayPage.PRESETS, screen.page)
        confirm()
    }

    @Test
    fun Export_RunsFromTheScreen_AndShowsWhereTheVideoIs() {
        var shown: URI? = null
        video.showInFolder = { shown = it }
        openScreen()
        startExport()
        assertEquals(ReplayPage.PROGRESS, screen.page)
        assertFalse(cameras.acceptsInput)
        assertEquals(ReplayScreen.CANCEL, focused())
        repeat(12) { tick() }

        assertEquals(ReplayPage.RESULT, screen.page)
        assertEquals("replay.saved.title", text(ReplayScreen.RESULT_TITLE).key)
        val saved = (video.state as ReplayVideoState.Saved).video
        assertEquals(listOf(saved.name), text(ReplayScreen.RESULT_TEXT).args)
        assertEquals(File(saved.uri).parent, text(ReplayScreen.RESULT_DETAIL).args.single())
        goTo(ReplayScreen.SHOW_IN_FOLDER)
        confirm()
        assertEquals(saved.uri, shown)
        goTo(ReplayScreen.DONE)
        confirm()
        assertEquals(ReplayPage.WATCH, screen.page)
        assertTrue(cameras.acceptsInput)
    }

    @Test
    fun CancellingTheExport_GoesBackToTheChoices_AndLeavesNoFile() {
        openScreen()
        startExport()
        repeat(2) { tick() }
        confirm()
        assertEquals(ReplayPage.PRESETS, screen.page)
        assertTrue(dir.walk().none { it.isFile })
    }

    @Test
    fun FullDisk_ShowsATranslatedMessage_AndRetryingIsOneStepBack() {
        free = 3_500_000
        openScreen()
        startExport()
        repeat(3) { tick() }
        assertEquals(ReplayPage.RESULT, screen.page)
        assertEquals("replay.failed.no_space", text(ReplayScreen.RESULT_TEXT).key)
        assertEquals("3", text(ReplayScreen.RESULT_DETAIL).args.last())
        assertFalse(find(ReplayScreen.SHOW_IN_FOLDER).getComponent<UIElementComponent>()?.visible == true)
        cancel()
        assertEquals(ReplayPage.PRESETS, screen.page)
    }

    @Test
    fun ExportButton_IsDisabled_WhereVideosCannotBeMade() {
        passes.isAvailable = false
        openScreen()
        assertEquals("replay.export.unavailable", label(ReplayScreen.EXPORT))
        assertFalse(find(ReplayScreen.EXPORT).getComponent<UIElementComponent>()?.interactable == true)
    }

    @Test
    fun LoadingAnotherScene_DuringAnExport_StopsIt() {
        openScreen()
        startExport()
        repeat(3) { tick() }
        assertTrue(video.isRunning)
        manager.loadScene(level(records = false))
        assertFalse(screen.isOpen)
        assertFalse(video.isRunning)
        assertTrue(dir.walk().none { it.isFile })
        assertNotNull(contexts.entries().single { it.context == InputContext.UI })
    }

    @Test
    fun HostBackButton_StepsBack_AndLeavingTheAppKeepsTheReplay() {
        openScreen()
        assertTrue(pause.isShowing)
        pause.isShowing = true
        assertFalse(pause.isOpen)
        pause.isShowing = false
        assertFalse(screen.isOpen)
        assertTrue(pause.isOpen)
        pause.isShowing = false
        assertFalse(pause.isShowing)
    }

    @Test
    fun EveryPage_FitsOnEveryScreen() {
        openScreen()
        for ((w, h) in listOf(1920 to 1080, 2560 to 1080, 1280 to 960, 1080 to 2400)) {
            size = UiScreenSize(w, h)
            for (page in ReplayPage.entries) {
                ReplayPage.entries.forEach {
                    find(it.root).getComponent<UIElementComponent>()?.visible = it == page
                }
                tick()
                val canvas = checkNotNull(root().getComponent<UICanvasComponent>())
                val outside = UiTree.elements(root()).filter {
                    val r = it.element.rect
                    r.x < -0.5f || r.y < -0.5f || r.right > canvas.width + 0.5f || r.bottom > canvas.height + 0.5f
                }
                assertEquals(emptyList<String>(), outside.map { it.go.name }, "$page at $w x $h")
            }
        }
    }

    private companion object {
        const val STEP = 1f / 60f
        const val MAX_MOVES = 24
        const val CROWD_BONES = 800
    }
}
