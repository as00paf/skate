package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.GameOption
import org.joml.Vector2f

/**
 * The player's first-person look settings, on top of what the scene authored on its [FirstPersonCameraComponent].
 *
 * @param mouse multiplies the mouse look
 * @param stick multiplies the stick look
 * @param aimed multiplies both while the weapon is fully aimed, on top of the slowdown its zoom gives
 */
data class LookSettings(
    val mouse: Float = 1f,
    val stick: Float = 1f,
    val aimed: Float = 1f,
    val invertMouse: Boolean = false,
    val invertStick: Boolean = false,
) {
    /**
     * The look to turn by, from the whole [look] input of a frame and the part of it the mouse gave. [raised] is how
     * far the weapon is aimed (0..1), [zoom] its magnification now: the view turns as much less as it is magnified.
     */
    fun scaled(look: Vector2f, mouseLook: Vector2f, raised: Float = 0f, zoom: Float = 1f): Vector2f {
        val sights = (1f + (aimed - 1f) * raised) / zoom
        val stickLook = Vector2f(look).sub(mouseLook).mul(stick * sights)
        val mousePart = Vector2f(mouseLook).mul(mouse * sights)
        if (invertStick) stickLook.y = -stickLook.y
        if (invertMouse) mousePart.y = -mousePart.y
        return stickLook.add(mousePart)
    }

    companion object {
        val DEFAULT = LookSettings()
    }
}

/**
 * The look settings the player picks in the pause menu, on its Camera page, over a scene with a first-person camera.
 * Saved in the game settings like every [GameOption]; the values are percentages.
 */
object FirstPersonLook {
    @Volatile
    var current: LookSettings = LookSettings.DEFAULT
        private set

    const val MOUSE_OPTION_ID = "look.mouse"
    const val STICK_OPTION_ID = "look.stick"
    const val AIMED_OPTION_ID = "look.aimed"
    const val INVERT_MOUSE_OPTION_ID = "look.invert_mouse"
    const val INVERT_STICK_OPTION_ID = "look.invert_stick"

    val OPTION_IDS = listOf(
        MOUSE_OPTION_ID, STICK_OPTION_ID, AIMED_OPTION_ID, INVERT_MOUSE_OPTION_ID, INVERT_STICK_OPTION_ID,
    )

    val PERCENTAGES = listOf("25", "50", "75", "100", "125", "150", "200", "300")
    private const val UNSCALED = "100"
    private const val OFF = "off"
    private const val ON = "on"

    /** Back to the defaults (tests, a closed project). */
    fun reset() {
        current = LookSettings.DEFAULT
    }

    fun options(): List<GameOption> = listOf(
        scale(MOUSE_OPTION_ID) { current = current.copy(mouse = it) },
        scale(STICK_OPTION_ID) { current = current.copy(stick = it) },
        scale(AIMED_OPTION_ID) { current = current.copy(aimed = it) },
        option(INVERT_MOUSE_OPTION_ID, listOf(OFF, ON), OFF) { current = current.copy(invertMouse = it == ON) },
        option(INVERT_STICK_OPTION_ID, listOf(OFF, ON), OFF) { current = current.copy(invertStick = it == ON) },
    )

    private fun scale(id: String, set: (Float) -> Unit) =
        option(id, PERCENTAGES, UNSCALED) { set(it.toFloat() / UNSCALED.toFloat()) }

    private fun option(id: String, values: List<String>, default: String, set: (String) -> Unit): GameOption {
        fun known(value: String) = value.takeIf { it in values } ?: default
        val option = GameOption(id, values, default, labelKey = { "$id.${known(it)}" }, apply = { set(known(it)) })
        option.shownIn = ::looksIn
        option.group = FollowCameraSettings.GROUP
        return option
    }

    private fun looksIn(scene: Scene): Boolean = looksAt(scene)

    private fun looksAt(node: GameObject): Boolean =
        node.getComponent<FirstPersonCameraComponent>()?.let { it.enabled && it.look } == true ||
            node.children.any(::looksAt)
}
