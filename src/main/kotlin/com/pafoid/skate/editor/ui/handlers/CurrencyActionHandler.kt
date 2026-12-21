package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.CurrencyAction
import com.pafoid.skate.editor.operations.CurrencyOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ShopOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import kotlinx.serialization.json.Json

/**
 * Runs the Currencies and Shops windows' edits and debug buttons through the `currency.*` and `shop.*` operations the
 * CLI and MCP run too, each one undo step.
 */
class CurrencyActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    private val engine = session.engine

    init {
        eventSystem.subscribe<CurrencyAction.Define> {
            run(CurrencyOps.define, Json.encodeToJsonElement(CurrencySet.serializer(), it.set))
        }
        eventSystem.subscribe<CurrencyAction.DefineShops> {
            run(ShopOps.define, Json.encodeToJsonElement(ShopSet.serializer(), it.set))
        }
        eventSystem.subscribe<CurrencyAction.Add> {
            run(CurrencyOps.add, CurrencyOps.AmountArgs(it.currency, it.amount))
        }
        eventSystem.subscribe<CurrencyAction.Spend> {
            run(CurrencyOps.spend, CurrencyOps.AmountArgs(it.currency, it.amount))
        }
        eventSystem.subscribe<CurrencyAction.SetBalance> {
            run(CurrencyOps.set, CurrencyOps.AmountArgs(it.currency, it.amount))
        }
        eventSystem.subscribe<CurrencyAction.Reset> { run(CurrencyOps.reset, Unit) }
    }

    private fun <A> run(op: Operation<A>, args: A) {
        val result = op.runInEditor(session, args)
        if (result is OpResult.Failed) engine.logger.logEditor(result.message, LogLevel.ERROR)
    }
}
