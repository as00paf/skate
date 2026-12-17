package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.engine.assets.attribution.AttributionLedger as EngineAttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor as EngineLedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerEntry as EngineLedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense as EngineLedgerLicense

/* These types moved to the engine so the runtime imports no editor package. */

typealias AttributionLedger = EngineAttributionLedger
typealias LedgerEntry = EngineLedgerEntry
typealias LedgerAuthor = EngineLedgerAuthor
typealias LedgerLicense = EngineLedgerLicense
