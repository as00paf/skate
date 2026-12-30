package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.CurrencySetFile
import com.pafoid.skate.editor.operations.ShopSetFile
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import java.io.File

class EditCurrenciesCommand(file: File, currency: CurrencyService, before: CurrencySet, after: CurrencySet) :
    EditDataFileCommand<CurrencySet>(
        file,
        before,
        after,
        CurrencySetFile::write,
        currency::define,
    ) {
    override fun undo() {
        super.undo()
        CurrencySetFile.forget()
    }
}

class EditShopsCommand(file: File, shops: ShopService, before: ShopSet, after: ShopSet) :
    EditDataFileCommand<ShopSet>(
        file,
        before,
        after,
        ShopSetFile::write,
        shops::define,
    ) {
    override fun undo() {
        super.undo()
        ShopSetFile.forget()
    }
}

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
