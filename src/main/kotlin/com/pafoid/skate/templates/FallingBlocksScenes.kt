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
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.templates.FallingBlocksTemplate.COLS
import com.pafoid.skate.templates.FallingBlocksTemplate.POOL_SIZE
import com.pafoid.skate.templates.FallingBlocksTemplate.ROWS
import com.pafoid.skate.templates.FallingBlocksUi.bar
import com.pafoid.skate.templates.FallingBlocksUi.button
import com.pafoid.skate.templates.FallingBlocksUi.canvas
import com.pafoid.skate.templates.FallingBlocksUi.centred
import com.pafoid.skate.templates.FallingBlocksUi.centredButton
import com.pafoid.skate.templates.FallingBlocksUi.left
import com.pafoid.skate.templates.FallingBlocksUi.padButton
import com.pafoid.skate.templates.FallingBlocksUi.panel
import com.pafoid.skate.templates.FallingBlocksUi.text
import org.joml.Vector3f
import org.joml.Vector4f

private val CYAN = BLOCKS_CYAN
private val MAGENTA = BLOCKS_MAGENTA
private val YELLOW = BLOCKS_YELLOW
private val WHITE = BLOCKS_WHITE
private val MUTED = BLOCKS_MUTED
private val WELL = Vector4f(0.025f, 0.03f, 0.07f, 1f)
private const val HIDDEN_Y = -1000f
private const val MENU_PIECES = 7
private const val TITLE_HEIGHT = 300f

private const val LEFT_PANEL_X = -520f
private const val RIGHT_PANEL_X = 465f
private const val NEXT_BOX_X = 11f

internal class FallingBlocksScenes(private val assetsPrefix: String) {

