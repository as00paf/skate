package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.engine.events.Event
import java.io.File

/** City from OpenStreetMap (EDT-71): the dialog's requests, turned into undoable commands by CityImportActionHandler. */
sealed class CityImportAction(eventName: String) : Event(eventName) {
    /** A city was generated into the project: add an instance of its prefab to the open scene. */
    data class AddToScene(val result: CityResult) : CityImportAction("city.add_to_scene")

    /** Asset Browser (EDT-153): open the City dialog on a generated city's saved [snapshot] (`<city>.osm.json`). */
    data class Open(val snapshot: File) : CityImportAction("city.open")

    /** Asset Browser (EDT-153): rebuild [snapshot]'s city for the project's physics backend, with its last options. */
    data class Regenerate(val snapshot: File) : CityImportAction("city.regenerate")
}
