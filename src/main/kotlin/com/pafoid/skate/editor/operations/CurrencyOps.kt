package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.CurrencyStateCommand
import com.pafoid.skate.editor.commands.project.EditCurrenciesCommand
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.SceneIds
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object CurrencyOps {
    private val currencyParam =
        OpParam("currency", OpParamType.STRING, required = true, doc = "Currency id, as currency.list shows it")
    private val amountParam =
        OpParam("amount", OpParamType.STRING, required = true, doc = "Whole amount, in minor units")

    data class AmountArgs(val currency: String, val amount: Long)

    internal fun dataFile(session: EditorSession, name: String): File =
        File(ProjectLayout.assetsDir(session.project.getProjectDirectory()), "${AssetFolder.DATA.dirName}/$name")

    fun currenciesFile(session: EditorSession): File = CurrencySetFile.of(session)

    internal fun <T> read(file: File, empty: () -> T, decode: (String) -> T): T {
        if (!file.isFile) return empty()
        return try {
            decode(file.readText())
        } catch (e: SerializationException) {
            throw OpFailure("${file.name} is not valid: ${e.message}").apply { initCause(e) }
        }
    }

    fun service(session: EditorSession): CurrencyService {
        val currency = session.engine.currency
        val set = CurrencySetFile.loadValid(currenciesFile(session))
        if (currency.all != set.currencies) currency.define(set)
        return currency
    }

    private fun known(currency: CurrencyService, id: String): CurrencyDefinition =
        currency.all.firstOrNull { it.id == id }
            ?: throw OpFailure(
                "Currency '$id' is not defined (defined: ${currency.all.joinToString { it.id }.ifEmpty { "none" }})",
            )

    private fun amount(args: OpArgs): Long = args.string("amount").toLongOrNull()
        ?: throw OpFailure("'amount' must be a whole number")

    val list = object : Operation<Unit>(
        "currency.list",
        "The game's currencies with the player's balance of each",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val currency = service(session)
            return OpResult.Ok(buildJsonObject {
                put("file", currenciesFile(session).name)
                putJsonArray("currencies") {
                    currency.all.forEach {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("name", it.nameKey)
                            put("balance", currency.balance(it.id))
                            put("initial", it.initial)
                            put("min", it.min)
                            if (it.max != Long.MAX_VALUE) put("max", it.max)
                            put("persistent", it.persistent)
                            put("decimals", it.decimals)
                        })
                    }
                }
            })
        }
    }

    val define = definitionSetOperation(
        "currency.define",
        "Replaces the game's currency definitions with a whole set ({\"currencies\": [...]}, as the .currencies " +
            "file holds it) and writes the file; refused when invalid; one undo step",
        "currency set",
        CurrencySet.serializer(),
        CurrencyOps::replaceCurrencies,
    )

    fun replaceCurrencies(session: EditorSession, set: CurrencySet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid currencies: ${problems.joinToString("; ")}")
        val file = currenciesFile(session)
        val command = EditCurrenciesCommand(file, session.engine.currency, CurrencySetFile.load(file).set, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    data class RenameArgs(val currency: String, val id: String)

    val rename = object : Operation<RenameArgs>(
        "currency.rename",
        "Changes the id of a currency, and the shop prices and the wallets in scenes and prefabs that use it. " +
            "${DefinitionRename.SCRIPTS_DOC}; one undo step",
        OpKind.EDIT, listOf(currencyParam, DefinitionRename.newIdParam),
    ) {
        override fun parse(args: OpArgs) = RenameArgs(args.string("currency"), args.string("id"))

        override fun run(session: EditorSession, args: RenameArgs): OpResult {
            val change = IdChange(args.currency, args.id)
            val file = currenciesFile(session)
            val before = CurrencySetFile.loadValid(file)
            val after = CurrencySet(before.currencies.map { it.copy(id = change.of(it.id)) })
            val shopFile = ShopSetFile.of(session)
            val shops = ShopSetFile.load(shopFile).set
            val shopsAfter = ShopSet(
                shops.shops.map { shop ->
                    shop.copy(entries = shop.entries.map { it.copy(price = change.of(it.price)) })
                },
            )
            return DefinitionRename("Currency", change, before.currencies.map { it.id }, SceneIds.CURRENCY).run(
                session,
                listOf(
                    CurrencySetFile.change(file, before, after, session.engine.currency::define),
                    ShopSetFile.change(shopFile, shops, shopsAfter, session.engine.shops::define),
                ),
            )
        }
    }

    val add = object : Operation<AmountArgs>(
        "currency.add", "Adds to the player's balance, up to the currency's max; one undo step",
        OpKind.EDIT, listOf(currencyParam, amountParam),
    ) {
        override fun parse(args: OpArgs) = AmountArgs(args.string("currency"), amount(args))

        override fun run(session: EditorSession, args: AmountArgs): OpResult {
            val currency = service(session)
            known(currency, args.currency)
            if (args.amount <= 0) throw OpFailure("'amount' must be above 0")
            val command = CurrencyStateCommand(currency, args.currency) { it.add(args.currency, args.amount, REASON) }
            return session.edit(command)
        }
    }

    val spend = object : Operation<AmountArgs>(
        "currency.spend", "Takes from the player's balance; refused when it would go under the currency's min; " +
            "one undo step",
        OpKind.EDIT, listOf(currencyParam, amountParam),
    ) {
        override fun parse(args: OpArgs) = AmountArgs(args.string("currency"), amount(args))

        override fun run(session: EditorSession, args: AmountArgs): OpResult {
            val currency = service(session)
            known(currency, args.currency)
            if (args.amount <= 0) throw OpFailure("'amount' must be above 0")
            if (!currency.canAfford(mapOf(args.currency to args.amount))) {
                val have = currency.balance(args.currency)
                throw OpFailure("Cannot spend ${args.amount} ${args.currency}: the balance is $have")
            }
            val command = CurrencyStateCommand(currency, args.currency) { it.spend(args.currency, args.amount, REASON) }
            return session.edit(command)
        }
    }

    val set = object : Operation<AmountArgs>(
        "currency.set", "Sets the player's balance, clamped to the currency's bounds; one undo step",
        OpKind.EDIT, listOf(currencyParam, amountParam),
    ) {
        override fun parse(args: OpArgs) = AmountArgs(args.string("currency"), amount(args))

        override fun run(session: EditorSession, args: AmountArgs): OpResult {
            val currency = service(session)
            known(currency, args.currency)
            val command = CurrencyStateCommand(currency, args.currency) { it.set(args.currency, args.amount, REASON) }
            return session.edit(command)
        }
    }

    val reset = object : Operation<Unit>(
        "currency.reset", "Puts every balance back to its initial value; one undo step", OpKind.EDIT,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult =
            session.edit(CurrencyStateCommand(service(session), "*") { it.reset() })
    }

    private const val REASON = "editor"

    val all: List<Operation<*>> = listOf(list, define, rename, add, spend, set, reset)
}
