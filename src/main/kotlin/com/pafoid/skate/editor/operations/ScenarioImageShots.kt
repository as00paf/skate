package com.pafoid.skate.editor.operations

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.joml.Vector3f
import java.util.Locale

data class ImageShot(val frame: Int, val view: CaptureViewSpec, val name: String? = null) {
    val label: String get() = "images[${name ?: frame}]"

    val baselineName: String get() = name?.let { "$it.png" } ?: "frame-%04d.png".format(Locale.ROOT, frame)

    val diffName: String get() = "diff-" + (name ?: "%04d".format(Locale.ROOT, frame)) + ".png"
}

internal object ScenarioImageShots {
    val viewKeys = setOf("camera", "view", "lookAt", "yaw", "pitch", "fov")
    private val shotKeys = setOf("frame", "name") + viewKeys
    private val namePattern = Regex("[A-Za-z][A-Za-z0-9_-]*")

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
