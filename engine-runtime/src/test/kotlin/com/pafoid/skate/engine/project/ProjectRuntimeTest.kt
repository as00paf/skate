package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.defaultSaveDirectory
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.quests.QuestCompleted
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.LevelCurve
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRefusal
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ProjectRuntimeTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine()
    private val postProcess = PostProcessConfig()
    private val runtime = ProjectRuntime(engine, postProcess)

    private fun project() = Project(
        name = "RuntimeTest",
        projectPath = File(dir, "RuntimeTest.skateproject").path,
        defaultScene = "Scenes/MainScene.scene",
        scenesPath = emptyList(),
        physicsSolverIterations = 25,
        physicsBackend = PhysicsBackend.SIMPLE,
        postProcess = PostProcessProfile(ssaoEnabled = true),
        online = ONLINE,
    )

    @AfterEach
    fun resetGlobals() = runtime.reset()

    @Test
    fun Apply_FromTheFolder_SetsTheProjectsEngineSettings() {
        runtime.apply(project(), packed = false)

        assertEquals(dir.absoluteFile, engine.serializer.assetPaths.projectRoot)
        assertEquals(25, Physics3DFactory.solverIterations)
        assertEquals(PhysicsBackend.SIMPLE, Physics3DFactory.defaultBackend)
        assertEquals(PostProcessProfile(ssaoEnabled = true), postProcess.projectDefaults)
        assertNotNull(engine.gameSaves)
    }

    @Test
    fun Apply_FromTheFolder_KeepsTheSavesInTheProject_ApartFromTheGamesAndASameNamedProjects() {
        val other = File(dir, "copy/RuntimeTest.skateproject")
        runtime.apply(project(), packed = false)
        val saves = requireNotNull(engine.gameSaves).store
        assertTrue(saves.directory.startsWith(dir.absoluteFile), saves.directory.path)
        saves.save("best", SaveGame())

        runtime.apply(project().copy(projectPath = other.path), packed = false)
        val others = requireNotNull(engine.gameSaves).store
        assertTrue(others.directory.startsWith(other.absoluteFile.parentFile), others.directory.path)
        assertEquals(emptyList<String>(), others.slots())

        runtime.apply(project(), packed = true)
        assertEquals(defaultSaveDirectory("RuntimeTest"), requireNotNull(engine.gameSaves).store.directory)
    }

    @Test
    fun Apply_Packed_KeepsReferencesRelative() {
        runtime.apply(project(), packed = true)

        assertNull(engine.serializer.assetPaths.projectRoot)
    }

    @Test
    fun Reset_PutsTheEngineDefaultsBack() {
        runtime.apply(project(), packed = false)
        runtime.reset()

        assertNull(engine.serializer.assetPaths.projectRoot)
        assertEquals(SolverIterations.DEFAULT, Physics3DFactory.solverIterations)
        assertEquals(PhysicsBackend.BULLET, Physics3DFactory.defaultBackend)
        assertEquals(PostProcessProfile(), postProcess.projectDefaults)
        assertNull(engine.gameSaves)
    }

    @Test
    fun Reset_AfterAPackedGame_DropsTheSurfacesPackResolver() {
        val resolver = AssetsResolver(Serializer(), LoggerService()).apply { initialize(Atlas(), ByteArray(0), 0) }
        ProjectSurfaces.sync(AssetPaths().apply { pack = resolver })
        assertSame(resolver, ProjectSurfaces.source)

        runtime.reset()

        assertNull(ProjectSurfaces.source)
        assertTrue(ProjectSurfaces.current.isEmpty())
    }

    @Test
    fun Online_RoundTripsThroughTheProjectFile() {
        val json = Serializer().json
        val text = json.encodeToString(Project.serializer(), project())

        assertEquals(ONLINE, json.decodeFromString(Project.serializer(), text).online)
    }

    @Test
    fun Apply_SetsTheOnlineConfig() {
        runtime.apply(project(), packed = true)

        assertEquals(ONLINE, OnlineConfig.settings)
        assertEquals(defaultSaveDirectory("RuntimeTest").parentFile, OnlineConfig.dataDirectory)
    }

    @Test
    fun Reset_ClearsTheOnlineConfig() {
        runtime.apply(project(), packed = true)
        runtime.reset()

        assertEquals(OnlineSettings(), OnlineConfig.settings)
        assertNull(OnlineConfig.dataDirectory)
    }

    @Test
    fun Skills_AreDefinedWhenTheProjectOpens() {
        data(SkillSet.FILE_NAME, SKILLS.encode())

        runtime.apply(project(), packed = false)

        assertEquals(SKILLS, engine.skills.set)
        assertEquals(emptyList<String>(), warnings())
    }

    @Test
    fun Skills_AnUnreadableFileWarnsAndLeavesNone() {
        engine.skills.define(SKILLS)
        data(SkillSet.FILE_NAME, "{ not json")

        runtime.apply(project(), packed = false)

        assertEquals(SkillSet(), engine.skills.set)
        assertTrue(warnings().single().startsWith("Could not read game.skills"))
    }

    @Test
    fun Skills_AnInvalidSetWarnsAndLeavesNone() {
        data(SkillSet.FILE_NAME, SKILLS.copy(trees = emptyList()).encode())

        runtime.apply(project(), packed = false)

        assertEquals(SkillSet(), engine.skills.set)
        assertTrue(warnings().single().startsWith("Skills ignored"))
    }

    @Test
    fun Skills_AProjectWithoutTheFileHasNoneAndNoWarning() {
        engine.skills.define(SKILLS)

        runtime.apply(project(), packed = false)

        assertEquals(SkillSet(), engine.skills.set)
        assertEquals(emptyList<String>(), warnings())
    }

    @Test
    fun Skills_ARequiredQuestTheProjectLacksWarnsOnceAndKeepsTheSkills() {
        data(SkillSet.FILE_NAME, QUEST_SKILLS.encode())

        runtime.apply(project(), packed = false)

        assertEquals(QUEST_SKILLS, engine.skills.set)
        assertEquals(listOf("Skill 'dash' requires unknown quest 'rescue'"), warnings())
    }

    @Test
    fun Skills_UnlockAfterTheProjectsQuestCompletes() {
        data(QuestSet.FILE_NAME, QuestSet(listOf(QuestDefinition("rescue", "t", "d"))).encode())
        data(SkillSet.FILE_NAME, QUEST_SKILLS.encode())
        runtime.apply(project(), packed = false)

        assertEquals(emptyList<String>(), warnings())
        assertEquals(SkillRefusal.QUEST, engine.skills.canUnlock(DEFAULT_SKILL_PROFILE, "dash"))
        engine.quests.start("rescue")
        assertTrue(engine.skills.unlock(DEFAULT_SKILL_PROFILE, "dash"))
    }

    @Test
    fun Skills_AreDefinedBeforeAQuestThatCompletesOnOpen() {
        data(QuestSet.FILE_NAME, QuestSet(listOf(QuestDefinition("intro", "t", "d", autoStart = true))).encode())
        data(SkillSet.FILE_NAME, SKILLS.encode())
        val defined = ArrayList<SkillSet>()
        engine.eventSystem.subscribe<QuestCompleted> { defined += engine.skills.set }

        runtime.apply(project(), packed = false)

        assertEquals(listOf(SKILLS), defined)
    }

    @Test
    fun Skills_ProgressIsKeptInTheProjectsSaves() {
        data(SkillSet.FILE_NAME, SKILLS.encode())
        runtime.apply(project(), packed = false)
        engine.skills.unlock(DEFAULT_SKILL_PROFILE, "dash")
        val save = SaveGame()
        val saves = requireNotNull(engine.gameSaves)
        saves.capture(Scene("S"), save)
        engine.skills.reset()

        saves.apply(save, Scene("S"))

        assertEquals(1, engine.skills.progress().rank("dash"))
    }

    @Test
    fun Reset_DropsTheSkillProgressOfTheClosedProject() {
        data(SkillSet.FILE_NAME, SKILLS.encode())
        runtime.apply(project(), packed = false)
        engine.skills.unlock(DEFAULT_SKILL_PROFILE, "dash")

        runtime.reset()

        assertEquals(0, engine.skills.progress().rank("dash"))
    }

    private fun data(name: String, text: String) =
        File(dir, "Assets/Data/$name").apply { parentFile.mkdirs() }.writeText(text)

    private fun warnings() = engine.logger.logs.filter { it.level == LogLevel.WARN }.map { it.message }

    private companion object {
        val SKILLS = SkillSet(
            trees = listOf(SkillTree("body", "body")),
            skills = listOf(SkillDefinition("dash", "body", "dash.name", "dash.desc")),
            levels = LevelCurve(startingPoints = 1),
        )
        val QUEST_SKILLS = SKILLS.copy(skills = SKILLS.skills.map { it.copy(requiresQuests = listOf("rescue")) })
        val ONLINE = OnlineSettings(
            serviceUrl = "https://scores.example.com",
            gameId = "runtime-test",
            leaderboards = listOf(OnlineBoard(id = "lap", order = BoardOrder.ASCENDING, maxScore = 600_000)),
        )
    }
}
