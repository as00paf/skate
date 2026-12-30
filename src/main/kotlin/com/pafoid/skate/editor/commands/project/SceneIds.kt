package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.ui.ShopWidget

internal class IdChange(val from: String, val to: String) {
    fun of(id: String): String = if (id == from) to else id

    fun of(ids: List<String>): List<String> = ids.map(::of)

    fun ofSlot(line: String): String =
        if (SkillSlots.parse(line)?.second == from) "${line.substringBefore('=')}=$to" else line

    fun <V> of(byId: Map<String, V>): Map<String, V> = byId.entries.associate { (id, value) -> of(id) to value }
}

internal enum class SceneIds(val fields: Map<String, Set<String>> = emptyMap()) {
    WEAPON(
        mapOf(
            "WeaponHolderComponent" to setOf("weapons", "magazines"),
            "WeaponPickupComponent" to setOf("weaponId"),
            "HeldWeaponComponent" to setOf("weaponId"),
        ),
    ),
    CURRENCY(mapOf("WalletComponent" to setOf("balances"))),
    SHOP,
    SKILL(mapOf("SkillsComponent" to setOf("granted", "slots"))),
    ;

    fun renaming(field: String, change: IdChange): (String) -> String =
        if (this == SKILL && field == "slots") change::ofSlot else change::of

    fun nameChange(change: IdChange): IdChange? = change.takeIf { this == SHOP }
        ?.let { IdChange(ShopWidget.nameFor(it.from), ShopWidget.nameFor(it.to)) }

    fun editsIn(root: GameObject, change: IdChange): List<SceneIdEdit<*, *>> =
        editsOf(root, change).filter { it.changes } + root.children.flatMap { editsIn(it, change) }

    private fun editsOf(go: GameObject, change: IdChange): List<SceneIdEdit<*, *>> = when (this) {
        WEAPON -> go.components.flatMap { component ->
            when (component) {
                is WeaponHolderComponent -> listOf(
                    SceneIdEdit(component, SceneIdSlots.carried, change::of),
                    SceneIdEdit(component, SceneIdSlots.magazines, change::of),
                )
                is WeaponPickupComponent -> listOf(SceneIdEdit(component, SceneIdSlots.pickup, change::of))
                is HeldWeaponComponent -> listOf(SceneIdEdit(component, SceneIdSlots.held, change::of))
                else -> emptyList()
            }
        }
        CURRENCY -> go.components.filterIsInstance<WalletComponent>()
            .map { SceneIdEdit(it, SceneIdSlots.balances, change::of) }
        SHOP -> listOfNotNull(nameChange(change)?.takeIf { go.tag == ShopWidget.NAME })
            .map { SceneIdEdit(go, SceneIdSlots.name, it::of) }
        SKILL -> go.components.filterIsInstance<SkillsComponent>().flatMap {
            listOf(
                SceneIdEdit(it, SceneIdSlots.granted, change::of),
                SceneIdEdit(it, SceneIdSlots.skillSlots) { lines -> lines.map(change::ofSlot) },
            )
        }
    }
}

internal class SceneIdSlot<T : Any, V>(val read: (T) -> V, val write: (T, V) -> Unit)

internal class SceneIdEdit<T : Any, V>(
    private val target: T,
    private val slot: SceneIdSlot<T, V>,
    renamed: (V) -> V,
) {
    private val before: V = slot.read(target)
    private val after: V = renamed(before)

    val changes: Boolean get() = before != after

    fun apply() = slot.write(target, after)

    fun restore() = slot.write(target, before)
}

private object SceneIdSlots {
    val carried = SceneIdSlot<WeaponHolderComponent, List<String>>(
        { it.weapons.toList() },
        { holder, ids ->
            holder.weapons.clear()
            holder.weapons += ids
            holder.states.clear()
        },
    )
    val magazines = SceneIdSlot<WeaponHolderComponent, Map<String, Int>>(
        { it.magazines.toMap() },
        { holder, rounds -> replace(holder.magazines, rounds) },
    )
    val pickup = SceneIdSlot<WeaponPickupComponent, String>({ it.weaponId }, { pickup, id -> pickup.weaponId = id })
    val held = SceneIdSlot<HeldWeaponComponent, String>({ it.weaponId }, { held, id -> held.weaponId = id })
    val balances = SceneIdSlot<WalletComponent, Map<String, Long>>(
        { it.balances.toMap() },
        { wallet, amounts -> replace(wallet.balances, amounts) },
    )
    val name = SceneIdSlot<GameObject, String>({ it.name }, { go, name -> go.name = name })

    val granted = SceneIdSlot<SkillsComponent, List<String>>(
        { it.granted.toList() },
        { skills, ids -> replace(skills.granted, ids) },
    )
    val skillSlots = SceneIdSlot<SkillsComponent, List<String>>(
        { it.slots.toList() },
        { skills, lines -> replace(skills.slots, lines) },
    )

    private fun replace(target: MutableList<String>, values: List<String>) {
        target.clear()
        target += values
    }

    private fun <V> replace(target: MutableMap<String, V>, values: Map<String, V>) {
        target.clear()
        target.putAll(values)
    }
}
