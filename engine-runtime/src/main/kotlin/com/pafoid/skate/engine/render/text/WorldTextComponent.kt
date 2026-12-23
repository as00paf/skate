package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.MultilineText
import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Vector4f
import kotlin.jvm.Transient as JvmTransient

/** Which way a [WorldTextComponent] stands. */
enum class WorldTextFacing {
    /** Upright in the object's XY plane, read from its +Z side. */
    TRANSFORM,

    /** Laid on its back, read from above; the object's yaw turns it. */
    FLOOR,

    /** Stands up and turns about the world's vertical axis toward the camera. */
    CAMERA,
}

/**
 * Text drawn in the scene at the object's Transform. [key] is a string-table key whose placeholders [args] fill, as in
 * the runtime UI (an arg written `@some.key` is that key's text in the current language). `\n` starts a new line.
 */
@Suppress("LongParameterList")
@Serializable
class WorldTextComponent(
    var key: String = "",
    var args: List<String> = emptyList(),
    /** Shown as is, and only while [key] is empty: a player's name, a number. */
    @MultilineText var text: String = "",
    /** Line height in metres, multiplied by the Transform's scale. */
    @Range(min = 0.0, step = 0.01) var size: Float = 0.5f,
    var facing: WorldTextFacing = WorldTextFacing.TRANSFORM,
    @Contextual var color: Vector4f = Vector4f(1f, 1f, 1f, 1f),
    /** Opacity of a black edge around the glyphs; 0 draws none. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var outline: Float = 0f,
    /** Where the object sits across the text: 0 at its left edge, 1 at its right edge. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var alignX: Float = 0.5f,
    /** Where the object sits down the text: 0 at its top edge, 1 at its bottom edge. */
    @Range(min = 0.0, max = 1.0, step = 0.01) var alignY: Float = 0.5f,
    /** A font asset; null uses the default UI font. */
    @AssetRef(AssetFolder.FONTS)
    var fontPath: String? = null,
) : Component() {
    @Transient
    @JvmTransient
    internal var cache: WorldTextCache? = null

    /** What was last drawn, with its layout and bounds; null until the first frame that shows this text. */
    val label: WorldTextLabel? get() = cache?.label
}
