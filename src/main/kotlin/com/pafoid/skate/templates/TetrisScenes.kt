package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.templates.TetrisTemplate.COLS
import com.pafoid.skate.templates.TetrisTemplate.POOL_SIZE
import com.pafoid.skate.templates.TetrisTemplate.ROWS
import com.pafoid.skate.templates.TetrisUi.bar
import com.pafoid.skate.templates.TetrisUi.button
import com.pafoid.skate.templates.TetrisUi.canvas
import com.pafoid.skate.templates.TetrisUi.centred
import com.pafoid.skate.templates.TetrisUi.centredButton
import com.pafoid.skate.templates.TetrisUi.left
import com.pafoid.skate.templates.TetrisUi.padButton
import com.pafoid.skate.templates.TetrisUi.panel
import com.pafoid.skate.templates.TetrisUi.text
import org.joml.Vector3f
import org.joml.Vector4f

private val CYAN = TETRIS_CYAN
private val MAGENTA = TETRIS_MAGENTA
private val YELLOW = TETRIS_YELLOW
private val WHITE = TETRIS_WHITE
private val MUTED = TETRIS_MUTED
private val WELL = Vector4f(0.025f, 0.03f, 0.07f, 1f)
private const val HIDDEN_Y = -1000f
private const val MENU_PIECES = 7

private const val LEFT_PANEL_X = -520f
private const val RIGHT_PANEL_X = 465f
private const val NEXT_BOX_X = 11f

internal class TetrisScenes(private val assetsPrefix: String) {

