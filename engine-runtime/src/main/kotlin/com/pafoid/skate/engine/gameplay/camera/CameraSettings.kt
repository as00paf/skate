package com.pafoid.skate.engine.gameplay.camera

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.PauseMenu

/**
 * The player's follow camera settings, on top of what the scene authored on its [FollowCameraComponent]: applied only
 * while the game runs, so the editor's edit view keeps the authored camera.
 *
 * @param distanceScale multiplies the arm length (the component's distance or the target's preset)
 * @param heightOffset metres added to the pivot height above the target
 * @param fov vertical field of view in degrees of the camera object; null keeps the scene's
 * @param invertX turning the look input right swings the camera left
 * @param invertY looking down raises the camera instead
 */
data class CameraSettings(
    val distanceScale: Float = 1f,
    val heightOffset: Float = 0f,
    val fov: Float? = null,
    val invertX: Boolean = false,
    val invertY: Boolean = false,
) {
    companion object {
        val DEFAULT = CameraSettings()
    }
}

/**
 * One choice of a camera setting: its saved [id] (in `game.settings.json`) and the [value] it applies. The values
 * live here, next to the labels they need (`camera.<setting>.<id>` in the HUD strings), not in the scene.
 */
data class CameraChoice<T>(val id: String, val value: T)

/**
 * The follow camera settings the player picks on the pause menu's Camera page (shown over a scene with an enabled
 * follow camera, unless the project hides it), saved in the game settings and applied live by [FollowCameraRig].
 */
object FollowCameraSettings {
    @Volatile
    var current: CameraSettings = CameraSettings.DEFAULT
        private set

    const val DISTANCE_OPTION_ID = "camera.distance"
    const val HEIGHT_OPTION_ID = "camera.height"
    const val FOV_OPTION_ID = "camera.fov"
    const val INVERT_OPTION_ID = "camera.invert"

    /** The pause menu shows one Camera row that opens the four settings ([GameOption.group]). */
    const val GROUP = PauseMenu.CAMERA_GROUP

    val OPTION_IDS = listOf(DISTANCE_OPTION_ID, HEIGHT_OPTION_ID, FOV_OPTION_ID, INVERT_OPTION_ID)

    val DISTANCES = listOf(
        CameraChoice("normal", 1f), CameraChoice("far", 1.3f),
        CameraChoice("farther", 1.6f), CameraChoice("near", 0.75f),
    )
    val HEIGHTS = listOf(CameraChoice("normal", 0f), CameraChoice("high", 0.4f), CameraChoice("low", -0.3f))
    val FOVS = listOf<CameraChoice<Float?>>(
        CameraChoice("scene", null), CameraChoice("60", 60f), CameraChoice("75", 75f), CameraChoice("90", 90f),
    )

    /** First: invert X, second: invert Y. */
    val INVERTS = listOf(
        CameraChoice("off", false to false), CameraChoice("y", false to true),
        CameraChoice("x", true to false), CameraChoice("both", true to true),
    )

    /** Back to the defaults (tests, a closed project). */
    fun reset() {
        current = CameraSettings.DEFAULT
    }

    fun options(): List<GameOption> = listOf(
        option(DISTANCE_OPTION_ID, DISTANCES) { current = current.copy(distanceScale = it) },
        option(HEIGHT_OPTION_ID, HEIGHTS) { current = current.copy(heightOffset = it) },
        option(FOV_OPTION_ID, FOVS) { current = current.copy(fov = it) },
        option(INVERT_OPTION_ID, INVERTS) { current = current.copy(invertX = it.first, invertY = it.second) },
    )

    private fun <T> option(id: String, choices: List<CameraChoice<T>>, set: (T) -> Unit): GameOption = GameOption(
        id = id,
        values = choices.map { it.id },
        default = choices.first().id,
        labelKey = { value -> "$id.${choices.byId(value).id}" },
        apply = { value -> set(choices.byId(value).value) },
    ).also {
        it.shownIn = ::hasFollowCamera
        it.group = GROUP
    }

    /** Unknown ids give the first (default) choice. */
    private fun <T> List<CameraChoice<T>>.byId(id: String?): CameraChoice<T> = firstOrNull { it.id == id } ?: first()

    /** True when an enabled [FollowCameraComponent] is in [scene]: a game without one gets no camera rows. */
    fun hasFollowCamera(scene: Scene): Boolean = hasFollowCameraIn(scene)

    private fun hasFollowCameraIn(node: GameObject): Boolean =
        node.getComponent<FollowCameraComponent>()?.enabled == true || node.children.any(::hasFollowCameraIn)
}
