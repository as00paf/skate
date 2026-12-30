package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.objects.GiveWeaponCommand
import com.pafoid.skate.editor.commands.objects.SetWeaponAmmoCommand
import com.pafoid.skate.editor.commands.project.DefinitionSetChange
import com.pafoid.skate.editor.commands.project.EditWeaponsCommand
import com.pafoid.skate.editor.commands.project.IdChange
import com.pafoid.skate.editor.commands.project.SceneIds
import com.pafoid.skate.editor.operations.CurrencyOps.dataFile
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.gameplay.items.Inventory
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

object WeaponOps {
    const val WEAPONS_FILE = "game.weapons"

    private val weaponParam =
        OpParam("weapon", OpParamType.STRING, required = true, doc = "Weapon id, as weapon.list shows it")

    private val optionalScene = OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name")
    private val optionalEntity =
        OpParam("entity", OpParamType.ENTITY, required = false, doc = "Entity path; with scene, adds its loadout")

    data class ListArgs(val holder: Ref<WeaponHolderComponent>?)

    data class GiveArgs(val holder: Ref<WeaponHolderComponent>, val weapon: String)

    data class AmmoArgs(
        val holder: Ref<WeaponHolderComponent>,
        val weapon: String,
        val magazine: Int?,
        val reserve: Int?,
    )

    fun weaponsFile(session: EditorSession) = dataFile(session, WEAPONS_FILE)

    fun library(session: EditorSession): WeaponLibrary {
        val library = session.engine.weapons
        val set = CurrencyOps.read(weaponsFile(session), ::WeaponSet) { WeaponSet.decode(it) }
        if (library.all != set.weapons) library.define(set)
        return library
    }

    private fun known(library: WeaponLibrary, id: String): WeaponDefinition =
        library[id] ?: throw OpFailure(
            "Weapon '$id' is not defined (defined: ${library.all.joinToString { it.id }.ifEmpty { "none" }})",
        )

    private fun count(args: OpArgs, name: String): Int? = args.optString(name)?.let {
        it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: throw OpFailure("'$name' must be a whole number, 0 or more")
    }

    private fun inventoryOf(holder: WeaponHolderComponent): InventoryComponent? =
        holder.gameObject?.getComponent<InventoryComponent>()

    val list = object : Operation<ListArgs>(
        "weapon.list",
        "The game's weapons; with scene and entity, also the weapons that entity carries with the rounds loaded " +
            "and the reserve ammo of each",
        OpKind.QUERY, listOf(optionalScene, optionalEntity),
    ) {
        override fun parse(args: OpArgs): ListArgs {
            val wantsHolder = args.optString("scene") != null || args.optString("entity") != null
            return ListArgs(if (wantsHolder) componentRef<WeaponHolderComponent>(args) else null)
        }

        override fun run(session: EditorSession, args: ListArgs): OpResult {
            val library = library(session)
            val holder = args.holder?.resolve(session)
            return OpResult.Ok(buildJsonObject {
                put("file", weaponsFile(session).name)
                putJsonArray("weapons") {
                    library.all.forEach {
                        add(buildJsonObject {
                            put("id", it.id)
                            put("name", it.nameKey)
                            put("weaponClass", it.weaponClass.name)
                            put("slot", it.weaponClass.slot.name)
                            put("kind", it.kind.name)
                            put("fireMode", it.fireMode.name)
                            put("damage", it.damage)
                            put("magazineSize", it.magazineSize)
                            put("ammoType", it.ammoType)
                        })
                    }
                }
                if (holder != null) put("holder", holderJson(library, holder))
            })
        }
    }

    private fun holderJson(library: WeaponLibrary, holder: WeaponHolderComponent) =
        buildJsonObject {
            put("active", holder.activeId.orEmpty())
            val inventory = inventoryOf(holder)?.inventory
            putJsonArray("weapons") {
                holder.weapons.forEach { id ->
                    val def = library[id]
                    add(buildJsonObject {
                        put("id", id)
                        put("defined", def != null)
                        if (def != null) {
                            put("magazine", holder.states[id]?.magazine ?: holder.magazines[id] ?: def.magazineSize)
                            put("magazineSize", def.magazineSize)
                            put("ammoType", def.ammoType)
                            if (def.ammoType.isNotBlank()) put("reserve", Ammo.reserve(inventory, def.ammoType))
                        }
                    })
                }
            }
        }