    fun menu(scriptPath: String): Scene {
        val scene = Scene(TetrisTemplate.MENU_SCENE)
        lit(scene, Vector3f(0f, 0f, 20f))
        backdrop(scene, 0f, 26f, 40f)
        repeat(MENU_PIECES * 4) { scene.children.add(block("Deco_$it", CYAN, 0.3f)) }
        scene.children.add(canvas("MenuUi", safeArea = true, menu = true).also {
            it.addChild(left("TitleShadow", Label("tetris.title", 210f, Vector4f(0f, 0f, 0f, 0.6f)), 148f, 128f))
            it.addChild(left("Title", Label("tetris.title", 210f, YELLOW), 140f, 120f))
            it.addChild(left("Subtitle", Label("tetris.subtitle", 40f, MUTED), 146f, 380f))
            it.addChild(bar("TitleAccent", UIElementComponent().placed(0f, 0f, 146f, 440f, 420f, 6f), MAGENTA))
            it.addChild(button("PlayButton", "tetris.play", 520f, focus = true))
            it.addChild(button("TouchButton", "tetris.menu.touch", 630f, args = listOf("@tetris.off")))
            it.addChild(button("QuitButton", "tetris.quit", 740f))
            it.addChild(left("BestText", Label("tetris.menu.best", 40f, CYAN, listOf("0")), 146f, 880f))
        })
        scene.children.add(touchHelp())
        scene.children.add(sound(TetrisTemplate.SELECT_SOUND, TetrisTemplate.SELECT_TONE.volume))
        scene.children.add(GameObject("MenuController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    fun gameOver(scriptPath: String): Scene {
        val scene = Scene(TetrisTemplate.GAME_OVER_SCENE)
        lit(scene, Vector3f(0f, 0f, 20f))
        backdrop(scene, 0f, 26f, 40f)
        scene.children.add(canvas("GameOverUi", menu = true).also {
            val panel = panel("ResultPanel", UIElementComponent().placed(0.5f, 0f, 0f, 170f, 760f, 560f), MAGENTA)
            panel.addChild(text("Title", Label("tetris.gameover.title", 96f, MAGENTA), 0f, 40f, 740f))
            panel.addChild(centred("ScoreLabel", Label("tetris.score", 34f, MUTED), 190f))
            panel.addChild(centred("FinalScoreText", Label("tetris.value", 110f, YELLOW, listOf("0")), 230f))
            panel.addChild(centred("StatsText", Label("tetris.gameover.stats", 36f, WHITE, listOf("0", "1")), 370f))
            panel.addChild(centred("BestText", Label("tetris.gameover.best", 36f, CYAN, listOf("0")), 420f))
            panel.addChild(centred("NewBestText", Label("tetris.gameover.newbest", 48f, YELLOW, visible = false), 480f))
            it.addChild(panel)
            it.addChild(centredButton("AgainButton", "tetris.gameover.again", 770f, -200f, focus = true))
            it.addChild(centredButton("MenuButton", "tetris.gameover.menu", 770f, 200f))
            it.addChild(text("Hint", Label("tetris.gameover.hint", 34f, MUTED), 0f, 930f))
        })
        scene.children.add(sound(TetrisTemplate.SELECT_SOUND, TetrisTemplate.SELECT_TONE.volume))
        scene.children.add(GameObject("GameOverController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    fun game(scriptPath: String): Scene {
        val scene = Scene(TetrisTemplate.SCENE_NAME)
        lit(scene, Vector3f(0f, 9.5f, 30f))
        backdrop(scene, 9.5f, 32f, 64f)
        board(scene)
        repeat(POOL_SIZE) { scene.children.add(block("Cell_$it", CYAN, 0.3f)) }
        repeat(4) { scene.children.add(block("Ghost_$it", CYAN, 0.2f, 0.42f)) }
        repeat(4) { scene.children.add(block("Next_$it", CYAN, 0.3f)) }
        repeat(4) {
            val bar = Vector3f(COLS / 2f, 0.5f, 0.5f)
            scene.children.add(cube("Flash_$it", Vector3f(0f, HIDDEN_Y, 0.6f), bar, WHITE, 3f))
        }
        val shade = Vector4f(0.02f, 0.01f, 0.05f, 1f)
        scene.children.add(cube("Shade", Vector3f(0f, HIDDEN_Y, 0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.05f), shade))
        TetrisTemplate.SFX.forEach { (name, tone) -> scene.children.add(sound(name, tone.volume)) }
        scene.children.add(hud())
        scene.children.add(touchPad())
        scene.children.add(GameObject("TetrisController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun board(scene: Scene) {
        val centre = (ROWS - 1) / 2f
        scene.children.add(cube("Well", Vector3f(0f, centre, -0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.1f), WELL))
        val line = Vector4f(0.10f, 0.12f, 0.26f, 1f)
        val column = Vector3f(0.025f, ROWS / 2f, 0.01f)
        val row = Vector3f(COLS / 2f, 0.025f, 0.01f)
        for (c in 1 until COLS) {
            val x = c - COLS / 2f
            scene.children.add(cube("GridV_$c", Vector3f(x, centre, -0.68f), column, line, 0.8f))
        }
        for (r in 1 until ROWS) {
            val y = r - 0.5f
            scene.children.add(cube("GridH_$r", Vector3f(0f, y, -0.68f), row, line, 0.8f))
        }
        val side = Vector3f(0.22f, ROWS / 2f + 0.22f, 0.4f)
        scene.children.add(cube("WallLeft", Vector3f(-COLS / 2f - 0.22f, centre - 0.22f, 0f), side, CYAN, 0.9f))
        scene.children.add(cube("WallRight", Vector3f(COLS / 2f + 0.22f, centre - 0.22f, 0f), side, CYAN, 0.9f))
        val floor = Vector3f(COLS / 2f + 0.44f, 0.22f, 0.4f)
        scene.children.add(cube("Floor", Vector3f(0f, -0.72f, 0f), floor, MAGENTA, 0.9f))
        scene.children.add(cube("NextPanel", Vector3f(NEXT_BOX_X, 13.5f, -0.8f), Vector3f(3f, 2.5f, 0.1f), WELL))
        val frame = Vector3f(3.15f, 2.65f, 0.05f)
        scene.children.add(cube("NextFrame", Vector3f(NEXT_BOX_X, 13.5f, -0.9f), frame, MAGENTA, 0.7f))
    }

    private fun hud() = canvas("Hud").also {
        val stats = panel("StatsPanel", UIElementComponent().placed(0.5f, 0f, LEFT_PANEL_X, 150f, 340f, 400f), CYAN)
        stats.addChild(centred("ScoreLabel", Label("tetris.score", 30f, MUTED), 26f))
        stats.addChild(centred("ScoreText", Label("tetris.value", 64f, YELLOW, listOf("0")), 62f))
        stats.addChild(centred("LevelLabel", Label("tetris.level", 30f, MUTED), 160f))
        stats.addChild(centred("LevelText", Label("tetris.value", 54f, WHITE, listOf("1")), 196f))
        stats.addChild(centred("LinesLabel", Label("tetris.lines", 30f, MUTED), 280f))
        stats.addChild(centred("LinesText", Label("tetris.value", 54f, WHITE, listOf("0")), 316f))
        it.addChild(stats)
        it.addChild(text("NextLabel", Label("tetris.next", 40f, MAGENTA), RIGHT_PANEL_X, 196f))
        val best = panel("BestPanel", UIElementComponent().placed(0.5f, 0f, RIGHT_PANEL_X, 500f, 260f, 140f), YELLOW)
        best.addChild(centred("BestLabel", Label("tetris.best", 30f, MUTED), 22f))
        best.addChild(centred("BestText", Label("tetris.value", 54f, CYAN, listOf("0")), 58f))
        it.addChild(best)
        it.addChild(text("ClearText", Label("tetris.clear.1", 76f, YELLOW, visible = false), 0f, 300f))
        it.addChild(text("LevelUpText", Label("tetris.levelup", 52f, CYAN, listOf("2"), visible = false), 0f, 390f))
        it.addChild(text("PausedText", Label("tetris.paused", 68f, YELLOW, visible = false), 0f, 440f, 900f))
        it.addChild(text("PausedHintText", Label("tetris.paused.hint", 36f, WHITE, visible = false), 0f, 540f, 900f))
        it.addChild(text("GameOverText", Label("tetris.over", 52f, MAGENTA, visible = false), 0f, 360f, 900f))
        val final = Label("tetris.over.score", 40f, YELLOW, listOf("0", "0"), visible = false)
        it.addChild(text("FinalScoreText", final, 0f, 500f, 900f))
        it.addChild(text("RestartText", Label("tetris.over.hint", 38f, WHITE, visible = false), 0f, 590f, 900f))
    }

    private fun touchHelp() = canvas(TetrisTemplate.TOUCH_HELP, safeArea = true, visible = false).also {
        val lines = TetrisTemplate.TOUCH_HELP_LINES
        val place = UIElementComponent().placed(1f, 1f, -30f, -30f, 640f, 140f + lines.size * 42f)
        val panel = panel("TouchHelpPanel", place, CYAN)
        fun row(name: String, label: Label, y: Float) = panel.addChild(text(name, label, 24f, y, 592f))
        row("TouchHelpTitle", Label(Instructions.TITLE_KEY, 34f, YELLOW, anchorX = 0f), 20f)
        row("TouchHelpGoal", Label(Instructions.GOAL_KEY, 22f, WHITE, anchorX = 0f), 76f)
        lines.forEachIndexed { i, key ->
            row("TouchHelpLine_$i", Label(key, 26f, MUTED, anchorX = 0f), 118f + i * 42f)
        }
        it.addChild(panel)
    }

    private fun touchPad() = GameObject("TouchPad")
        .addComponent(UICanvasComponent(sortOrder = 2, match = 1f, visible = false))
        .also {
            fun at(anchorX: Float, x: Float, y: Float, height: Float = 150f) =
                UIElementComponent().placed(anchorX, 1f, x, y, 190f, height)
            it.addChild(padButton("TouchLeft", "tetris.touch.left", at(0f, 40f, -40f)))
            it.addChild(padButton("TouchRight", "tetris.touch.right", at(0f, 250f, -40f)))
            it.addChild(padButton("TouchDown", "tetris.touch.down", at(0f, 145f, -210f, 110f)))
            it.addChild(padButton("TouchDrop", "tetris.touch.drop", at(1f, -40f, -40f)))
            it.addChild(padButton("TouchRotate", "tetris.touch.rotate", at(1f, -250f, -40f)))
            it.addChild(padButton("TouchPause", "tetris.touch.pause", at(1f, -40f, -900f, 90f)))
        }

    private fun sound(name: String, volume: Float) = GameObject(name).addComponent(Transform())
        .addComponent(
            AudioComponent(assetsPrefix + "Sounds/$name.wav", is3D = false, volume = volume, playOnAwake = false),
        )

    private fun block(name: String, color: Vector4f, glow: Float, half: Float = 0.48f) = GameObject(name)
        .addComponent(Transform(Vector3f(0f, HIDDEN_Y, 0f), Vector3f(half)))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColorTexture = Texture(filePath = assetsPrefix + TetrisTemplate.BLOCK_TEXTURE),
            emissiveTexture = Texture(filePath = assetsPrefix + TetrisTemplate.BLOCK_TEXTURE),
            baseColor = Vector4f(color), roughnessFactor = 0.3f,
            emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
        )))
}

private fun lit(scene: Scene, camera: Vector3f) {
    scene.addComponent(EnvironmentComponent(renderSky = false, renderFog = false, ambientIntensity = 0.5f))
    scene.children.add(SceneSun.create())
    val view = GameObject("Camera").addComponent(CameraComponent(isDefault = true)).addComponent(Transform(camera))
    scene.children.add(view)
}

private fun backdrop(scene: Scene, centreY: Float, height: Float, width: Float) {
    val bands = 6
    val band = height / bands
    repeat(bands) { i ->
        val t = i / (bands - 1f)
        val color = Vector4f(0.13f - 0.10f * t, 0.04f + 0.02f * t, 0.24f - 0.14f * t, 1f)
        val y = centreY + height / 2f - (i + 0.5f) * band
        scene.children.add(cube("Backdrop_$i", Vector3f(0f, y, -4f), Vector3f(width, band / 2f, 0.2f), color, 1f))
    }
}

private fun cube(name: String, pos: Vector3f, half: Vector3f, color: Vector4f, glow: Float = 0f) = GameObject(name)
    .addComponent(Transform(pos, half))
    .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
        baseColor = Vector4f(color), roughnessFactor = 0.35f,
        emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
    )))
