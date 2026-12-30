package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.project.Project
import java.io.File

object TetrisTemplate : ProjectTemplate {
    const val ID = "tetris"
    const val MENU_SCENE = "Menu"
    const val SCENE_NAME = "Game"
    const val GAME_OVER_SCENE = "GameOver"

    const val SCRIPT_RESOURCE = "/templates/tetris/tetris.kts"
    const val SCRIPT_FILE = "tetris.kts"
    const val MENU_RESOURCE = "/templates/tetris/menu.kts"
    const val MENU_SCRIPT_FILE = "menu.kts"
    const val GAME_OVER_RESOURCE = "/templates/tetris/gameover.kts"
    const val GAME_OVER_SCRIPT_FILE = "gameover.kts"
    const val BLOCK_TEXTURE = "Textures/TetrisBlock.png"
    const val COLS = 10
    const val ROWS = 20
    const val POOL_SIZE = COLS * ROWS + 4

    const val SAVE_SLOT = "tetris"
    const val BEST_KEY = "tetris.best"
    const val TOUCH_KEY = "tetris.touch"

    const val LAST_KEY = "tetris.last"

    const val LEFT_ACTION = "tetris.left"
    const val RIGHT_ACTION = "tetris.right"
    const val SOFT_DROP_ACTION = "tetris.soft_drop"
    const val HARD_DROP_ACTION = "tetris.hard_drop"
    const val ROTATE_ACTION = "tetris.rotate"
    const val ROTATE_BACK_ACTION = "tetris.rotate_back"
    const val PAUSE_ACTION = "tetris.pause"
    const val RESTART_ACTION = "tetris.restart"

    internal val SFX = linkedMapOf(
        "SfxMove" to Tone(880.0, 880.0, 0.03, 0.15f),
        "SfxRotate" to Tone(1200.0, 1500.0, 0.05, 0.2f),
        "SfxLock" to Tone(330.0, 220.0, 0.12, 0.5f),
        "SfxClear" to Tone(660.0, 990.0, 0.25, 0.6f),
        "SfxTetris" to Tone(523.0, 1046.0, 0.6, 0.7f),
        "SfxLevel" to Tone(784.0, 1568.0, 0.45, 0.6f),
        "SfxOver" to Tone(220.0, 80.0, 0.9, 0.7f),
    )
    val SOUND_NAMES: List<String> get() = SFX.keys.toList()

    internal const val SELECT_SOUND = "SfxSelect"
    internal val SELECT_TONE = Tone(660.0, 1320.0, 0.12, 0.45f)

    val HUD_TEXTS = listOf("ScoreText", "LinesText", "LevelText", "BestText")
    val OVERLAY_TEXTS = listOf("PausedText", "PausedHintText", "GameOverText", "FinalScoreText", "RestartText")
    val TOUCH_BUTTONS = listOf("TouchLeft", "TouchRight", "TouchDown", "TouchRotate", "TouchDrop", "TouchPause")

    const val TOUCH_HELP = "TouchHelp"
    val TOUCH_HELP_LINES = listOf("move", "rotate", "down", "drop", "pause").map { "tetris.help.$it" }

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CUBE
    override val sceneNames = listOf(MENU_SCENE, SCENE_NAME, GAME_OVER_SCENE)

    override val pauseMenu = TemplatePauseMenu(TemplatePauseMenu.ARCADE.entries, emptySet())

    override val instructions = TemplateInstructions(
        "Fill rows to clear them; keep the stack below the top",
        "Complétez des lignes ; la pile ne doit pas atteindre le haut",
        listOf(
            InstructionLine("move", listOf(LEFT_ACTION, RIGHT_ACTION), "move", "déplacer"),
            InstructionLine("rotate", listOf(ROTATE_ACTION), "rotate", "tourner"),
            InstructionLine("rotate_back", listOf(ROTATE_BACK_ACTION), "rotate back", "tourner dans l'autre sens"),
            InstructionLine("soft_drop", listOf(SOFT_DROP_ACTION), "soft drop", "descendre plus vite"),
            InstructionLine("hard_drop", listOf(HARD_DROP_ACTION), "hard drop", "faire tomber"),
            InstructionLine("pause", listOf(PAUSE_ACTION), "pause", "pause"),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart", "recommencer"),
        ),
        scale = 0.7f,
    )
    override val instructionScenes = listOf(MENU_SCENE, SCENE_NAME)
    override val ownFiles = listOf(
        "Assets/Scripts/$SCRIPT_FILE", "Assets/Scripts/$MENU_SCRIPT_FILE", "Assets/Scripts/$GAME_OVER_SCRIPT_FILE",
        "Assets/$BLOCK_TEXTURE", ProjectActionSet.DEFAULT_PATH,
    ) + (SFX.keys + SELECT_SOUND).map { "Assets/Sounds/$it.wav" }

