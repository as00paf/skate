package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditShopsCommand
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

/** The game's shops (`Assets/Data/game.shops`, one per game). The Shops window runs these too. */
object ShopOps {
    const val FILE_NAME = "game.shops"

    private val setJson = Json { ignoreUnknownKeys = true }

    fun file(session: EditorSession): File = CurrencyOps.dataFile(session, FILE_NAME)

    fun load(session: EditorSession): ShopSet = CurrencyOps.read(file(session), ::ShopSet) { ShopSet.decode(it) }

    fun service(session: EditorSession): ShopService {
        val shops = session.engine.shops
        val set = load(session)
        if (shops.all != set.shops) shops.define(set)
        return shops
    }

    val list = object : Operation<Unit>(
        "shop.list", "The game's shops with their entries: item, price, stock left and sell-back share", OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val shops = service(session)
            return OpResult.Ok(buildJsonObject {
                put("file", file(session).name)
                putJsonArray("shops") {
                    shops.all.forEach { shop ->
                        add(buildJsonObject {
                            put("id", shop.id)
                            put("name", shop.nameKey)
                            putJsonArray("entries") {
                                shop.entries.forEach { entry ->
                                    add(buildJsonObject {
                                        put("item", entry.itemId)
                                        putJsonObject("price") { entry.price.forEach { (id, n) -> put(id, n) } }
                                        put("stock", entry.stock)
                                        put("stockLeft", shops.stockLeft(shop.id, entry.itemId))
                                        put("sellBack", entry.sellBack)
                                    })
                                }
                            }
                        })
                    }
                }
            })
        }
    }

    val define = object : Operation<JsonElement>(
        "shop.define",
        "Replaces the game's shops with a whole set ({\"shops\": [...]}, as the .shops file holds it) and writes " +
            "the file; refused when invalid; one undo step",
        OpKind.EDIT,
        listOf(OpParam("set", OpParamType.JSON, required = true, doc = "The whole shop set")),
    ) {
        override fun parse(args: OpArgs) = args.json("set") ?: throw OpFailure("Missing 'set'")

        override fun run(session: EditorSession, args: JsonElement): OpResult {
            val set = try {
                setJson.decodeFromJsonElement(ShopSet.serializer(), args)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'set' is not a valid shop set: ${e.message}").apply { initCause(e) }
            }
            return replace(session, set)
        }
    }

    /** One edit of the shops; the window calls it through [define]. */
    fun replace(session: EditorSession, set: ShopSet): OpResult {
        val problems = set.validate()
        if (problems.isNotEmpty()) throw OpFailure("Invalid shops: ${problems.joinToString("; ")}")
        val before = load(session)
        val command = EditShopsCommand(file(session), session.engine.shops, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    val all: List<Operation<*>> = listOf(list, define)
}
