package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.settings.GraphicsSettings
import com.pafoid.skate.editor.settings.graphicsSettings

/**
 * Sets [project]'s terrain and water LOD overrides (REN-53): the error scale and the level bias, each null to follow
 * the graphics quality. Values are kept in range; the viewport follows at once. Undo restores both.
 */
class SetProjectLodCommand(private val project: Project, errorScale: Float?, bias: Int?) : Command {
    private val scale = errorScale?.let(GraphicsSettings::sanitizeLodScale)
    private val bias = bias?.let(GraphicsSettings::sanitizeLodBias)
    private val beforeScale = project.lodErrorScale
    private val beforeBias = project.lodBias

    val isNoOp: Boolean get() = beforeScale == scale && beforeBias == bias

    override fun execute() = set(scale, bias)

    override fun undo() = set(beforeScale, beforeBias)

    private fun set(scale: Float?, bias: Int?) {
        project.lodErrorScale = scale
        project.lodBias = bias
        project.graphicsSettings().applyToEngine()
    }

    override fun getDisplayName(): String = "Set LOD"
    override fun getTargetName(): String = project.name
}
