package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector4f
import java.io.File

object SkateHud {
    const val CANVAS = "SkateHud"
    const val CONTROLLER = "SkateHudController"
    const val PROMPT_LABEL = "PromptLabel"
    const val MESSAGE_LABEL = "MessageLabel"
    const val TRICK_LABEL = "TrickLabel"
    const val GAMEPAD_LABEL = "GamepadLabel"
    const val SCRIPT_FILE = "hud.kts"
    private const val SCRIPT_RESOURCE = "/templates/skate/hud.kts"

    const val HAT_PROMPT = "skate.prompt.hat"
    const val GLASSES_PROMPT = "skate.prompt.glasses"
    const val BOARD_FAR = "skate.board.far"

    const val GAMEPAD_NEEDED = "skate.gamepad.needed"

    private val INTERACT = ActionPlaceholders.placeholder(Interaction.ACTION)
    private val RECALL = ActionPlaceholders.placeholder(CharacterActions.RECALL_MOUNT)
    private val INVENTORY = ActionPlaceholders.placeholder(InventoryScreen.ACTION)

    private val strings = listOf(
        "$HAT_PROMPT=$INTERACT   pick up the hat",
        "$GLASSES_PROMPT=$INTERACT   pick up the glasses",
        "skate.picked.hat=You have the hat.  $INVENTORY to wear it",
        "skate.picked.glasses=You have the glasses.  $INVENTORY to wear them",
        "$BOARD_FAR=The board is too far away.  $RECALL to call it",
    )

    private val stringsFr = listOf(
        "$HAT_PROMPT=$INTERACT   ramasser le chapeau",
        "$GLASSES_PROMPT=$INTERACT   ramasser les lunettes",
        "skate.picked.hat=Vous avez le chapeau.  $INVENTORY pour le mettre",
        "skate.picked.glasses=Vous avez les lunettes.  $INVENTORY pour les mettre",
        "$BOARD_FAR=La planche est trop loin.  $RECALL pour l'appeler",
    )

    fun writeFiles(assetsDir: File) {
        val script = File(assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val source = checkNotNull(javaClass.getResourceAsStream(SCRIPT_RESOURCE)) {
            "Missing resource $SCRIPT_RESOURCE"
        }
        source.use { input -> script.outputStream().use(input::copyTo) }
        File(assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
        File(assetsDir, Instructions.FR_STRINGS_FILE).appendText(stringsFr.joinToString("\n", postfix = "\n"))
    }

    fun canvas(): GameObject = GameObject(CANVAS)
        .addComponent(UICanvasComponent(sortOrder = 4).also { it.hiddenByModal = true })
        .also {
            it.addChild(label(PROMPT_LABEL, HAT_PROMPT, 34f, Vector4f(1f)).at(0f, 60f))
            it.addChild(label(MESSAGE_LABEL, "skate.picked.hat", 30f, Vector4f(0.8f, 0.95f, 1f, 1f)).at(0f, 120f))
            it.addChild(label(GAMEPAD_LABEL, GAMEPAD_NEEDED, 34f, Vector4f(1f, 0.85f, 0.3f, 1f)).at(0f, 180f))
            it.addChild(label(TRICK_LABEL, "trick.ollie", 40f, Vector4f(1f, 0.85f, 0.3f, 1f)).at(1f, -230f))
        }

    fun controller(assetsDir: File): GameObject =
        GameObject(CONTROLLER).addComponent(ScriptComponent(File(assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    private fun GameObject.at(anchorY: Float, y: Float) = also {
        val size = requireComponent<UITextComponent>().fontSize
        requireComponent<UIElementComponent>().placed(0.5f, anchorY, 0f, y, 1000f, size * 1.4f)
    }

    private fun label(name: String, key: String, size: Float, color: Vector4f) = GameObject(name)
        .addComponent(UIElementComponent().also { it.visible = false })
        .addComponent(UITextComponent(key, color = color, fontSize = size, alignX = 0.5f).also {
            it.outlineColor.set(0f, 0f, 0f, 0.8f)
            it.outlineWidth = 2f
        })
}
