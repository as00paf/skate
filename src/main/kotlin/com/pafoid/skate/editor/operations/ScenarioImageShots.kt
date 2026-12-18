package com.pafoid.skate.editor.operations

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.joml.Vector3f
import java.util.Locale

/**
 * One `expect.images` shot (CLI-30): [frame] seen through [view]. A [name] gives the shot its own check label and
 * baseline file, so several views of one frame (one per area of a scene) each hold against their own image.
 */
data class ImageShot(val frame: Int, val view: CaptureViewSpec, val name: String? = null) {
    /** The check's label: `images[<name>]`, else `images[<frame>]`. */
    val label: String get() = "images[${name ?: frame}]"

    /** `<name>.png`, else `frame-<frame>.png` (4 digits). */
    val baselineName: String get() = name?.let { "$it.png" } ?: "frame-%04d.png".format(Locale.ROOT, frame)

    /** What a failed shot's diff image is called: `diff-<name>.png`, else `diff-<frame>.png` (4 digits). */
    val diffName: String get() = "diff-" + (name ?: "%04d".format(Locale.ROOT, frame)) + ".png"
}

/**
 * The shots of `expect.images` (CLI-19, CLI-30): `at` holds frame numbers and shot objects
 * (`{"frame", "name", "camera" | "view" + "lookAt" | "yaw"/"pitch", "fov"}`). The view keys of `images` itself
 * (the same as `scene.capture`'s) are every shot's default view; a shot that names any view key replaces it whole.
 */
internal object ScenarioImageShots {
    val viewKeys = setOf("camera", "view", "lookAt", "yaw", "pitch", "fov")
    private val shotKeys = setOf("frame", "name") + viewKeys
    private val namePattern = Regex("[A-Za-z][A-Za-z0-9_-]*")

    /** [f] is the `images` object; shots run from frame 0 to [last]. Default: one shot of the last frame. */
    fun parse(f: ScenarioFiles.Fields, last: Int): List<ImageShot> {
        val defaultView = view(f)
        val items = f.obj["at"] ?: return listOf(ImageShot(last, defaultView))
        val message = "'at' must be an array of frame numbers from 0 to $last (the scenario's frames) or shot objects"
        val array = (items as? JsonArray)?.takeIf { it.isNotEmpty() } ?: invalid(f.line("at"), message)
        val shots = array.mapIndexed { i, e ->
            when (e) {
                is JsonObject -> shot(ScenarioFiles.Fields(e, f.path + "at" + "$i", f.lines), last, defaultView)
                else -> ImageShot(frame(e as? JsonPrimitive, last) ?: invalid(f.line("at", "$i"), message), defaultView)
            }
        }.distinct().sortedWith(compareBy({ it.frame }, { it.name.orEmpty() }))
        if (shots.size > CaptureOps.MAX_SHOTS) invalid(f.line("at"), "At most ${CaptureOps.MAX_SHOTS} shots")
        shots.groupBy { it.baselineName }.values.firstOrNull { it.size > 1 }?.first()?.let { s ->
            invalid(f.line("at"), "Two shots of frame ${s.frame} write ${s.baselineName}: give each its own 'name'")
        }
        return shots
    }

    private fun shot(f: ScenarioFiles.Fields, last: Int, defaultView: CaptureViewSpec): ImageShot {
        f.onlyKeys(shotKeys, "Unknown shot option")
        val frame = f.obj["frame"]?.let {
            frame(it as? JsonPrimitive, last)
                ?: invalid(f.line("frame"), "'frame' must be a frame number from 0 to $last (the scenario's frames)")
        } ?: last
        val name = f.string("name")?.also {
            if (!namePattern.matches(it)) {
                invalid(f.line("name"), "'name' must start with a letter and hold letters, digits, '-' and '_' only")
            }
        }
        val view = if (f.obj.keys.any { it in viewKeys }) view(f) else defaultView
        return ImageShot(frame, view, name)
    }

    private fun frame(p: JsonPrimitive?, last: Int): Int? =
        p?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 0..last }

    /** The view keys of [f], checked as `scene.capture` checks its options. */
    private fun view(f: ScenarioFiles.Fields): CaptureViewSpec {
        val line = f.line(f.obj.keys.firstOrNull { it in viewKeys })
        return try {
            CaptureOps.ViewKeys(
                camera = f.string("camera"),
                position = vector(f, "view"),
                lookAt = f.string("lookAt"),
                yaw = f.number("yaw")?.toFloat(),
                pitch = f.number("pitch")?.toFloat(),
                fov = f.number("fov")?.toFloat(),
            ).spec()
        } catch (failure: OpFailure) {
            invalid(line, failure.message.orEmpty())
        }
    }

    private fun vector(f: ScenarioFiles.Fields, key: String): Vector3f? {
        val element = f.obj[key] ?: return null
        val v = (element as? JsonArray)?.takeIf { it.size == 3 }?.map { e ->
            (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.toFloat()?.takeIf { it.isFinite() }
        }
        if (v == null || v.any { it == null }) invalid(f.line(key), "'$key' must be [x, y, z] (the camera's position)")
        return Vector3f(v[0]!!, v[1]!!, v[2]!!)
    }

    private fun invalid(line: Int, message: String): Nothing = throw ScenarioException(line, message)
}
