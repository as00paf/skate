package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.EditWeaponsCommand
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

/** The game's weapons (`Assets/Data/game.weapons`, one per game). The Weapons window runs these too. */
object WeaponOps {
    const val WEAPONS_FILE = "game.weapons"

    private val setJson = Json { ignoreUnknownKeys = true }

    fun weaponsFile(session: EditorSession): File = CurrencyOps.dataFile(session, WEAPONS_FILE)

    fun loadWeapons(session: EditorSession): WeaponSet =
        CurrencyOps.read(weaponsFile(session), ::WeaponSet) { WeaponSet.decode(it) }

    /** The library holding [loadWeapons]'s definitions, so the window and queries work before any run defined them. */
    fun library(session: EditorSession): WeaponLibrary {
        val library = session.engine.weapons
        val set = loadWeapons(session)
        if (library.all != set.weapons) library.define(set)
        return library
    }

    private fun validate(session: EditorSession, set: WeaponSet): List<String> {
        val items = session.engine.items
        return set.validate(items.takeIf { it.all.isNotEmpty() }?.let { db -> { id -> db[id] != null } })
    }

    val list = object : Operation<Unit>(
        "weapon.list",
        "The game's weapons with their firing data",
        OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit

        override fun run(session: EditorSession, args: Unit): OpResult {
            val library = library(session)
            return OpResult.Ok(buildJsonObject {
                put("file", weaponsFile(session).name)
                putJsonArray("weapons") {
                    library.all.forEach {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("kind", it.kind.name)
                            put("fireMode", it.fireMode.name)
                            put("damage", it.damage)
                            put("roundsPerMinute", it.roundsPerMinute)
                            put("magazineSize", it.magazineSize)
                            put("ammoType", it.ammoType)
                        })
                    }
                }
            })
        }
    }

    val define = object : Operation<JsonElement>(
        "weapon.define",
        "Replaces the game's weapon definitions with a whole set ({\"weapons\": [...]}, as the .weapons file holds " +
            "it) and writes the file; refused when invalid; one undo step",
        OpKind.EDIT,
        listOf(OpParam("set", OpParamType.JSON, required = true, doc = "The whole weapon set")),
    ) {
        override fun parse(args: OpArgs) = args.json("set") ?: throw OpFailure("Missing 'set'")

        override fun run(session: EditorSession, args: JsonElement): OpResult {
            val set = try {
                setJson.decodeFromJsonElement(WeaponSet.serializer(), args)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'set' is not a valid weapon set: ${e.message}").apply { initCause(e) }
            }
            return replaceWeapons(session, set)
        }
    }

    /** One edit of the definitions; the window calls it through [define]. */
    fun replaceWeapons(session: EditorSession, set: WeaponSet): OpResult {
        val problems = validate(session, set)
        if (problems.isNotEmpty()) throw OpFailure("Invalid weapons: ${problems.joinToString("; ")}")
        val before = loadWeapons(session)
        val command = EditWeaponsCommand(weaponsFile(session), session.engine.weapons, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    val all: List<Operation<*>> = listOf(list, define)
}
