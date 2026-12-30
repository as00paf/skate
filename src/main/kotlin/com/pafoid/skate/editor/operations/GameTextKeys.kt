package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.weapons.WeaponSet

internal data class GameTextUse(val key: String, val owner: String)

internal object GameTextKeys {
    fun of(session: EditorSession): List<GameTextUse> =
        listOf(::currencies, ::shops, ::quests, ::skills, ::achievements, ::weapons).flatMap { it(session) }
            .filter { it.key.isNotEmpty() }

    private fun currencies(session: EditorSession) = CurrencySetFile.load(CurrencySetFile.of(session)).set.currencies
        .flatMap { uses("currency '${it.id}'", it.nameKey, it.symbolKey) }

    private fun shops(session: EditorSession) = ShopSetFile.load(ShopSetFile.of(session)).set.shops
        .flatMap { uses("shop '${it.id}'", it.nameKey) }

    private fun quests(session: EditorSession) = QuestSetFile.load(QuestSetFile.of(session)).set.quests
        .flatMap { quest ->
            uses("quest '${quest.id}'", quest.titleKey, quest.descriptionKey) + quest.objectives.flatMap {
                uses("objective '${it.id}' of quest '${quest.id}'", it.descriptionKey)
            }
        }

    private fun skills(session: EditorSession) = SkillSetFile.load(SkillSetFile.of(session)).set.let { set ->
        set.trees.flatMap { uses("skill tree '${it.id}'", it.nameKey) } +
            set.skills.flatMap { uses("skill '${it.id}'", it.nameKey, it.descriptionKey) }
    }

    private fun achievements(session: EditorSession) =
        AchievementSetFile.load(AchievementSetFile.of(session)).set.achievements
            .flatMap { uses("achievement '${it.id}'", it.titleKey, it.descriptionKey) }

    private fun weapons(session: EditorSession) =
        CurrencyOps.read(WeaponOps.weaponsFile(session), ::WeaponSet) { WeaponSet.decode(it) }.weapons
            .flatMap { uses("weapon '${it.id}'", it.nameKey) }

    private fun uses(owner: String, vararg keys: String) = keys.map { GameTextUse(it, owner) }
}