    override val inputActions = ProjectActionSet(
        actions = listOf(
            action(LEFT_ACTION, "Move left", listOf(Keys.LEFT), GamepadConstants.BUTTON_DPAD_LEFT),
            action(RIGHT_ACTION, "Move right", listOf(Keys.RIGHT), GamepadConstants.BUTTON_DPAD_RIGHT),
            action(SOFT_DROP_ACTION, "Soft drop", listOf(Keys.DOWN), GamepadConstants.BUTTON_DPAD_DOWN),
            action(HARD_DROP_ACTION, "Hard drop", listOf(Keys.SPACE), GamepadConstants.BUTTON_DPAD_UP),
            action(ROTATE_ACTION, "Rotate", listOf(Keys.UP, 'X'.code), GamepadConstants.BUTTON_A),
            action(ROTATE_BACK_ACTION, "Rotate back", listOf('Z'.code), GamepadConstants.BUTTON_B),
            action(PAUSE_ACTION, "Pause", listOf('P'.code), GamepadConstants.BUTTON_BACK),
            action(RESTART_ACTION, "Restart", listOf(Keys.R), GamepadConstants.BUTTON_Y),
        ),
    )

    private fun action(id: String, name: String, keys: List<Int>, button: Int) =
        buttonAction(id, name, "Tetris", keys, listOf(button))

    private const val PLAY_AGAIN_EN = "Press {action:$RESTART_ACTION} to play again"
    private const val PLAY_AGAIN_FR = "{action:$RESTART_ACTION} pour rejouer"

