package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.project.Project
import java.io.File

object FallingBlocksTemplate : ProjectTemplate {
    const val ID = "falling-blocks"
    const val MENU_SCENE = "Menu"
    const val SCENE_NAME = "Game"
    const val GAME_OVER_SCENE = "GameOver"

    const val SCRIPT_RESOURCE = "/templates/falling-blocks/blocks.kts"
    const val SCRIPT_FILE = "blocks.kts"
    const val MENU_RESOURCE = "/templates/falling-blocks/menu.kts"
    const val MENU_SCRIPT_FILE = "menu.kts"
    const val GAME_OVER_RESOURCE = "/templates/falling-blocks/gameover.kts"
    const val GAME_OVER_SCRIPT_FILE = "gameover.kts"
    const val BLOCK_TEXTURE = "Textures/FallingBlock.png"
    const val COLS = 10
    const val ROWS = 20
    const val POOL_SIZE = COLS * ROWS + 4

    const val SAVE_SLOT = "falling-blocks"
    const val BEST_KEY = "blocks.best"
    const val TOUCH_KEY = "blocks.touch"

    const val LAST_KEY = "blocks.last"

    const val LEFT_ACTION = "blocks.left"
    const val RIGHT_ACTION = "blocks.right"
    const val SOFT_DROP_ACTION = "blocks.soft_drop"
    const val HARD_DROP_ACTION = "blocks.hard_drop"
    const val ROTATE_ACTION = "blocks.rotate"
    const val ROTATE_BACK_ACTION = "blocks.rotate_back"
    const val PAUSE_ACTION = "blocks.pause"
    const val RESTART_ACTION = "blocks.restart"

