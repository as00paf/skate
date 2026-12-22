package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event

sealed class AssetStoreEvent(eventName: String) : Event(eventName) {
    object LedgerChanged : AssetStoreEvent("assetstore.ledger_changed")

    data class ImportFinished(val title: String, val success: Boolean, val reason: String?) : AssetStoreEvent("assetstore.import_finished")
}
