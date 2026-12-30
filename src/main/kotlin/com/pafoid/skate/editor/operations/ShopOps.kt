package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditShopsCommand
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.SceneIds
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

object ShopOps {
    fun file(session: EditorSession): File = ShopSetFile.of(session)

    fun service(session: EditorSession): ShopService {
        val shops = session.engine.shops
        val set = ShopSetFile.loadValid(file(session))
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

    val define = definitionSetOperation(
        "shop.define",
        "Replaces the game's shops with a whole set ({\"shops\": [...]}, as the .shops file holds it) and writes " +
            "the file; refused when invalid, or when it adds an unknown item or currency; one undo step",
        "shop set",
        ShopSet.serializer(),
        ShopOps::replace,
    )

    fun replace(session: EditorSession, set: ShopSet): OpResult {
        val file = file(session)
        val before = ShopSetFile.load(file).set
        val problems = set.validate() + GameDataIds(session).addedUnknown(before.references(), set.references())
        if (problems.isNotEmpty()) throw OpFailure("Invalid shops: ${problems.joinToString("; ")}")
        val command = EditShopsCommand(file, session.engine.shops, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    data class RenameArgs(val shop: String, val id: String)

    val rename = object : Operation<RenameArgs>(
        "shop.rename",
        "Changes the id of a shop, and the shop widgets in scenes and prefabs that show it. " +
            "${DefinitionRename.SCRIPTS_DOC}; one undo step",
        OpKind.EDIT,
        listOf(
            OpParam("shop", OpParamType.STRING, required = true, doc = "Shop id, as shop.list shows it"),
            DefinitionRename.newIdParam,
        ),
    ) {
        override fun parse(args: OpArgs) = RenameArgs(args.string("shop"), args.string("id"))

        override fun run(session: EditorSession, args: RenameArgs): OpResult {
            val change = IdChange(args.shop, args.id)
            val file = file(session)
            val before = ShopSetFile.loadValid(file)
            val after = ShopSet(before.shops.map { it.copy(id = change.of(it.id)) })
            return DefinitionRename("Shop", change, before.shops.map { it.id }, SceneIds.SHOP)
                .run(session, listOf(ShopSetFile.change(file, before, after, session.engine.shops::define)))
        }
    }

    val all: List<Operation<*>> = listOf(list, define, rename)
}
