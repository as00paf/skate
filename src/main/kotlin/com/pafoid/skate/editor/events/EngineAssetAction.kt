package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import java.io.File

sealed class EngineAssetAction(eventName: String) : Event(eventName) {
    data class CopyIntoProject(val reference: String) : EngineAssetAction("engine_asset.copy_into_project")

    data class ReplaceWithEngine(val files: List<File>) : EngineAssetAction("engine_asset.replace_with_engine")
}
