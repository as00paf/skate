package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.input.BindingOperation
import com.pafoid.skate.editor.commands.input.snapshot
import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.editor.project.ProjectWizard
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.project.AspectMode
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.video.VideoPreset
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertIs

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SettingsOpsTest {
    private val dir = createTempDirectory("skate-settings-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val project get() = session.project

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): Boolean {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return result.changed
    }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    @Test
    fun DisplayAspect_SetsAFixedLetterbox_KeepsWhatIsLeftOut_UndoRestores() {
        val before = project.display
        val undoCount = session.undoRedo.getUndoCount()

        assertTrue(ok(ProjectSettingsOps.setDisplayAspect, """{"mode":"fixed","aspect":"21:9","barColor":"102030"}"""))
        assertEquals(DisplaySettings(AspectMode.FIXED, 21f / 9f, "#102030"), project.display)
        assertTrue(ok(ProjectSettingsOps.setDisplayAspect, """{"mode":"ADAPTIVE"}"""))
        val kept = DisplaySettings(AspectMode.ADAPTIVE, 21f / 9f, "#102030")
        assertEquals(kept, project.display, "aspect and colour kept")
        assertFalse(ok(ProjectSettingsOps.setDisplayAspect, """{"mode":"ADAPTIVE"}"""), "already set")

        val op = ProjectSettingsOps.setDisplayAspect
        assertTrue(failed(op, """{"mode":"FIXED","aspect":"16:0"}""").contains("'aspect'"))
        assertTrue(failed(op, """{"mode":"FIXED","barColor":"blue"}""").contains("'barColor'"))
        assertTrue(failed(op, """{"mode":"STRETCH"}""").contains("ADAPTIVE"))

        assertTrue(session.undo())
        assertTrue(session.undo())
        assertEquals(before, project.display)
        assertEquals(undoCount, session.undoRedo.getUndoCount())
    }

    @Test
    fun Display_TogglesFullscreenAndVsync_RoundTripsTheProjectFile_UndoRestores() {
        val before = project.fullscreen to project.vsync
        val undoCount = session.undoRedo.getUndoCount()
        val op = ProjectSettingsOps.setDisplay

        assertTrue(ok(op, """{"fullscreen":${!before.first}}"""))
        assertEquals(!before.first to before.second, project.fullscreen to project.vsync, "vsync kept")
        assertTrue(ok(op, """{"vsync":"${!before.second}"}"""), "a CLI string value parses too")
        assertEquals(!before.first to !before.second, project.fullscreen to project.vsync, "fullscreen kept")
        assertFalse(ok(op, """{"fullscreen":${!before.first},"vsync":${!before.second}}"""), "already set")

        assertTrue(call(SaveOps.saveProject, "{}") is OpResult.Ok)
        val saved = ProjectFileReader.read(session.engine.serializer, projectFile)
        assertEquals(!before.first to !before.second, saved.fullscreen to saved.vsync, "the .skateproject keeps both")

        assertTrue(failed(op, "{}").contains("'fullscreen', 'vsync'"))
        assertTrue(op in OperationSearch.search("fullscreen"), "skate ops --grep fullscreen finds it")
        assertTrue(failed(op, """{"vsync":"maybe"}""").contains("true or false"))

        assertTrue(session.undo())
        assertTrue(session.undo())
        assertEquals(before, project.fullscreen to project.vsync)
        assertEquals(undoCount, session.undoRedo.getUndoCount())
        assertTrue(call(SaveOps.saveProject, "{}") is OpResult.Ok)
    }

    @Test
    fun GraphicsQuality_ChangesTheProject_UndoRestores_SameValueIsANoOp() {
        val before = project.graphicsQuality
        val other = GraphicsQuality.entries.first { it != before }
        val undoCount = session.undoRedo.getUndoCount()

        assertTrue(ok(ProjectSettingsOps.setGraphicsQuality, """{"quality":"${other.name.lowercase()}"}"""))
        assertEquals(other, project.graphicsQuality)
        assertTrue(session.undo())
        assertEquals(before, project.graphicsQuality)

        assertFalse(ok(ProjectSettingsOps.setGraphicsQuality, """{"quality":"${before.name}"}"""), "already set")
        assertEquals(undoCount, session.undoRedo.getUndoCount(), "a no-op adds nothing to the history")
    }

    @Test
    fun Languages_SetSupportedAndStartup_UndoRestores() {
        val before = project.supportedLanguages to project.startupLanguage
        assertEquals("", before.second, "a new project starts in the player's language")
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"en, fr ,en,de"}"""))
        assertEquals(listOf("en", "fr", "de"), project.supportedLanguages)
        assertEquals("", project.startupLanguage, "it still does")
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"en,fr","startup":"en"}"""))
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"de,fr"}"""))
        assertEquals("de", project.startupLanguage, "the first when the current one is no longer offered")
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"de,fr","startup":"fr"}"""))
        assertEquals("fr", project.startupLanguage)
        assertFalse(ok(ProjectSettingsOps.setLanguages, """{"languages":"de,fr","startup":"fr"}"""), "already set")
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"de,fr","startup":"system"}"""))
        assertEquals("", project.startupLanguage)
        assertTrue(failed(ProjectSettingsOps.setLanguages, """{"languages":"de","startup":"it"}""").contains("'startup' must be one of"))
        assertTrue(failed(ProjectSettingsOps.setLanguages, """{"languages":" , "}""").contains("at least one"))
        repeat(5) { session.undo() }
        assertEquals(before, project.supportedLanguages to project.startupLanguage)
    }

    @Test
    fun Languages_InvalidCodes_AreRefusedByName_AndUntranslatedLanguagesAreNot() {
        val before = project.supportedLanguages
        val invalid = listOf("xx", "english", "fra", "fr-QQ", "f", "und")
        val message = failed(ProjectSettingsOps.setLanguages, """{"languages":"en,${invalid.joinToString(",")}"}""")
        assertTrue(invalid.joinToString { "'$it'" } in message, message)
        assertFalse("'en'" in message, message)
        assertEquals(before, project.supportedLanguages)

        val valid = listOf("ja", "fil", "pt-BR", "pt_BR", "zh-Hant", "es-419")
        assertTrue(ok(ProjectSettingsOps.setLanguages, """{"languages":"${valid.joinToString(",")}"}"""))
        assertEquals(valid, project.supportedLanguages)
        session.undo()
    }

    @Test
    fun BadArguments_AreReportedNotThrown() {
        assertTrue(failed(ProjectSettingsOps.setShadowQuality, """{"quality":"extreme"}""").contains("must be one of"))
        assertTrue(failed(ProjectSettingsOps.setMsaaSamples, """{"samples":3}""").contains("samples"))
        assertTrue(failed(ProjectSettingsOps.setCollisionLayers, """{"table":{"names":5}}""").contains("not valid"))
        assertTrue(failed(ProjectSettingsOps.setPauseMenuEntryShown, """{"entry":"Resume","shown":false}""").contains("entry"))
        val blank = failed(ProjectSettingsOps.setPauseMenuOptionShown, """{"option":" ","shown":false}""")
        assertTrue(blank.contains("option"), blank)
    }

    @Test
    fun PhysicsRate_DrivesTheEngineFixedStep() {
        val before = project.physicsFPS
        assertTrue(ok(ProjectSettingsOps.setPhysicsRate, """{"stepsPerSecond":${if (before == 120) 90 else 120}}"""))
        val rate = project.physicsFPS
        assertEquals(1f / rate, session.engine.systemManager.fixedTimeStep, 1e-6f)
        session.undo()
        assertEquals(before, project.physicsFPS)
    }

    @Test
    fun CollisionLayers_TakeTheProjectFileJson() {
        val table = project.collisionLayers.withName(7, "Rails")
        val args = JsonObject(mapOf("table" to Json.encodeToJsonElement(CollisionLayerTable.serializer(), table)))
        assertTrue(ProjectSettingsOps.setCollisionLayers.invoke(session, args).changed)
        assertEquals("Rails", project.collisionLayers.nameOf(7))
        session.undo()
        assertNull(project.collisionLayers.nameOf(7))
    }

    @Test
    fun ReplaySettings_ReachTheEngineAndTheFile_UndoRestores() {
        val before = project.replay
        val args = """{"settings":{"seconds":900,"recordRate":60,"preset":"SMALL","outputFolder":" Clips "}}"""
        assertTrue(call(ReplaySettingsOps.setReplaySettings, args).changed)
        val expected = ReplayOptions(300f, 60f, VideoPreset.SMALL, outputFolder = "Clips")
        assertEquals(expected, project.replay)
        assertEquals(expected, session.engine.replayOptions)
        assertTrue(call(ReplaySettingsOps.setIncludeVideoExport, """{"include":true}""").changed)
        assertTrue(call(SaveOps.saveProject, "{}") is OpResult.Ok)
        val saved = ProjectFileReader.read(session.engine.serializer, projectFile)
        assertEquals(expected to true, saved.replay to saved.includeVideoExport)

        session.undo()
        session.undo()
        assertEquals(before, project.replay)
        assertEquals(before, session.engine.replayOptions)
        assertFalse(project.includeVideoExport)
    }

    @Test
    fun NetConfig_SetsOwnerLimitsAndNetActions_UndoRestores_BadLimitsFail() {
        val before = project.network
        val config = before.copy(maxOwnerSpeed = 42.5f, maxOwnerJump = 3f, netActions = listOf("Jump", "Brake"))
        val args = JsonObject(mapOf("config" to Json.encodeToJsonElement(NetConfig.serializer(), config)))
        assertTrue(ProjectSettingsOps.setNetConfig.invoke(session, args).changed)
        assertEquals(42.5f, project.network.maxOwnerSpeed)
        assertEquals(3f, project.network.maxOwnerJump)
        assertEquals(listOf("Jump", "Brake"), project.network.netActions)
        assertEquals(project.network, NetSettings.config, "sessions started afterwards use it")

        session.undo()
        assertEquals(before, project.network)
        val badSpeed = failed(ProjectSettingsOps.setNetConfig, """{"config":{"maxOwnerSpeed":0}}""")
        assertTrue(badSpeed.contains("maxOwnerSpeed"), badSpeed)
        val badJump = failed(ProjectSettingsOps.setNetConfig, """{"config":{"maxOwnerJump":-1}}""")
        assertTrue(badJump.contains("maxOwnerJump"), badJump)
    }

    @Test
    fun Metadata_RefusesTheNamesNewProjectRefuses_ButKeepsAnOldOneEditable() {
        val before = project.name
        for (bad in listOf("Orange & Co: Rider", " ", "CON")) {
            val expected = ProjectCreator(Serializer()).problems(bad, dir, NewProjectSettings()).first()
            assertEquals(expected, ProjectWizard.nameProblem(bad))
            val message = failed(ProjectSettingsOps.setMetadata, """{"name":"$bad"}""")
            assertTrue(message.startsWith("Invalid project name"), message)
        }
        assertEquals(before, project.name)

        project.name = "Orange & Co: Rider"
        assertTrue(ok(ProjectSettingsOps.setMetadata, """{"name":"Orange & Co: Rider","version":"9.9"}"""))
        assertTrue(ok(ProjectSettingsOps.setMetadata, """{"name":" Orange & Co Rider "}"""))
        assertEquals("Orange & Co Rider", project.name)
        project.name = before
    }

    @Test
    fun Seed_Takes64BitValues_DefaultScene_TakesANameOrPath() {
        assertTrue(ok(ProjectSettingsOps.setRandomSeed, """{"seed":"9000000000"}"""))
        assertEquals(9_000_000_000L, project.randomSeed)

        val scene = project.scenesPath.first()
        ok(ProjectSettingsOps.setDefaultScene, """{"scene":"${File(scene).nameWithoutExtension}"}""")
        assertEquals(scene, project.defaultScene)
        assertTrue(failed(ProjectSettingsOps.setDefaultScene, """{"scene":"Nope"}""").contains("not in the project"))
    }

    @Test
    fun Lod_MissingValuesFollowTheQuality() {
        ok(ProjectSettingsOps.setLod, """{"errorScale":2.0,"bias":1}""")
        assertEquals(2f, project.lodErrorScale)
        assertEquals(1, project.lodBias)
        ok(ProjectSettingsOps.setLod, "{}")
        assertNull(project.lodErrorScale)
        assertNull(project.lodBias)
    }

    @Test
    fun MsaaSamples_FollowTheQuality_UntilSet_AndAgainWithoutANumber() {
        fun after(op: Operation<*>, args: String): Int {
            ok(op, args)
            return MsaaSettings.samples
        }
        assertEquals(4, after(ProjectSettingsOps.setGraphicsQuality, """{"quality":"ULTRA"}"""))
        assertEquals(8, after(ProjectSettingsOps.setMsaaSamples, """{"samples":8}"""))
        assertEquals(8, after(ProjectSettingsOps.setGraphicsQuality, """{"quality":"LOW"}"""))
        assertEquals(0, after(ProjectSettingsOps.setMsaaSamples, "{}"))
        assertNull(project.msaaSamples)
        session.undo()
        assertEquals(8, MsaaSettings.samples)
        repeat(3) { session.undo() }
        assertEquals(2, MsaaSettings.samples, "the showcase template follows its High quality")
    }

    @Test
    fun PauseRowAndGameLanguage_AreWrittenToGameSettings() {
        val file = gameSettingsFileIn(project.getProjectDirectory())
        fun saved() = GameSettingsStore(file, LoggerService()).settings

        assertTrue(ok(ProjectSettingsOps.setPauseMenuEntryShown, """{"entry":"${PauseMenu.RESTART}","shown":false}"""))
        assertTrue(PauseMenu.RESTART in saved().hiddenEntries)
        session.undo()
        assertFalse(PauseMenu.RESTART in saved().hiddenEntries)

        val hide = """{"option":"engine.frameRate","shown":false}"""
        assertTrue(ok(ProjectSettingsOps.setPauseMenuOptionShown, hide))
        assertEquals(setOf("engine.frameRate"), saved().hiddenOptions)
        assertFalse(ok(ProjectSettingsOps.setPauseMenuOptionShown, hide), "already hidden")
        session.undo()
        assertEquals(emptySet<String>(), saved().hiddenOptions)

        val other = if (session.engine.gameLocale.strings.locale == "fr") "en" else "fr"
        assertTrue(ok(ProjectSettingsOps.setGameLanguage, """{"locale":"$other"}"""))
        assertEquals(other, saved().locale)

        val unknown = JsonObject(mapOf("locale" to JsonPrimitive("english")))
        val refused = assertIs<OpResult.Failed>(ProjectSettingsOps.setGameLanguage.invoke(session, unknown))
        assertTrue("'english'" in refused.message, refused.message)
        assertEquals(other, saved().locale)
    }

    @Test
    fun DeadZonesAndRumble_EditTheProject_AndSaveIt() {
        val mappings = project.gameplaySettings.inputMappings
        val after = mappings.deadZones.snapshot().also { it.leftStick = it.leftStick.copy(inner = 0.31f) }
        val args = JsonObject(mapOf("deadZones" to Json.encodeToJsonElement(DeadZoneSettings.serializer(), after)))
        assertTrue(InputSettingsOps.setDeadZones.invoke(session, args).changed)
        assertEquals(0.31f, mappings.deadZones.leftStick.inner)
        assertTrue(projectFile.readText().contains("0.31"), "saved at once, as in the editor")

        assertTrue(ok(InputSettingsOps.setRumbleProfiles, """{"profiles":{"profiles":[{"id":"hit","strong":1.0}]}}"""))
        assertEquals(listOf("hit"), mappings.rumbleProfiles.map { it.id })
        session.undo()
        assertFalse(mappings.rumbleProfiles.any { it.id == "hit" })
    }

    @Test
    fun KeyBindings_EditTheSessionsInputSystem_OrTheMapTheEditorPasses() {
        val engineMap = session.engine.systemManager.getSystem<InputSystem>().orFail().actionMap
        assertTrue(call(InputSettingsOps.editBindings, """{"kind":"clear","action":"ui.confirm"}""").changed)
        assertTrue(engineMap.bindings(UiNavigationActions.CONFIRM).isEmpty())
        session.undo()
        assertTrue(engineMap.bindings(UiNavigationActions.CONFIRM).isNotEmpty())

        val map = UiNavigationActions.register(ActionMap())
        val rebind = BindingOperation.Rebind(UiNavigationActions.CONFIRM, null, ActionBinding.Key(70))
        val result = InputSettingsOps.editBindings.run(session, InputSettingsOps.BindingEdit(rebind, InputSettingsOps.InputTarget(map, null)))
        assertTrue(result.changed, "$result")
        assertTrue(ActionBinding.Key(70) in map.bindings(UiNavigationActions.CONFIRM))
        session.undo()
        assertFalse(ActionBinding.Key(70) in map.bindings(UiNavigationActions.CONFIRM))
    }

    @Test
    fun InputBindings_AreGivenByName() {
        fun actions(defaults: String) =
            """{"actions":{"version":1,"actions":[{"id":"cli.dash","name":"Dash","defaults":[$defaults]}]}}"""
        val named = """{"type":"pad","button":"dpad_up"},{"type":"pad","button":"rs"},{"type":"pad","button":9},""" +
            """{"type":"key","key":"5"},{"type":"mouse","button":"right"},{"type":"axis","axis":"left_y","scale":-1}"""
        assertTrue(ok(InputSettingsOps.editProjectActions, actions(named)))
        val input = session.engine.systemManager.getSystem<InputSystem>().orFail()
        val expected = listOf(
            ActionBinding.GamepadButton(GamepadConstants.BUTTON_DPAD_UP),
            ActionBinding.GamepadButton(GamepadConstants.BUTTON_RS),
            ActionBinding.GamepadButton(9),
            ActionBinding.Key('5'.code),
            ActionBinding.MouseButton(1),
            ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_Y, -1f),
        )
        assertEquals(expected, input.projectActions.current.actions.single { it.id == "cli.dash" }.defaults)
        session.undo()

        val unknown = failed(InputSettingsOps.editProjectActions, actions("""{"type":"pad","button":"up"}"""))
        assertTrue("'up'" in unknown && "dpad_up 10" in unknown, unknown)
        val directed = failed(InputSettingsOps.editProjectActions, actions("""{"type":"axis","axis":"left_y.neg"}"""))
        assertTrue("left_y 1" in directed, directed)
    }

    @Test
    fun Save_WritesASceneByName_AndTheProjectFile() {
        val scene = session.scenes.first().name
        assertTrue(call(SaveOps.saveScene, """{"scene":"$scene"}""") is OpResult.Ok)
        assertTrue(failed(SaveOps.saveScene, """{"scene":"Nope"}""").contains("not found"))
        assertTrue(call(SaveOps.saveProject, "{}") is OpResult.Ok)
    }
}
