package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.ScenarioFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

internal object ParkourLabScenarios {
    private val json = Json { prettyPrint = true }

    fun files(): Map<String, JsonObject> = ParkourLab.ROWS.withIndex().associate { (r, row) ->
        "lab-%02d-%s%s".format(r + 1, row.title, ScenarioFiles.EXTENSION) to scenario(r, row)
    }

    fun write(projectDir: File) = files().forEach { (name, scenario) ->
        val file = File(projectDir, "${ScenarioFiles.DIR}/$name")
        file.parentFile.mkdirs()
        file.writeText(json.encodeToString(JsonObject.serializer(), scenario) + "\n")
    }

    private fun scenario(r: Int, row: LabRow): JsonObject {
        val input = ArrayList<JsonObject>()
        var frame = FIRST
        fun tap(action: String) {
            input += buildJsonObject { put("frame", frame); put("action", action); put("tap", true) }
        }
        row.stations.forEachIndexed { s, station ->
            station.drives.forEachIndexed { d, drive ->
                tap(if (d > 0) ParkourTemplate.RESTART_ACTION else if (s > 0) NEXT_ACTION else rowAction(r))
                drive.events.mapTo(input) { event(it, frame) }
                frame += drive.frames
            }
        }
        tap(ParkourTemplate.RESTART_ACTION)
        return buildJsonObject {
            put("name", "Parkour test area, row ${r + 1} (${row.title}): every station ends as its label says")
            put("scene", ParkourTemplate.SCENE_NAME)
            put("frames", frame + LAST)
            put("input", JsonArray(input.sortedBy { it.getValue("frame").toString().toInt() }))
            putJsonObject("expect") {
                put("noErrors", true)
                putJsonArray("pass") {
                    row.stations.indices.forEach { add(JsonPrimitive("LAB ${ParkourLab.name(r, it)}:")) }
                }
            }
        }
    }

    private fun event(event: LabDrive.Event, from: Int) = buildJsonObject {
        put("frame", from + event.frame)
        put("action", event.action)
        event.value?.let { put("value", it) }
        event.press?.let { put("press", it) }
    }

    fun rowAction(row: Int) = "parkour.lab.row${row + 1}"

    const val NEXT_ACTION = "parkour.lab.next"
    private const val FIRST = 10
    private const val LAST = 10
}