    fun menu(scriptPath: String): Scene {
        val scene = Scene(FallingBlocksTemplate.MENU_SCENE)
        lit(scene, Vector3f(0f, 0f, 20f))
        backdrop(scene, 0f, 26f, 40f)
        repeat(MENU_PIECES * 4) { scene.addChild(block("Deco_$it", CYAN, 0.3f)) }
        scene.addChild(canvas("MenuUi", safeArea = true, menu = true).also {
            it.addChild(title("TitleShadow", Vector4f(0f, 0f, 0f, 0.6f), 151f, 85f))
            it.addChild(title("Title", YELLOW, 146f, 80f))
            it.addChild(left("Subtitle", Label("blocks.subtitle", 40f, MUTED), 146f, 380f))
            it.addChild(bar("TitleAccent", UIElementComponent().placed(0f, 0f, 146f, 440f, 420f, 6f), MAGENTA))
            it.addChild(button("PlayButton", "blocks.play", 520f, focus = true))
            it.addChild(button("TouchButton", "blocks.menu.touch", 630f, args = listOf("@blocks.off")))
            it.addChild(button("QuitButton", "blocks.quit", 740f))
            it.addChild(left("BestText", Label("blocks.menu.best", 40f, CYAN, listOf("0")), 146f, 880f))
        })
        scene.addChild(touchHelp())
        scene.addChild(sound(FallingBlocksTemplate.SELECT_SOUND, FallingBlocksTemplate.SELECT_TONE.volume))
        scene.addChild(GameObject("MenuController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun title(name: String, color: Vector4f, x: Float, y: Float) =
        left(name, Label("blocks.title", 125f, color), x, y)
            .also { it.requireComponent<UIElementComponent>().height = TITLE_HEIGHT }

    fun gameOver(scriptPath: String): Scene {
        val scene = Scene(FallingBlocksTemplate.GAME_OVER_SCENE)
        lit(scene, Vector3f(0f, 0f, 20f))
        backdrop(scene, 0f, 26f, 40f)
        scene.addChild(canvas("GameOverUi", menu = true).also {
            val panel = panel("ResultPanel", UIElementComponent().placed(0.5f, 0f, 0f, 170f, 760f, 560f), MAGENTA)
            panel.addChild(text("Title", Label("blocks.gameover.title", 96f, MAGENTA), 0f, 40f, 740f))
            panel.addChild(centred("ScoreLabel", Label("blocks.score", 34f, MUTED), 190f))
            panel.addChild(centred("FinalScoreText", Label("blocks.value", 110f, YELLOW, listOf("0")), 230f))
            panel.addChild(centred("StatsText", Label("blocks.gameover.stats", 36f, WHITE, listOf("0", "1")), 370f))
            panel.addChild(centred("BestText", Label("blocks.gameover.best", 36f, CYAN, listOf("0")), 420f))
            panel.addChild(centred("NewBestText", Label("blocks.gameover.newbest", 48f, YELLOW, visible = false), 480f))
            it.addChild(panel)
            it.addChild(centredButton("AgainButton", "blocks.gameover.again", 770f, -200f, focus = true))
            it.addChild(centredButton("MenuButton", "blocks.gameover.menu", 770f, 200f))
            it.addChild(text("Hint", Label("blocks.gameover.hint", 34f, MUTED), 0f, 930f))
        })
        scene.addChild(sound(FallingBlocksTemplate.SELECT_SOUND, FallingBlocksTemplate.SELECT_TONE.volume))
        scene.addChild(GameObject("GameOverController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    fun game(scriptPath: String): Scene {
        val scene = Scene(FallingBlocksTemplate.SCENE_NAME)
        lit(scene, Vector3f(0f, 9.5f, 30f))
        backdrop(scene, 9.5f, 32f, 64f)
        board(scene)
        repeat(POOL_SIZE) { scene.addChild(block("Cell_$it", CYAN, 0.3f)) }
        repeat(4) { scene.addChild(block("Ghost_$it", CYAN, 0.2f, 0.42f)) }
        repeat(4) { scene.addChild(block("Next_$it", CYAN, 0.3f)) }
        repeat(4) {
            val bar = Vector3f(COLS / 2f, 0.5f, 0.5f)
            scene.addChild(cube("Flash_$it", Vector3f(0f, HIDDEN_Y, 0.6f), bar, WHITE, 3f))
        }
        val shade = Vector4f(0.02f, 0.01f, 0.05f, 1f)
        scene.addChild(cube("Shade", Vector3f(0f, HIDDEN_Y, 0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.05f), shade))
        FallingBlocksTemplate.SFX.forEach { (name, tone) -> scene.addChild(sound(name, tone.volume)) }
        scene.addChild(hud())
        scene.addChild(touchPad())
        scene.addChild(GameObject("BlocksController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun board(scene: Scene) {
        val centre = (ROWS - 1) / 2f
        scene.addChild(cube("Well", Vector3f(0f, centre, -0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.1f), WELL))
        val line = Vector4f(0.10f, 0.12f, 0.26f, 1f)
        val column = Vector3f(0.025f, ROWS / 2f, 0.01f)
        val row = Vector3f(COLS / 2f, 0.025f, 0.01f)
        for (c in 1 until COLS) {
            val x = c - COLS / 2f
            scene.addChild(cube("GridV_$c", Vector3f(x, centre, -0.68f), column, line, 0.8f))
        }
        for (r in 1 until ROWS) {
            val y = r - 0.5f
            scene.addChild(cube("GridH_$r", Vector3f(0f, y, -0.68f), row, line, 0.8f))
        }
        val side = Vector3f(0.22f, ROWS / 2f + 0.22f, 0.4f)
        scene.addChild(cube("WallLeft", Vector3f(-COLS / 2f - 0.22f, centre - 0.22f, 0f), side, CYAN, 0.9f))
        scene.addChild(cube("WallRight", Vector3f(COLS / 2f + 0.22f, centre - 0.22f, 0f), side, CYAN, 0.9f))
        val floor = Vector3f(COLS / 2f + 0.44f, 0.22f, 0.4f)
        scene.addChild(cube("Floor", Vector3f(0f, -0.72f, 0f), floor, MAGENTA, 0.9f))
        scene.addChild(cube("NextPanel", Vector3f(NEXT_BOX_X, 13.5f, -0.8f), Vector3f(3f, 2.5f, 0.1f), WELL))
        val frame = Vector3f(3.15f, 2.65f, 0.05f)
        scene.addChild(cube("NextFrame", Vector3f(NEXT_BOX_X, 13.5f, -0.9f), frame, MAGENTA, 0.7f))
    }

    private fun hud() = canvas("Hud").also {
        val stats = panel("StatsPanel", UIElementComponent().placed(0.5f, 0f, LEFT_PANEL_X, 150f, 340f, 400f), CYAN)
        stats.addChild(centred("ScoreLabel", Label("blocks.score", 30f, MUTED), 26f))
        stats.addChild(centred("ScoreText", Label("blocks.value", 64f, YELLOW, listOf("0")), 62f))
        stats.addChild(centred("LevelLabel", Label("blocks.level", 30f, MUTED), 160f))
        stats.addChild(centred("LevelText", Label("blocks.value", 54f, WHITE, listOf("1")), 196f))
        stats.addChild(centred("LinesLabel", Label("blocks.lines", 30f, MUTED), 280f))
        stats.addChild(centred("LinesText", Label("blocks.value", 54f, WHITE, listOf("0")), 316f))
        it.addChild(stats)
        it.addChild(text("NextLabel", Label("blocks.next", 40f, MAGENTA), RIGHT_PANEL_X, 196f))
        val best = panel("BestPanel", UIElementComponent().placed(0.5f, 0f, RIGHT_PANEL_X, 500f, 260f, 140f), YELLOW)
        best.addChild(centred("BestLabel", Label("blocks.best", 30f, MUTED), 22f))
        best.addChild(centred("BestText", Label("blocks.value", 54f, CYAN, listOf("0")), 58f))
        it.addChild(best)
        it.addChild(text("ClearText", Label("blocks.clear.1", 76f, YELLOW, visible = false), 0f, 300f))
        it.addChild(text("LevelUpText", Label("blocks.levelup", 52f, CYAN, listOf("2"), visible = false), 0f, 390f))
        it.addChild(text("PausedText", Label("blocks.paused", 68f, YELLOW, visible = false), 0f, 440f, 900f))
        it.addChild(text("PausedHintText", Label("blocks.paused.hint", 36f, WHITE, visible = false), 0f, 540f, 900f))
        it.addChild(text("GameOverText", Label("blocks.over", 52f, MAGENTA, visible = false), 0f, 360f, 900f))
        val final = Label("blocks.over.score", 40f, YELLOW, listOf("0", "0"), visible = false)
        it.addChild(text("FinalScoreText", final, 0f, 500f, 900f))
        it.addChild(text("RestartText", Label("blocks.over.hint", 38f, WHITE, visible = false), 0f, 590f, 900f))
    }

    private fun touchHelp() = canvas(FallingBlocksTemplate.TOUCH_HELP, safeArea = true, visible = false).also {
        val lines = FallingBlocksTemplate.TOUCH_HELP_LINES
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
            it.addChild(padButton("TouchLeft", "blocks.touch.left", at(0f, 40f, -40f)))
            it.addChild(padButton("TouchRight", "blocks.touch.right", at(0f, 250f, -40f)))
            it.addChild(padButton("TouchDown", "blocks.touch.down", at(0f, 145f, -210f, 110f)))
            it.addChild(padButton("TouchDrop", "blocks.touch.drop", at(1f, -40f, -40f)))
            it.addChild(padButton("TouchRotate", "blocks.touch.rotate", at(1f, -250f, -40f)))
            it.addChild(padButton("TouchPause", "blocks.touch.pause", at(1f, -40f, -900f, 90f)))
        }

    private fun sound(name: String, volume: Float) = GameObject(name).addComponent(Transform())
        .addComponent(
            AudioComponent(assetsPrefix + "Sounds/$name.wav", is3D = false, volume = volume, playOnAwake = false),
        )

    private fun block(name: String, color: Vector4f, glow: Float, half: Float = 0.48f) = GameObject(name)
        .addComponent(Transform(Vector3f(0f, HIDDEN_Y, 0f), Vector3f(half)))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColorTexture = Texture(filePath = assetsPrefix + FallingBlocksTemplate.BLOCK_TEXTURE),
            emissiveTexture = Texture(filePath = assetsPrefix + FallingBlocksTemplate.BLOCK_TEXTURE),
            baseColor = Vector4f(color), roughnessFactor = 0.3f,
            emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
        )))
}

private fun lit(scene: Scene, camera: Vector3f) {
    scene.addComponent(EnvironmentComponent(renderSky = false, renderFog = false, ambientIntensity = 0.5f))
    scene.addChild(SceneSun.create())
    val view = GameObject("Camera").addComponent(CameraComponent(isDefault = true)).addComponent(Transform(camera))
    scene.addChild(view)
}

private fun backdrop(scene: Scene, centreY: Float, height: Float, width: Float) {
    val bands = 6
    val band = height / bands
    repeat(bands) { i ->
        val t = i / (bands - 1f)
        val color = Vector4f(0.13f - 0.10f * t, 0.04f + 0.02f * t, 0.24f - 0.14f * t, 1f)
        val y = centreY + height / 2f - (i + 0.5f) * band
        scene.addChild(cube("Backdrop_$i", Vector3f(0f, y, -4f), Vector3f(width, band / 2f, 0.2f), color, 1f))
    }
}

private fun cube(name: String, pos: Vector3f, half: Vector3f, color: Vector4f, glow: Float = 0f) = GameObject(name)
    .addComponent(Transform(pos, half))
    .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
        baseColor = Vector4f(color), roughnessFactor = 0.35f,
        emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
    )))
