package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.engine.events.Event
import java.io.File

sealed class CityImportAction(eventName: String) : Event(eventName) {
    data class AddToScene(val result: CityResult) : CityImportAction("city.add_to_scene")

    data class Open(val snapshot: File) : CityImportAction("city.open")

    data class Regenerate(val snapshot: File) : CityImportAction("city.regenerate")
}