    val give = object : Operation<GiveArgs>(
        "weapon.give",
        "Adds a defined weapon to the entity's WeaponHolder (its magazine starts full); no change when it already " +
            "has it; one undo step",
        OpKind.EDIT, listOf(SCENE, ENTITY, weaponParam),
    ) {
        override fun parse(args: OpArgs) = GiveArgs(componentRef(args), args.string("weapon"))

        override fun run(session: EditorSession, args: GiveArgs): OpResult {
            known(library(session), args.weapon)
            val command = GiveWeaponCommand(args.holder.resolve(session), args.weapon)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val ammoSet = object : Operation<AmmoArgs>(
        "weapon.ammo.set",
        "Sets the rounds loaded in one of the entity's weapons (magazine) and/or its reserve ammo (the weapon's " +
            "ammo item in the entity's Inventory); one undo step",
        OpKind.EDIT,
        listOf(
            SCENE, ENTITY, weaponParam,
            OpParam("magazine", OpParamType.INT, required = false, doc = "Rounds loaded, up to the magazine size"),
            OpParam("reserve", OpParamType.INT, required = false, doc = "Reserve rounds in the inventory"),
        ),
    ) {
        override fun parse(args: OpArgs) =
            AmmoArgs(componentRef(args), args.string("weapon"), count(args, "magazine"), count(args, "reserve"))

        override fun run(session: EditorSession, args: AmmoArgs): OpResult {
            if (args.magazine == null && args.reserve == null) throw OpFailure("Give 'magazine' and/or 'reserve'")
            val def = known(library(session), args.weapon)
            val holder = args.holder.resolve(session)
            if (args.weapon !in holder.weapons) throw OpFailure("'${args.weapon}' is not carried; weapon.give it first")
            if (args.magazine != null && args.magazine > def.magazineSize) {
                throw OpFailure("'magazine' is above the magazine size (${def.magazineSize})")
            }
            val inventory = inventoryOf(holder)
            val slots = args.reserve?.let { reserveSlots(session, def, it, inventory) }
            val command = SetWeaponAmmoCommand(holder, inventory, args.weapon, args.magazine, slots)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    private fun reserveSlots(
        session: EditorSession,
        def: WeaponDefinition,
        reserve: Int,
        inventory: InventoryComponent?,
    ): List<ItemStack?> {
        val item = session.engine.items[def.ammoType]
            ?: throw OpFailure("'${def.id}' has no defined ammo item, so it has no reserve")
        val slots = inventory?.slots ?: throw OpFailure("The entity has no InventoryComponent to hold the reserve")
        val others = slots.map { s -> if (s?.itemId == def.ammoType) null else s?.copy() }
        val trial = Inventory(others.toMutableList())
        val overflow = trial.add(item, reserve)
        require(overflow == 0) { "The inventory has no room for $reserve ${def.ammoType}" }
        return trial.slots
    }

    fun loadWeapons(session: EditorSession): WeaponSet =
        CurrencyOps.read(weaponsFile(session), ::WeaponSet) { WeaponSet.decode(it) }

    private fun validate(session: EditorSession, set: WeaponSet): List<String> {
        val items = session.engine.items
        return set.validate(items.takeIf { it.all.isNotEmpty() }?.let { db -> { id -> db[id] != null } })
    }

    val define = definitionSetOperation(
        "weapon.define",
        "Replaces the game's weapon definitions with a whole set ({\"weapons\": [...]}, as the .weapons file holds " +
            "it) and writes the file; refused when invalid; one undo step",
        "weapon set",
        WeaponSet.serializer(),
        WeaponOps::replaceWeapons,
    )

    fun replaceWeapons(session: EditorSession, set: WeaponSet): OpResult {
        val problems = validate(session, set)
        if (problems.isNotEmpty()) throw OpFailure("Invalid weapons: ${problems.joinToString("; ")}")
        val before = loadWeapons(session)
        val command = EditWeaponsCommand(weaponsFile(session), session.engine.weapons, before, set)
        return session.edit(command.takeUnless { it.isNoOp })
    }

    data class RenameArgs(val weapon: String, val id: String)

    val rename = object : Operation<RenameArgs>(
        "weapon.rename",
        "Changes the id of a weapon, and the holders, pickups and held models in scenes and prefabs that use it. " +
            "${DefinitionRename.SCRIPTS_DOC}; one undo step",
        OpKind.EDIT, listOf(weaponParam, DefinitionRename.newIdParam),
    ) {
        override fun parse(args: OpArgs) = RenameArgs(args.string("weapon"), args.string("id"))

        override fun run(session: EditorSession, args: RenameArgs): OpResult {
            val change = IdChange(args.weapon, args.id)
            val before = loadWeapons(session)
            val after = WeaponSet(before.weapons.map { it.copy(id = change.of(it.id)) })
            val file = weaponsFile(session)
            return DefinitionRename("Weapon", change, before.weapons.map { it.id }, SceneIds.WEAPON).run(
                session,
                listOf(DefinitionSetChange(file, before, after, WeaponSet::encode, session.engine.weapons::define)),
            )
        }
    }

    val all: List<Operation<*>> = listOf(list, give, ammoSet, define, rename)
}
