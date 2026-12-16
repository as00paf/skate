package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiActions
import org.joml.Vector4f
import java.io.File

private const val WIDTH = 840f
private const val PADDING = 16f
private const val TITLE_HEIGHT = 46f
private const val ROW_HEIGHT = 36f
private const val KEY_H = 72

/** Names, keys and the toggle action shared by every template's [TemplateInstructions]. */
object Instructions {
    const val CANVAS = "Instructions"
    const val PANEL = "InstructionsPanel"
    const val TITLE = "InstructionsTitle"
    const val GOAL = "InstructionsGoal"
    const val CONTROLLER = "InstructionsController"
    const val SCRIPT_FILE = "instructions.kts"
    const val SCRIPT_RESOURCE = "/templates/instructions/instructions.kts"
    const val TOGGLE_ACTION = "instructions.toggle"
    const val TITLE_KEY = "instructions.title"
    const val GOAL_KEY = "instructions.goal"
    const val FR_STRINGS_FILE = "strings_fr.properties"

    val TOGGLE: ProjectAction =
        buttonAction(TOGGLE_ACTION, "Show or hide the instructions", "Instructions", listOf(KEY_H), listOf(GamepadConstants.BUTTON_RS))

    /** Shown by every template after its own lines. */
    val COMMON = listOf(
        InstructionLine("menu", listOf(UiActions.PAUSE), "pause menu", "menu pause"),
        InstructionLine("toggle", listOf(TOGGLE_ACTION), "show or hide these instructions", "afficher ou masquer ces instructions"),
    )

    /** The engine's free-fly camera reads these keys directly, not through actions. */
    val FREE_FLY = listOf(
        InstructionLine("fly", emptyList(), "fly, up / down, fast", "voler, monter / descendre, vite", "W A S D,  E / Q,  Shift", "W A S D,  E / Q,  Maj"),
        InstructionLine("look", emptyList(), "look around", "regarder autour", "Right mouse (hold)", "Clic droit (maintenu)"),
    )

    fun lineKey(id: String) = "instructions.line.$id"

    fun lineName(id: String) = "Instruction_$id"
}

/** One instruction line: the current bindings of [actions], then what they do. */
class InstructionLine(
    val id: String,
    val actions: List<String>,
    private val en: String,
    private val fr: String,
    /** Keys the engine reads without an action (the free-fly camera), written as is in place of [actions]. */
    private val fixedKeysEn: String? = null,
    private val fixedKeysFr: String? = null,
) {
    fun text(fr: Boolean): String {
        val keys = (if (fr) fixedKeysFr else fixedKeysEn)
            ?: actions.joinToString(ActionPlaceholders.SEPARATOR, transform = ActionPlaceholders::placeholder)
        return "$keys   ${if (fr) this.fr else en}"
    }
}

/**
 * The brief "how to play" panel of a template: its goal and its controls, shown on Play in the first scene. Control
 * lines are `{action:<id>}` placeholders, so they name the bindings of the active scheme (keyboard or gamepad) and follow
 * a rebind. [ProjectCreator] writes the text (EN and FR), the [Instructions.TOGGLE] action and the script that hides the
 * panel after a few seconds and shows or hides it on the toggle.
 */
class TemplateInstructions(
    private val goalEn: String,
    private val goalFr: String,
    val lines: List<InstructionLine>,
    private val anchorX: Float = 1f,
    private val anchorY: Float = 1f,
    private val offsetX: Float = -30f,
    private val offsetY: Float = -30f,
    /** Scales the panel, its rows and its text, for a scene whose own UI leaves little room (offsets are not scaled). */
    private val scale: Float = 1f,
) {
    val allLines: List<InstructionLine> get() = lines + Instructions.COMMON

    fun strings(fr: Boolean): List<String> = listOf(
        "${Instructions.TITLE_KEY}=${if (fr) "Comment jouer" else "How to play"}",
        "${Instructions.GOAL_KEY}=${if (fr) goalFr else goalEn}",
    ) + allLines.map { "${Instructions.lineKey(it.id)}=${it.text(fr)}" }

    fun writeStrings(assetsDir: File) {
        File(assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings(fr = false).joinToString("\n", postfix = "\n"))
        File(assetsDir, Instructions.FR_STRINGS_FILE).appendText(strings(fr = true).joinToString("\n", postfix = "\n"))
    }

    fun writeScript(assetsDir: File): File {
        val target = File(assetsDir, "Scripts/${Instructions.SCRIPT_FILE}").also { it.parentFile.mkdirs() }
        val resource = Instructions.SCRIPT_RESOURCE
        val input = TemplateInstructions::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
        return target
    }

    fun withToggle(set: ProjectActionSet): ProjectActionSet =
        if (set.actions.any { it.id == Instructions.TOGGLE_ACTION }) set else set.copy(actions = set.actions + Instructions.TOGGLE)

    fun canvas(): GameObject {
        val pad = PADDING * scale
        val title = TITLE_HEIGHT * scale
        val rowHeight = ROW_HEIGHT * scale
        val height = pad * 2 + title + rowHeight * (allLines.size + 1)
        val panel = GameObject(Instructions.PANEL)
            .addComponent(UIElementComponent().placed(anchorX, anchorY, offsetX, offsetY, WIDTH * scale, height))
            .addComponent(UIImageComponent(tint = Vector4f(0.04f, 0.06f, 0.12f, 0.78f)))
            // Empty key: draws nothing, but gives the script a handle to hide the whole panel
            .addComponent(UITextComponent(""))
        panel.addChild(row(Instructions.TITLE, Instructions.TITLE_KEY, pad, title, 34f, Vector4f(1f, 0.88f, 0.3f, 1f)))
        panel.addChild(row(Instructions.GOAL, Instructions.GOAL_KEY, pad + title, rowHeight, 26f, Vector4f(0.9f, 0.95f, 1f, 1f)))
        allLines.forEachIndexed { i, line ->
            val top = pad + title + rowHeight * (i + 1)
            panel.addChild(row(Instructions.lineName(line.id), Instructions.lineKey(line.id), top, rowHeight, 24f, Vector4f(0.8f, 0.86f, 1f, 1f)))
        }
        return GameObject(Instructions.CANVAS).addComponent(UICanvasComponent(sortOrder = 5)).also { it.addChild(panel) }
    }

    fun controller(scriptPath: String): GameObject = GameObject(Instructions.CONTROLLER).addComponent(ScriptComponent(scriptPath))

    private fun row(name: String, key: String, top: Float, height: Float, size: Float, color: Vector4f) = GameObject(name)
        .addComponent(UIElementComponent().placed(0f, 0f, PADDING * scale, top, (WIDTH - PADDING * 2) * scale, height))
        .addComponent(UITextComponent(key, color = color, fontSize = size * scale))
}
