package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import kotlinx.serialization.SerializationException

/** Defines the open project's `Assets/Data/game.*` files in the engine's services; a missing file defines none. */
internal class ProjectGameData(private val engine: Engine) {
    private val assetPaths get() = engine.serializer.assetPaths

    fun load() {
        loadAchievements()
        loadSkills()
        loadQuests()
        warnAboutUnknownQuests(engine)
        loadCurrencies()
        loadWeapons()
    }

    private fun loadAchievements() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${AchievementSet.FILE_NAME}"))
        if (text == null) {
            engine.achievements.define(AchievementSet())
            return
        }
        try {
            engine.achievements.define(AchievementSet.decode(text))
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${AchievementSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadCurrencies() {
        val currencies = assetPaths.readText(ProjectLayout.assetPath("Data/game.${CurrencySet.EXTENSION}"))
        val shops = assetPaths.readText(ProjectLayout.assetPath("Data/game.${ShopSet.EXTENSION}"))
        try {
            engine.currency.define(currencies?.let(CurrencySet::decode) ?: CurrencySet())
            engine.shops.define(shops?.let(ShopSet::decode) ?: ShopSet())
        } catch (e: SerializationException) {
            engine.logger.log("Could not read the currencies or shops: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadWeapons() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/game.${WeaponSet.EXTENSION}"))
        try {
            engine.weapons.define(text?.let(WeaponSet::decode) ?: WeaponSet())
        } catch (e: SerializationException) {
            engine.logger.log("Could not read the weapons: ${e.message}", LogLevel.WARN)
        }
    }

    private fun loadQuests() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${QuestSet.FILE_NAME}"))
        if (text == null) {
            engine.quests.define(QuestSet())
            return
        }
        try {
            engine.quests.define(QuestSet.decode(text))
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${QuestSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
        }
    }

    /** Before [loadQuests]: a quest that completes as it is defined can give XP. */
    private fun loadSkills() {
        val text = assetPaths.readText(ProjectLayout.assetPath("Data/${SkillSet.FILE_NAME}"))
        val set = try {
            text?.let(SkillSet::decode) ?: SkillSet()
        } catch (e: SerializationException) {
            engine.logger.log("Could not read ${SkillSet.FILE_NAME}: ${e.message}", LogLevel.WARN)
            SkillSet()
        }
        engine.skills.define(set)
    }
}

private fun warnAboutUnknownQuests(engine: Engine) {
    val used = engine.skills.set
    val questWarnings = used.warnings(quests = engine.quests.all.map { it.id }.toSet()) - used.warnings().toSet()
    questWarnings.forEach { engine.logger.log(it, LogLevel.WARN) }
}
