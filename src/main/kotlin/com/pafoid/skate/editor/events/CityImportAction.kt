package com.pafoid.skate.editor.events

import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.engine.events.Event

/** City from OpenStreetMap (EDT-71): the dialog's requests, turned into undoable commands by CityImportActionHandler. */
sealed class CityImportAction(eventName: String) : Event(eventName) {
    /** A city was generated into the project: add an instance of its prefab to the open scene. */
    data class AddToScene(val result: CityResult) : CityImportAction("city.add_to_scene")
}
