package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.gameplay.achievements.AchievementDefinition
import com.pafoid.skate.engine.gameplay.achievements.AchievementSet
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.ProjectStrings
import com.pafoid.skate.engine.utils.AssetsPacker
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class PackedGameDataTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine()
    private val runtime = ProjectRuntime(engine, PostProcessConfig())

    @AfterEach
    fun closeProject() = runtime.reset()

    @Test
    fun ExportedGame_HasTheDataFilesOfItsProject() {
        val skillsAtQuestEnd = ArrayList<SkillSet>()
        engine.eventSystem.subscribe<QuestCompleted> { skillsAtQuestEnd += engine.skills.set }
        assertTrue(openExportedPack())

        assertEquals(ACHIEVEMENTS.achievements, engine.achievements.all)
        assertEquals(QUESTS.quests, engine.quests.all)
        assertEquals(CURRENCIES.currencies, engine.currency.all)
        assertEquals(SHOPS.shops, engine.shops.all)
        assertEquals(WEAPONS.weapons, engine.weapons.all)
        assertEquals(SKILLS, engine.skills.set)
        assertEquals(listOf(SKILLS), skillsAtQuestEnd)
    }

    @Test
    fun ExportedGame_HasItsTextInThePlayersLanguage_WhileTheFirstSceneOpens() {
        val settings = GameSettingsStore(File(dir, "game.settings.json"), engine.logger)
        settings.update { it.copy(locale = "fr", localeChosen = true) }
        engine.gameLocale.attach(settings)
        val read = ArrayList<String>()
        engine.eventSystem.subscribe<SceneAction.Opened> { read += engine.gameStrings.getString("coins.name") }

        assertTrue(openExportedPack())
        engine.gameLocale.set("en")
        read += engine.gameStrings.getString("coins.name")

        assertEquals(listOf("Pièces", "Coins"), read)
        runtime.reset()
        assertFalse(engine.gameStrings.hasString("coins.name"))
    }

    private fun openExportedPack(): Boolean {
        val pack = ByteArrayPackSource(exportedPack().readBytes())
        val (header, headerSize) = readFileHeader(pack)
        val atlas = checkNotNull(header) { "no header in the pack" }
        val project = checkNotNull(loadProjectAndIcon(pack, atlas, headerSize).first) { "no project in the pack" }
        return runtime.openPacked(project, pack, atlas, headerSize)
    }

    private fun exportedPack(): File {
        val root = File(dir, "Game").also { ProjectLayout.create(it) }
        val paths = AssetPaths().apply {
            projectRoot = root.absoluteFile
            engineDefaults = EngineDefaultResolver()
        }
        val serializer = Serializer(paths)
        val scene = File(ProjectLayout.scenesDir(root), "Main.scene")
        scene.writeText(serializer.encodeFile(FileKind.SCENE, Scene("Main")))
        DATA_FILES.forEach { (name, text) ->
            File(root, ProjectLayout.assetPath("Data/$name")).apply { parentFile.mkdirs() }.writeText(text)
        }
        ProjectStrings.file(root).writeText("coins.name=Coins\n")
        File(ProjectLayout.assetsDir(root), "strings_fr.properties").writeText("coins.name=Pièces\n")
        val projectFile = File(root, "Game.skateproject")
        val project = Project(
            name = "PackedGameData",
            projectPath = projectFile.absolutePath,
            defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
        )
        projectFile.writeText(serializer.encodeFile(FileKind.PROJECT, project))
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))
        root.deleteRecursively()
        return File(out, AssetsPacker.BIN_FILE)
    }

    private companion object {
        val ACHIEVEMENTS = AchievementSet(listOf(AchievementDefinition("first", "t", "d")))
        val QUESTS = QuestSet(listOf(QuestDefinition("intro", "t", "d", autoStart = true)))
        val CURRENCIES = CurrencySet(listOf(CurrencyDefinition("coins", "coins.name", initial = 5)))
        val POTION = ShopEntry("potion", mapOf("coins" to 2L))
        val SHOPS = ShopSet(listOf(ShopDefinition("kiosk", "kiosk.name", listOf(POTION))))
        val WEAPONS = WeaponSet(listOf(WeaponDefinition("pistol")))
        val SKILLS = SkillSet(
            trees = listOf(SkillTree("body", "body")),
            skills = listOf(SkillDefinition("dash", "body", "dash.name", "dash.desc")),
        )
        val DATA_FILES = mapOf(
            AchievementSet.FILE_NAME to ACHIEVEMENTS.encode(),
            QuestSet.FILE_NAME to QUESTS.encode(),
            "game.${CurrencySet.EXTENSION}" to CURRENCIES.encode(),
            "game.${ShopSet.EXTENSION}" to SHOPS.encode(),
            "game.${WeaponSet.EXTENSION}" to WEAPONS.encode(),
            SkillSet.FILE_NAME to SKILLS.encode(),
        )
    }
}
