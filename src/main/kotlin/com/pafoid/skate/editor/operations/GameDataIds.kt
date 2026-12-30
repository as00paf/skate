package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import java.io.File

enum class GameIdKind(val noun: String, val source: String) {
    ITEM("item", "items are the .item.json files of Assets/Items"),
    CURRENCY("currency", "currency.list shows the defined ones"),
    PREFAB("prefab", "a prefab is named by its path, such as Assets/Prefabs/Crate.prefab"),
}

internal data class GameIdReference(val owner: String, val kind: GameIdKind, val id: String)

class GameDataIds(private val session: EditorSession) {
    val project: File get() = session.projectFile

    fun of(kind: GameIdKind): Set<String> = when (kind) {
        GameIdKind.ITEM -> ClothSources.itemsOf(session).all.map { it.id }.toSet()
        GameIdKind.CURRENCY ->
            CurrencySetFile.loadValid(CurrencySetFile.of(session)).currencies.map { it.id }.toSet()
        GameIdKind.PREFAB -> prefabFiles()
    }

    private fun prefabFiles(): Set<String> {
        val root = session.project.getProjectDirectory()
        return ProjectLayout.assetsDir(root).walkTopDown()
            .filter { it.isFile && it.extension == PrefabStore.EXTENSION }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .toSet()
    }

    internal fun addedUnknown(before: List<GameIdReference>, after: List<GameIdReference>): List<String> {
        val added = after.toMutableList()
        before.forEach(added::remove)
        return added.distinct().groupBy { it.kind }.flatMap { (kind, references) ->
            val known = of(kind)
            references.filter { it.id !in known }
                .map { "${it.owner} uses unknown ${kind.noun} '${it.id}' (${kind.source})" }
        }
    }
}

internal fun ShopSet.references(): List<GameIdReference> = shops.flatMap { shop ->
    val owner = "Shop '${shop.id}'"
    shop.entries.flatMap { entry ->
        entry.price.keys.map { GameIdReference(owner, GameIdKind.CURRENCY, it) } +
            GameIdReference(owner, GameIdKind.ITEM, entry.itemId)
    }
}

internal fun WeaponSet.references(): List<GameIdReference> = weapons.flatMap { weapon ->
    val owner = "Weapon '${weapon.id}'"
    val shot = weapon.projectile
    val prefabs = listOf(weapon.dropPrefab, shot.prefab, shot.blastPrefab, shot.area.prefab)
    val references = prefabs.map { GameIdReference(owner, GameIdKind.PREFAB, it) } +
        GameIdReference(owner, GameIdKind.ITEM, weapon.ammoType)
    references.filter { it.id.isNotBlank() }
}
