package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import java.io.File

/** EDT-93 (AST-26 §8): engine defaults in the Asset Browser, run by `EngineAssetActionHandler` as undoable commands. */
sealed class EngineAssetAction(eventName: String) : Event(eventName) {
    /** Copies the engine default [reference] (`engine:…`) into the project, where it overrides the engine's file. */
    data class CopyIntoProject(val reference: String) : EngineAssetAction("engine_asset.copy_into_project")

    /** Overwrites the project copies [files] with the engine's current files, in one undo step. */
    data class ReplaceWithEngine(val files: List<File>) : EngineAssetAction("engine_asset.replace_with_engine")
}
