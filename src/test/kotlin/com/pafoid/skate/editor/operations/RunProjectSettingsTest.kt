package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.project.ProjectFileReader
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.net.NetSettings
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.platform.PlatformSettings
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class RunProjectSettingsTest {
    private val dir = createTempDirectory("skate-run-settings").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    init {
        edit(
            ProjectLifecycleOps.create,
            """{"name":"Runner","folder":"${dir.invariantSeparatorsPath}","template":"${EmptyTemplate.ID}",
                "copyEngineDefaults":false}""",
        )
        val script = "Assets/Scripts/Probe.lua"
        File(session.projectFile.parentFile, script).apply { parentFile.mkdirs() }.writeText(PROBE)
        val scene = session.scenes.single()
        scene.addChild(GameObject("Probe").addComponent(Transform()).addComponent(ScriptComponent(script)))
        scene.isDirty = true
        val name = scene.name
        edit(EntityOps.createPrimitive, """{"scene":"$name","type":"cube","name":"Ground","halfExtents":"10,0.5,10"}""")
        edit(
            EntityOps.createPrimitive,
            """{"scene":"$name","type":"sphere","name":"Ball","halfExtents":"0.5,0.5,0.5","body":"dynamic"}""",
        )
        edit(EntityOps.transform, """{"scene":"$name","entity":"Ball","position":"0,3,0"}""")
        session.save()
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun edit(op: Operation<*>, args: String) {
        val result = op.invoke(session, Json.parseToJsonElement(args).jsonObject)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private data class Seen(val ballRests: Boolean, val jumps: Boolean, val fastPhysics: Boolean)

    private fun run(clients: Int = 0): Seen {
        val before = session.engine.logger.logs.size
        val result = QueryOps.sceneRun.invoke(
            session,
            buildJsonObject {
                put("frames", 120)
                put("track", "Ball")
                put("input", """[{"frame":20,"code":"key.t","press":true},{"frame":40,"code":"key.t","press":false}]""")
                if (clients > 0) put("clients", clients)
            },
        )
        val data = checkNotNull(result as? OpResult.Ok) { "$result" }.data.jsonObject
        val ballY = data.getValue("tracked").jsonObject.getValue("Ball").jsonArray[1].jsonPrimitive.float
        val logs = session.engine.logger.logs.drop(before).map { it.message }
        val step = session.playEngine().engine.systemManager.fixedTimeStep
        return Seen(ballRests = ballY > 1f, jumps = logs.any { "PROBE jump" in it }, fastPhysics = step < 0.01f)
    }

    private fun change() {
        edit(
            InputSettingsOps.editBindings,
            """{"kind":"rebind","action":"jump","binding":{"type":"key","key":"t"},"resolution":"UNBIND_OTHERS"}""",
        )
        val table = Json.encodeToString(CollisionLayerTable.serializer(), NO_CONTACT)
        edit(ProjectSettingsOps.setCollisionLayers, """{"table":$table}""")
        edit(ProjectSettingsOps.setPhysicsRate, """{"stepsPerSecond":120}""")
    }

    @Test
    fun FirstRun_UsesTheSettingsChangedBeforeIt() {
        change()

        assertEquals(CHANGED, run())
    }

    @Test
    fun ScriptsFixedUpdate_StepsAtTheProjectsPhysicsRate() {
        assertEquals(List(60) { FIXED_60 }, fixedUpdatesOfOneSecond())

        edit(ProjectSettingsOps.setPhysicsRate, """{"stepsPerSecond":120}""")

        assertEquals(List(120) { FIXED_120 }, fixedUpdatesOfOneSecond())
    }

    private fun fixedUpdatesOfOneSecond(): List<String> {
        val script = File(session.projectFile.parentFile, "Assets/Scripts/Probe.lua")
        script.writeText(FIXED_PROBE)
        val before = session.engine.logger.logs.size
        val result = QueryOps.sceneRun.invoke(session, buildJsonObject { put("frames", 60) })
        assertTrue(result is OpResult.Ok, "$result")
        return session.engine.logger.logs.drop(before).map { it.message }
            .filter { "FIXED" in it }.map { "FIXED" + it.substringAfter("FIXED") }
    }

    @Test
    fun LaterRun_UsesTheSettingsChangedSinceTheLastOne_SavedOrNot() {
        assertEquals(ORIGINAL, run())
        val undoCount = session.undoRedo.getUndoCount()

        change()
        assertEquals(CHANGED, run())
        session.save()
        assertEquals(CHANGED, run())

        while (session.undoRedo.getUndoCount() > undoCount) session.undo()
        assertEquals(ORIGINAL, run())
    }

    @Test
    fun OnlineRun_UsesTheSettingsChangedBeforeIt_AndLeavesThemInTheSession() {
        change()

        assertEquals(CHANGED, run(clients = 1))
        assertEquals(NO_CONTACT, Physics3DFactory.collisionLayers)
        assertEquals(CHANGED, run())
    }

    @Test
    fun Run_LeavesEverySettingOfTheSessionAsItWasSet() {
        edit(AudioOps.editBuses, """{"audio":{"musicVolume":0.25}}""")
        edit(ProjectSettingsOps.setSolverIterations, """{"iterations":23}""")
        edit(ProjectSettingsOps.setPhysicsBackend, """{"backend":"SIMPLE"}""")
        edit(ProjectSettingsOps.setNetConfig, """{"config":{"maxPlayers":3}}""")
        edit(ProjectSettingsOps.setSteamSettings, """{"settings":{"appId":480}}""")
        edit(
            ProjectSettingsOps.setOnlineSettings,
            """{"settings":{"serviceUrl":"https://example.com","gameId":"runner"}}""",
        )
        edit(ReplaySettingsOps.setReplaySettings, """{"settings":{"seconds":7}}""")
        edit(LookOps.setPostProcessDefaults, """{"profile":{"sceneExposure":2.5}}""")
        val project = session.project
        val look = project.postProcess

        run()

        val engine = session.playEngine().engine
        assertEquals(23, Physics3DFactory.solverIterations)
        assertEquals(PhysicsBackend.SIMPLE, Physics3DFactory.defaultBackend)
        assertEquals(project.network, NetSettings.config)
        assertEquals(project.steam, PlatformSettings.steam)
        assertEquals(project.online, OnlineConfig.settings)
        assertEquals(project.replay, engine.replayOptions)
        assertEquals(0.25f, engine.audioEngine.mixer.bus(BusId.MUSIC).volume)
        assertEquals(look, project.postProcess, "the run does not put the saved look back in the project")
        assertEquals(look, PostProcessConfig.shared.projectDefaults)
        session.save()
        assertEquals(look, saved().postProcess)
        session.playEngine()
        assertFalse(session.projects.isProjectDirty)
    }

    @Test
    fun Run_LoadsASceneAddedToTheProjectSinceTheLastOne() {
        run()
        val first = session.scenes.first().sourceFile.orFail()
        val added = File(first.parentFile, "Added.scene").apply { writeText(first.readText()) }
        edit(ProjectSettingsOps.addScene, """{"scene":"${added.name}"}""")

        val open = session.playEngine().engine.sceneManager.openScenes.mapNotNull { it.sourceFile?.name }

        assertTrue(added.name in open, "$open")
        assertEquals(ORIGINAL, run())
    }

    @Test
    fun Run_InputSettingsOfTheRunAreItsOwnCopy() {
        run()
        edit(InputSettingsOps.setDeadZones, """{"deadZones":{"leftStick":{"inner":0.31}}}""")

        val mappings = session.playEngine().engine.systemManager.getSystem<InputSystem>().orFail().mappings

        assertEquals(0.31f, mappings.deadZones.leftStick.inner)
        assertTrue(mappings !== session.project.gameplaySettings.inputMappings)
    }

    private fun saved(): Project =
        ProjectFileReader.read(session.engine.serializer, session.projectFile)

    private companion object {
        val NO_CONTACT = CollisionLayerTable().withPair(0, 0, enabled = false)
        val ORIGINAL = Seen(ballRests = true, jumps = false, fastPhysics = false)
        val CHANGED = Seen(ballRests = false, jumps = true, fastPhysics = true)

        const val FIXED_60 = "FIXED 60 60"
        const val FIXED_120 = "FIXED 120 120"
        val FIXED_PROBE = """
            function onFixedUpdate(ctx, dt)
              local clockRate = math.floor(1 / ctx.time.fixedDeltaTime + 0.5)
              ctx.log.info('FIXED ' .. math.floor(1 / dt + 0.5) .. ' ' .. clockRate)
            end
        """.trimIndent()

        val PROBE = """
            function onUpdate(ctx, dt)
              if ctx.input.isActionDown('jump') then ctx.log.info('PROBE jump') end
            end
        """.trimIndent()
    }
}