    internal val SFX = linkedMapOf(
        "SfxMove" to Tone(880.0, 880.0, 0.03, 0.15f),
        "SfxRotate" to Tone(1200.0, 1500.0, 0.05, 0.2f),
        "SfxLock" to Tone(330.0, 220.0, 0.12, 0.5f),
        "SfxClear" to Tone(660.0, 990.0, 0.25, 0.6f),
        "SfxQuad" to Tone(523.0, 1046.0, 0.6, 0.7f),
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
    val TOUCH_HELP_LINES = listOf("move", "rotate", "down", "drop", "pause").map { "blocks.help.$it" }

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
        buttonAction(id, name, "Falling Blocks", keys, listOf(button))

    private const val PLAY_AGAIN_EN = "Press {action:$RESTART_ACTION} to play again"
    private const val PLAY_AGAIN_FR = "{action:$RESTART_ACTION} pour rejouer"

    private val STRINGS = mapOf(
        "blocks.title" to TemplateText("FALLING\\nBLOCKS", "BLOCS\\nEN CHUTE"),
        "blocks.subtitle" to TemplateText("A Skate engine sample", "Un exemple du moteur Skate"),
        "blocks.play" to TemplateText("PLAY", "JOUER"),
        "blocks.quit" to TemplateText("QUIT", "QUITTER"),
        "blocks.menu.touch" to TemplateText("TOUCH CONTROLS  %s", "COMMANDES TACTILES  %s"),
        "blocks.on" to TemplateText("ON", "OUI"),
        "blocks.off" to TemplateText("OFF", "NON"),
        "blocks.menu.best" to TemplateText("BEST SCORE  %s", "MEILLEUR SCORE  %s"),
        "blocks.value" to TemplateText("%s", "%s"),
        "blocks.score" to TemplateText("SCORE", "SCORE"),
        "blocks.lines" to TemplateText("LINES", "LIGNES"),
        "blocks.level" to TemplateText("LEVEL", "NIVEAU"),
        "blocks.best" to TemplateText("BEST", "RECORD"),
        "blocks.next" to TemplateText("NEXT", "SUIVANT"),
        "blocks.paused" to TemplateText("PAUSED", "PAUSE"),
        "blocks.paused.hint" to TemplateText(
            "{action:$PAUSE_ACTION} to resume",
            "{action:$PAUSE_ACTION} pour reprendre",
        ),
        "blocks.paused.hint.touch" to TemplateText("Tap PAUSE to resume", "Touchez PAUSE"),
        "blocks.over" to TemplateText("GAME OVER", "PARTIE TERMINÉE"),
        "blocks.over.score" to TemplateText("Score %s   Lines %s", "Score %s   Lignes %s"),
        "blocks.over.hint" to TemplateText(PLAY_AGAIN_EN, PLAY_AGAIN_FR),
        "blocks.clear.1" to TemplateText("SINGLE", "SIMPLE"),
        "blocks.clear.2" to TemplateText("DOUBLE", "DOUBLE"),
        "blocks.clear.3" to TemplateText("TRIPLE", "TRIPLE"),
        "blocks.clear.4" to TemplateText("QUAD!", "QUADRUPLE !"),
        "blocks.levelup" to TemplateText("LEVEL %s", "NIVEAU %s"),
        "blocks.gameover.title" to TemplateText("GAME OVER", "PARTIE TERMINÉE"),
        "blocks.gameover.stats" to TemplateText("Lines %s   Level %s", "Lignes %s   Niveau %s"),
        "blocks.gameover.best" to TemplateText("Best  %s", "Record  %s"),
        "blocks.gameover.newbest" to TemplateText("NEW BEST SCORE!", "NOUVEAU RECORD !"),
        "blocks.gameover.again" to TemplateText("PLAY AGAIN", "REJOUER"),
        "blocks.gameover.menu" to TemplateText("MAIN MENU", "MENU PRINCIPAL"),
        "blocks.gameover.hint" to TemplateText(PLAY_AGAIN_EN, PLAY_AGAIN_FR),
        "blocks.gameover.hint.touch" to TemplateText(
            "Tap PLAY AGAIN for a new game",
            "Touchez REJOUER pour une nouvelle partie",
        ),
        "blocks.help.move" to TemplateText("LEFT / RIGHT   move", "GAUCHE / DROITE   déplacer"),
        "blocks.help.rotate" to TemplateText("ROTATE   turn the piece", "TOURNER   tourner la pièce"),
        "blocks.help.down" to TemplateText("DOWN   one row down", "BAS   descendre d'une ligne"),
        "blocks.help.drop" to TemplateText("DROP   hard drop", "CHUTE   faire tomber"),
        "blocks.help.pause" to TemplateText("PAUSE   pause or resume", "PAUSE   mettre en pause ou reprendre"),
        "blocks.touch.left" to TemplateText("LEFT", "GAUCHE"),
        "blocks.touch.right" to TemplateText("RIGHT", "DROITE"),
        "blocks.touch.down" to TemplateText("DOWN", "BAS"),
        "blocks.touch.rotate" to TemplateText("ROTATE", "TOURNER"),
        "blocks.touch.drop" to TemplateText("DROP", "CHUTE"),
        "blocks.touch.pause" to TemplateText("PAUSE", "PAUSE"),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scriptsDir = scriptsDir(ctx)
        copyResource(SCRIPT_RESOURCE, File(scriptsDir, SCRIPT_FILE))
        copyResource(MENU_RESOURCE, File(scriptsDir, MENU_SCRIPT_FILE))
        copyResource(GAME_OVER_RESOURCE, File(scriptsDir, GAME_OVER_SCRIPT_FILE))
        TemplateStrings.write(ctx.assetsDir, STRINGS)
        FallingBlockTexture.write(File(ctx.assetsDir, BLOCK_TEXTURE))
        (SFX + (SELECT_SOUND to SELECT_TONE)).forEach { (name, tone) ->
            writeTone(File(ctx.assetsDir, "Sounds/$name.wav").also { it.parentFile.mkdirs() }, tone)
        }
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val scriptsDir = scriptsDir(ctx)
        val assets = FallingBlocksScenes(ctx.assetsDir.absolutePath + File.separator)
        return listOf(
            assets.menu(File(scriptsDir, MENU_SCRIPT_FILE).absolutePath),
            assets.game(File(scriptsDir, SCRIPT_FILE).absolutePath),
            assets.gameOver(File(scriptsDir, GAME_OVER_SCRIPT_FILE).absolutePath),
        )
    }

    override fun configure(project: Project) {
        project.description = "Falling Blocks driven by Kotlin scripts: start menu, saved best score, touch controls"
    }

    private fun scriptsDir(ctx: TemplateContext) = File(ctx.assetsDir, "Scripts").also { it.mkdirs() }

    private fun copyResource(resource: String, target: File) {
        val input = FallingBlocksTemplate::class.java.getResourceAsStream(resource)
            ?: error("Missing resource $resource")
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
    }
}
