package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import java.io.File

/** Replaces the game's currency definitions: writes the `.currencies` file and gives the set to the running service. */
class EditCurrenciesCommand(file: File, currency: CurrencyService, before: CurrencySet, after: CurrencySet) :
    SetValueCommand<CurrencySet>(
        before,
        after,
        { file.name },
        { set ->
            file.parentFile?.mkdirs()
            file.writeText(set.encode())
            currency.define(set)
        },
    )

/** Replaces the game's shops: writes the `.shops` file and gives the set to the running service. */
class EditShopsCommand(file: File, shops: ShopService, before: ShopSet, after: ShopSet) :
    SetValueCommand<ShopSet>(
        before,
        after,
        { file.name },
        { set ->
            file.parentFile?.mkdirs()
            file.writeText(set.encode())
            shops.define(set)
        },
    )

/** Runs [change] on the player's wallet; undo puts back the balances it had before. */
class CurrencyStateCommand(
    private val currency: CurrencyService,
    private val target: String,
    private val change: (CurrencyService) -> Unit,
) : Command {
    private val before = SaveGame().also { currency.write(it) }

    override fun execute() = change(currency)

    override fun undo() = currency.read(before)

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = target
}
