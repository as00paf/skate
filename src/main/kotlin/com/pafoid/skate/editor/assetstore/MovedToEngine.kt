package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.engine.assets.attribution.AttributionLedger as EngineAttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerEntry as EngineLedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor as EngineLedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerLicense as EngineLedgerLicense

/*
 * ECS-48 (TLG-12 §6 slice 1): these types moved to the engine so the runtime imports no editor package. The aliases
 * keep branches written before the move compiling; new code imports the engine types. Remove once those branches have
 * merged. Runtime code (engine/, game/) may not use them: RuntimeEditorIndependenceGuardTest.
 */

typealias AttributionLedger = EngineAttributionLedger
typealias LedgerEntry = EngineLedgerEntry
typealias LedgerAuthor = EngineLedgerAuthor
typealias LedgerLicense = EngineLedgerLicense