    private val STRINGS = mapOf(
        "tetris.title" to TemplateText("TETRIS", "TETRIS"),
        "tetris.subtitle" to TemplateText("A Skate engine sample", "Un exemple du moteur Skate"),
        "tetris.play" to TemplateText("PLAY", "JOUER"),
        "tetris.quit" to TemplateText("QUIT", "QUITTER"),
        "tetris.menu.touch" to TemplateText("TOUCH CONTROLS  %s", "COMMANDES TACTILES  %s"),
        "tetris.on" to TemplateText("ON", "OUI"),
        "tetris.off" to TemplateText("OFF", "NON"),
        "tetris.menu.best" to TemplateText("BEST SCORE  %s", "MEILLEUR SCORE  %s"),
        "tetris.value" to TemplateText("%s", "%s"),
        "tetris.score" to TemplateText("SCORE", "SCORE"),
        "tetris.lines" to TemplateText("LINES", "LIGNES"),
        "tetris.level" to TemplateText("LEVEL", "NIVEAU"),
        "tetris.best" to TemplateText("BEST", "RECORD"),
        "tetris.next" to TemplateText("NEXT", "SUIVANT"),
        "tetris.paused" to TemplateText("PAUSED", "PAUSE"),
        "tetris.paused.hint" to TemplateText(
            "{action:$PAUSE_ACTION} to resume",
            "{action:$PAUSE_ACTION} pour reprendre",
        ),
        "tetris.paused.hint.touch" to TemplateText("Tap PAUSE to resume", "Touchez PAUSE"),
        "tetris.over" to TemplateText("GAME OVER", "PARTIE TERMINÉE"),
        "tetris.over.score" to TemplateText("Score %s   Lines %s", "Score %s   Lignes %s"),
        "tetris.over.hint" to TemplateText(PLAY_AGAIN_EN, PLAY_AGAIN_FR),
        "tetris.clear.1" to TemplateText("SINGLE", "SIMPLE"),
        "tetris.clear.2" to TemplateText("DOUBLE", "DOUBLE"),
        "tetris.clear.3" to TemplateText("TRIPLE", "TRIPLE"),
        "tetris.clear.4" to TemplateText("TETRIS!", "TETRIS !"),
        "tetris.levelup" to TemplateText("LEVEL %s", "NIVEAU %s"),
        "tetris.gameover.title" to TemplateText("GAME OVER", "PARTIE TERMINÉE"),
        "tetris.gameover.stats" to TemplateText("Lines %s   Level %s", "Lignes %s   Niveau %s"),
        "tetris.gameover.best" to TemplateText("Best  %s", "Record  %s"),
        "tetris.gameover.newbest" to TemplateText("NEW BEST SCORE!", "NOUVEAU RECORD !"),
        "tetris.gameover.again" to TemplateText("PLAY AGAIN", "REJOUER"),
        "tetris.gameover.menu" to TemplateText("MAIN MENU", "MENU PRINCIPAL"),
        "tetris.gameover.hint" to TemplateText(PLAY_AGAIN_EN, PLAY_AGAIN_FR),
        "tetris.gameover.hint.touch" to TemplateText(
            "Tap PLAY AGAIN for a new game",
            "Touchez REJOUER pour une nouvelle partie",
        ),
        "tetris.help.move" to TemplateText("LEFT / RIGHT   move", "GAUCHE / DROITE   déplacer"),
        "tetris.help.rotate" to TemplateText("ROTATE   turn the piece", "TOURNER   tourner la pièce"),
        "tetris.help.down" to TemplateText("DOWN   one row down", "BAS   descendre d'une ligne"),
        "tetris.help.drop" to TemplateText("DROP   hard drop", "CHUTE   faire tomber"),
        "tetris.help.pause" to TemplateText("PAUSE   pause or resume", "PAUSE   mettre en pause ou reprendre"),
        "tetris.touch.left" to TemplateText("LEFT", "GAUCHE"),
        "tetris.touch.right" to TemplateText("RIGHT", "DROITE"),
        "tetris.touch.down" to TemplateText("DOWN", "BAS"),
        "tetris.touch.rotate" to TemplateText("ROTATE", "TOURNER"),
        "tetris.touch.drop" to TemplateText("DROP", "CHUTE"),
        "tetris.touch.pause" to TemplateText("PAUSE", "PAUSE"),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scriptsDir = scriptsDir(ctx)
        copyResource(SCRIPT_RESOURCE, File(scriptsDir, SCRIPT_FILE))
        copyResource(MENU_RESOURCE, File(scriptsDir, MENU_SCRIPT_FILE))
        copyResource(GAME_OVER_RESOURCE, File(scriptsDir, GAME_OVER_SCRIPT_FILE))
        TemplateStrings.write(ctx.assetsDir, STRINGS)
        TetrisBlockTexture.write(File(ctx.assetsDir, BLOCK_TEXTURE))
        (SFX + (SELECT_SOUND to SELECT_TONE)).forEach { (name, tone) ->
            writeTone(File(ctx.assetsDir, "Sounds/$name.wav").also { it.parentFile.mkdirs() }, tone)
        }
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val scriptsDir = scriptsDir(ctx)
        val assets = TetrisScenes(ctx.assetsDir.absolutePath + File.separator)
        return listOf(
            assets.menu(File(scriptsDir, MENU_SCRIPT_FILE).absolutePath),
            assets.game(File(scriptsDir, SCRIPT_FILE).absolutePath),
            assets.gameOver(File(scriptsDir, GAME_OVER_SCRIPT_FILE).absolutePath),
        )
    }

    override fun configure(project: Project) {
        project.description = "Tetris driven by Kotlin scripts: start menu, saved best score, touch controls"
    }

    private fun scriptsDir(ctx: TemplateContext) = File(ctx.assetsDir, "Scripts").also { it.mkdirs() }

    private fun copyResource(resource: String, target: File) {
        val input = TetrisTemplate::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
    }
}
