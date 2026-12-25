package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.gameSettingsFileIn
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SceneRunOpTest {
    private val dir = createTempDirectory("skate-scene-run").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun create() {
        assertThrows(OpFailure::class.java) { session.project }
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Runner")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    private fun run(args: JsonObject): OpResult = QueryOps.sceneRun.invoke(session, args)

    @Test
    fun SceneRun_RunsACopyAndLeavesTheSessionsSceneAlone() {
        if (!session.projects.hasProject()) create()
        val scene = session.scenes.single()
        scene.addChild(GameObject("Marker"))
        val children = scene.children.toList()
        val undoCount = session.undoRedo.getUndoCount()

        val result = run(buildJsonObject { put("frames", 3); put("dt", 0.5) })
        assertTrue(result is OpResult.Ok, "$result")
        val stats = (result as OpResult.Ok).data.jsonObject
        assertEquals(scene.name, stats.getValue("scene").jsonPrimitive.content, "the default scene")
        assertEquals(3, stats.getValue("frames").jsonPrimitive.int)
        assertEquals("1.5", stats.getValue("simulatedSeconds").jsonPrimitive.content)
        assertTrue(stats.getValue("gameObjects").jsonPrimitive.int >= 1, "$stats")

        assertSame(scene, session.scenes.single(), "the open scene is not replaced")
        assertEquals(children, scene.children.toList(), "nor changed")
        assertFalse(scene.isRunning, "only the copy ran")
        assertEquals(undoCount, session.undoRedo.getUndoCount())
    }

    private fun withScript(name: String, source: String, block: () -> Unit) {
        if (!session.projects.hasProject()) create()
        val path = "Assets/Scripts/$name.lua"
        File(File(session.project.projectPath).parentFile, path).apply { parentFile.mkdirs() }.writeText(source)
        val scene = session.scenes.single()
        val holder = GameObject(name).addComponent(Transform()).addComponent(ScriptComponent(path))
        scene.addChild(holder)
        try {
            block()
        } finally {
            scene.removeChild(holder)
        }
    }

    @Test
    fun SceneRun_RunsTheScenesScripts_AndPassesWhenNoneFails() = withScript(
        "Fine", "function onUpdate(ctx, dt) ctx.entity.transform.position.x = ctx.entity.transform.position.x + 1 end",
    ) {
        val result = run(buildJsonObject { put("frames", 3) })
        assertTrue(result is OpResult.Ok, "$result")
    }

    @Test
    fun SceneRun_FailsWithFileAndLine_WhenAScriptThrows() = withScript("Boom", "function onUpdate(ctx, dt)\n  error('kaboom')\nend") {
        val result = run(buildJsonObject { put("frames", 3) })
        assertTrue(result is OpResult.Failed, "$result")
        val message = (result as OpResult.Failed).message
        assertTrue("Assets/Scripts/Boom.lua:2" in message && "kaboom" in message, message)
    }

    @Test
    fun SceneRun_StepsPhysics_ADynamicPrimitiveFallsOntoAStaticOne_AndTrackReportsWhereItEnds() {
        if (!session.projects.hasProject()) create()
        val scene = session.scenes.single()
        val undoCount = session.undoRedo.getUndoCount()
        fun edit(op: Operation<*>, args: String) = assertTrue(op.invoke(session, Json.parseToJsonElement(args).jsonObject) is OpResult.Ok, args)
        edit(EntityOps.createPrimitive, """{"scene":"${scene.name}","type":"cube","name":"Ground","halfExtents":"10,0.5,10"}""")
        edit(EntityOps.createPrimitive, """{"scene":"${scene.name}","type":"sphere","name":"Ball","halfExtents":"0.5,0.5,0.5","body":"dynamic"}""")
        edit(EntityOps.transform, """{"scene":"${scene.name}","entity":"Ball","position":"0,6,0"}""")
        try {
            val result = run(buildJsonObject { put("frames", 180); put("track", "Ball, Ground") })
            assertTrue(result is OpResult.Ok, "$result")
            val tracked = (result as OpResult.Ok).data.jsonObject.getValue("tracked").jsonObject
            val ballY = tracked.getValue("Ball").jsonArray[1].jsonPrimitive.float
            assertTrue(ballY in 1.6f..2.2f, "the ball fell and rests on the ground, not through it: y = $ballY")
            assertEquals(1f, tracked.getValue("Ground").jsonArray[1].jsonPrimitive.float, 1e-3f, "a static body stays")
            assertEquals(
                6f,
                session.entity(scene, "Ball").requireComponent<Transform>().translation.y,
                "the session's scene did not move",
            )
            assertTrue(run(buildJsonObject { put("track", "Nobody") }) is OpResult.Failed, "an unknown tracked entity is refused")
        } finally {
            while (session.undoRedo.getUndoCount() > undoCount) session.undo()
        }
    }

    @Test
    fun SceneRun_CopiesWhatThePlayLogs_IntoTheSessionsLog() = withScript("Logs", "function onCreate(ctx) ctx.log.info('hello from the run') end") {
        val result = run(buildJsonObject { put("frames", 2) })
        assertTrue(result is OpResult.Ok, "$result")
        assertTrue(session.engine.logger.logs.any { "hello from the run" in it.message }, "logs.list shows it")
    }

    @Test
    fun SceneRun_ScriptPlayerSettings_AreKeptForTheSession_AndLeaveTheProjectsFileAlone() = withScript(
        "Settings",
        """
        function onCreate(ctx)
          local g = ctx.game
          g.masterVolume = 0.25
          g.frameRate = "60"
          g.fullscreen = true
          ctx.log.info("player " .. g.masterVolume .. " " .. g.frameRate .. " " .. tostring(g.fullscreen))
        end
        """.trimIndent(),
    ) {
        val file = gameSettingsFileIn(session.project.getProjectDirectory())
        val before = file.takeIf { it.isFile }?.readText()

        val result = run(buildJsonObject { put("frames", 1) })
        assertTrue(result is OpResult.Ok, "$result")

        val logs = session.engine.logger.logs
        assertTrue(logs.any { "player 0.25 60 true" in it.message }, "the run reads back what it set")
        val kept = session.playEngine().engine.playerSettings
        assertEquals(0.25f, kept.masterVolume)
        assertEquals("60", kept.frameRate)
        assertTrue(kept.fullscreen)
        assertEquals(before, file.takeIf { it.isFile }?.readText())
    }

    @Test
    fun SceneRun_DrawsFromTheSeedSetBeforeIt_OnEveryPeer() = withScript(
        "Dice",
        """
        function onCreate(ctx)
          ctx.log.info('DICE ' .. ctx.random.seed .. ' ' .. ctx.random.nextInt(1000000))
          ctx.random.reseed(99)
        end
        """.trimIndent(),
    ) {
        val undoCount = session.undoRedo.getUndoCount()
        fun rolls(seed: Int, clients: Int = 0): List<String> {
            val set = ProjectSettingsOps.setRandomSeed.invoke(session, buildJsonObject { put("seed", "$seed") })
            assertTrue(set is OpResult.Ok, "$set")
            val before = session.engine.logger.logs.size
            val result = run(buildJsonObject { put("frames", 30); if (clients > 0) put("clients", clients) })
            assertTrue(result is OpResult.Ok, "$result")
            return session.engine.logger.logs.drop(before).map { it.message }.filter { "DICE " in it }
                .map { it.substringAfter("DICE ") }
        }
        try {
            val one = rolls(1).single()
            val two = rolls(2).single()
            assertTrue(one.startsWith("1 ") && two.startsWith("2 "), "$one, $two")
            assertNotEquals(one.substringAfter(' '), two.substringAfter(' '))
            assertEquals(two, rolls(2).single(), "a script's reseed ends with its run")
            assertEquals(one, rolls(1).single())
            assertEquals(listOf(two, two), rolls(2, clients = 1))
        } finally {
            while (session.undoRedo.getUndoCount() > undoCount) session.undo()
        }
    }

    @Test
    fun SceneRun_ScriptRestart_RestoresTheSceneAsItWasWhenTheRunStarted() = withScript(
        "Restarter",
        """
        function onUpdate(ctx, dt)
          local p = ctx.entity.transform.position
          p.x = p.x + dt
          if p.x >= 1 then ctx.scene.restart() end
        end
        """.trimIndent(),
    ) {
        val result = run(buildJsonObject { put("frames", 3); put("dt", 0.5); put("track", "Restarter") })
        assertTrue(result is OpResult.Ok, "$result")
        val tracked = (result as OpResult.Ok).data.jsonObject.getValue("tracked").jsonObject
        val x = tracked.getValue("Restarter").jsonArray[0].jsonPrimitive.float
        assertTrue(x < 1f, "the scene went back to x = 0 and played on from there: x = $x")
        assertTrue(session.engine.logger.logs.any { "Restarted scene" in it.message }, "the run logs the restart")
        val sessionX = session.entity(session.scenes.single(), "Restarter").requireComponent<Transform>().translation.x
        assertEquals(0f, sessionX, "the session's scene did not move")
    }

    @Test
    fun SceneRun_ScriptSaves_GoToTheRunsOwnFolder() = withScript("Saver", "function onCreate(ctx) ctx.saves.save('cli27') end") {
        val result = run(buildJsonObject { put("frames", 1) })
        assertTrue(result is OpResult.Ok, "$result")
        val play = session.playEngine()
        val savesDir = play.savesDir.orFail()
        assertEquals(savesDir, play.engine.gameSaves.orFail().store.directory, "the engine saves in the run's folder")
        assertTrue(File(savesDir, "cli27.sksave").isFile, "the script's save is there")
        val tmp = File(System.getProperty("java.io.tmpdir")).absolutePath
        assertTrue(savesDir.absolutePath.startsWith(tmp), savesDir.path)
    }

    @Test
    fun ScenarioRun_EachScenarioStartsWithNoSaveSlots() = withScript(
        "Slots",
        "function onCreate(ctx)\n" +
            "  if ctx.saves.exists('slot1') then ctx.log.error('slot1 is left over') end\n" +
            "  ctx.saves.save('slot1')\n" +
            "  if ctx.saves.exists('slot1') then ctx.log.info('TEST Saved: PASS') end\n" +
            "end",
    ) {
        val folder = File(session.projectFile.parentFile, ScenarioFiles.DIR).apply { mkdirs() }
        try {
            for (name in listOf("first", "second")) {
                File(folder, "$name${ScenarioFiles.EXTENSION}")
                    .writeText("""{"frames": 2, "expect": {"pass": ["TEST Saved"]}}""")
            }
            val result = ScenarioOps.run.invoke(session, JsonObject(emptyMap()))
            assertTrue(result is OpResult.Ok, "$result")
            val report = (result as OpResult.Ok).data.jsonObject
            assertEquals(2, report.getValue("passed").jsonPrimitive.int, "$report")
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun SceneRun_RefusesBadArguments() {
        if (!session.projects.hasProject()) create()
        assertTrue(run(buildJsonObject { put("frames", 0) }) is OpResult.Failed)
        assertTrue(run(buildJsonObject { put("dt", -1) }) is OpResult.Failed)
        assertTrue(run(JsonObject(mapOf("scene" to JsonPrimitive("Nope")))) is OpResult.Failed)
        assertTrue(run(buildJsonObject { put("clients", NetTestHarness.MAX_CLIENTS + 1) }) is OpResult.Failed)
        assertTrue(run(buildJsonObject { put("clients", 1); put("loss", 2) }) is OpResult.Failed)
        assertTrue(run(buildJsonObject { put("latencyMs", 50) }) is OpResult.Failed, "latency needs clients")
    }

    @Test
    fun SceneRun_Clients_RunsAHostAndTwoClients_WithPassLines_AndEveryPeersScriptLog() = withScript(
        "Online", "function onCreate(ctx) ctx.log.info('PASS online script started') end",
    ) {
        val scene = session.scenes.single()
        val gate = GameObject("Gate").addComponent(Transform()).addComponent(NetworkIdentity(prefabId = "gate"))
        scene.addChild(gate)
        try {
            val result = run(buildJsonObject { put("frames", 60); put("clients", 2); put("latencyMs", 20) })
            assertTrue(result is OpResult.Ok, "$result")
            val net = (result as OpResult.Ok).data.jsonObject.getValue("net").jsonObject
            val checks = net.getValue("checks").jsonArray.map { it.jsonPrimitive.content }
            assertTrue(net.getValue("passed").jsonPrimitive.boolean, "$checks")
            assertEquals(4, checks.size, "$checks")
            assertTrue(checks.all { it.startsWith("PASS") }, "$checks")
            val peers = net.getValue("peers").jsonArray.map { it.jsonObject }
            assertEquals(
                listOf("Host", "Client 1", "Client 2"),
                peers.map { it.getValue("name").jsonPrimitive.content },
            )
            val statuses = peers.map { it.getValue("status").jsonPrimitive.content }
            assertEquals(listOf("hosting", "connected", "connected"), statuses)
            assertTrue(peers.all { it.getValue("players").jsonPrimitive.int == 3 }, "$peers")
            val logs = session.engine.logger.logs.map { it.message }
            listOf("[Host] ", "[Client 1] ", "[Client 2] ").forEach { prefix ->
                val ran = logs.any { it.startsWith(prefix) && it.endsWith("PASS online script started") }
                assertTrue(ran, "$prefix ran the scene's scripts: $logs")
            }
            assertFalse(scene.isRunning, "only the copies ran")
        } finally {
            scene.removeChild(gate)
        }
    }

    @Test
    fun SceneRun_Clients_GivesEachPeersScriptsItsOwnNetSession_AndTheHostsSharedFieldReachesTheClients() = withScript(
        "NetRole",
        """
        local told = false
        local seen = false
        function onUpdate(ctx, dt)
          local net = ctx.net
          if not net.isOnline then return end
          if not told then
            told = true
            ctx.log.info('NET isHost=' .. tostring(net.isHost))
            if net.isHost then net.shared.phase = 'race' end
          end
          if not seen and not net.isHost and net.shared.phase == 'race' then
            seen = true
            ctx.log.info('NET shared phase=race')
          end
        end
        """.trimIndent(),
    ) {
        val before = session.engine.logger.logs.size
        val result = run(buildJsonObject { put("frames", 60); put("clients", 2) })
        assertTrue(result is OpResult.Ok, "$result")
        val logs = session.engine.logger.logs.drop(before).map { it.message }
        fun logged(prefix: String, line: String) = logs.any { it.startsWith(prefix) && it.endsWith(line) }
        assertTrue(logged("[Host] ", "NET isHost=true"), "$logs")
        listOf("[Client 1] ", "[Client 2] ").forEach { client ->
            assertTrue(logged(client, "NET isHost=false"), "$client is not the host: $logs")
            assertTrue(logged(client, "NET shared phase=race"), "$client got the host's shared field: $logs")
        }
        assertFalse(logged("[Host] ", "NET isHost=false"), "$logs")
        assertSame(null, session.playEngine().engine.netSession(), "the host engine gets the global ctx.net back")
    }

    @Test
    fun SceneRun_Clients_ANetSpawnAndDespawnReachEveryPeer() = withScript(
        "NetSpawner",
        """
        local puck = nil
        local seen = false
        local age = 0
        function onUpdate(ctx, dt)
          local net = ctx.net
          if not net.isOnline then return end
          if net.isHost and not puck and #net.players == 3 then
            puck = net.spawn('Assets/Prefabs/NetPuck.prefab', nil, {x = 3, y = 2, z = 1})
          end
          local found = ctx.scene.find('NetPuck')
          if found and not seen then
            seen = true
            ctx.log.info('NET puck x=' .. string.format('%.1f', found.transform.position.x))
          end
          if puck then
            age = age + 1
            if age == 40 then net.despawn(puck) end
          end
          if seen and not found then
            seen = false
            ctx.log.info('NET puck gone')
          end
        end
        """.trimIndent(),
    ) {
        val scene = session.scenes.single()
        val puck = GameObject("NetPuck").addComponent(Transform()).addComponent(NetworkIdentity())
        scene.addChild(puck)
        val prefab = PrefabOps.create.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("entity", "NetPuck")
            put("path", "Assets/Prefabs/NetPuck.prefab")
        })
        scene.removeChild(puck)
        assertTrue(prefab is OpResult.Ok, "$prefab")

        val before = session.engine.logger.logs.size
        val result = run(buildJsonObject { put("frames", 150); put("clients", 2) })
        assertTrue(result is OpResult.Ok, "$result")
        val logs = session.engine.logger.logs.drop(before).map { it.message }
        listOf("[Host] ", "[Client 1] ", "[Client 2] ").forEach { peer ->
            listOf("NET puck x=3.0", "NET puck gone").forEach { line ->
                assertTrue(logs.any { it.startsWith(peer) && it.endsWith(line) }, "$peer$line: $logs")
            }
        }
    }

    @Test
    fun SceneRun_Clients_LoadSceneOfTheRunningScene_ReloadsItOnEveryPeer() = withScript(
        "Rematch",
        """
        local again = false
        local told = false
        function onCreate(ctx)
          again = ctx.net.shared.rematch == true
        end
        function onUpdate(ctx, dt)
          local net = ctx.net
          if not net.isOnline then return end
          local gate = ctx.scene.find('Gate')
          if again and not told and gate and net.owner(gate) == 0 then
            told = true
            ctx.log.info('NET gate x=' .. string.format('%.1f', gate.transform.position.x))
          end
          if net.isHost and #net.players == 2 and not net.shared.rematch then
            gate.transform.position.x = 9
            net.shared.rematch = true
            net.loadScene('MainScene')
          end
        end
        """.trimIndent(),
    ) {
        val scene = session.scenes.single()
        val gate = GameObject("Gate").addComponent(Transform()).addComponent(NetworkIdentity())
        scene.addChild(gate)
        val before = session.engine.logger.logs.size
        try {
            val result = run(buildJsonObject { put("frames", 120); put("clients", 1) })
            assertTrue(result is OpResult.Ok, "$result")
        } finally {
            scene.removeChild(gate)
        }
        val logs = session.engine.logger.logs.drop(before).map { it.message }
        listOf("[Host] ", "[Client 1] ").forEach { peer ->
            assertTrue(logs.any { it.startsWith(peer) && it.endsWith("NET gate x=0.0") }, "$peer: $logs")
        }
    }

    @Test
    fun SceneRun_ATimelineTypesTextIntoTheFocusedField_AndConfirmSubmitsIt() = withScript(
        "Typist",
        "function onCreate(ctx)\n  ctx.events.on('ui.text_submitted', function(e) " +
            "ctx.log.info('SUBMITTED ' .. e.text) end)\nend",
    ) {
        val scene = session.scenes.single()
        val canvas = GameObject("TypeCanvas").addComponent(UICanvasComponent())
        val element = UIElementComponent(width = 400f, height = 60f).apply { initialFocus = true }
        canvas.addChild(GameObject("Address").addComponent(element).addComponent(UITextInputComponent()))
        scene.addChild(canvas)
        try {
            val input = """[{"frame": 5, "text": "127.0.0.1"}, {"frame": 10, "text": ":27015é"},
                {"frame": 15, "action": "ui.confirm", "tap": true}]"""
            val before = session.engine.logger.logs.size
            val result = run(buildJsonObject { put("frames", 20); put("input", input) })
            assertTrue(result is OpResult.Ok, "$result")
            assertEquals("[]", (result as OpResult.Ok).data.jsonObject["unknownActions"].toString())
            val logs = session.engine.logger.logs.drop(before).map { it.message }
            assertTrue(logs.any { it.endsWith("SUBMITTED 127.0.0.1:27015é") }, "$logs")
        } finally {
            scene.removeChild(canvas)
        }
    }

    @Test
    fun SceneRun_Clients_FailsWithTheChecks_WhenNoClientConnects() {
        if (!session.projects.hasProject()) create()
        val result = run(buildJsonObject { put("frames", 10); put("clients", 1); put("loss", 1) })
        assertTrue(result is OpResult.Failed, "$result")
        val message = (result as OpResult.Failed).message
        assertTrue("FAIL Client 1 joining" in message, message)
        assertTrue("FAIL scene 'MainScene' not loaded on Client 1" in message, message)
    }

    @Test
    fun SceneRun_PlaysAnInputTimeline_StepsTheInputSystem_AndReportsUnknownActions() {
        if (!session.projects.hasProject()) create()
        val input = session.playEngine().engine.systemManager.getSystem<InputSystem>().orFail()
        val known = input.actionMap.names.first()
        val timeline = """[{"frame": 0, "action": "$known", "press": true}, {"frame": 1, "action": "NoSuchAction", "tap": true}]"""
        val result = run(buildJsonObject { put("frames", 2); put("input", timeline) })
        assertTrue(result is OpResult.Ok, "$result")
        val unknown =
            (result as OpResult.Ok).data.jsonObject.getValue("unknownActions").jsonArray
                .map { it.jsonPrimitive.content }
        assertEquals(listOf("NoSuchAction"), unknown)
        assertEquals(null, input.timeline, "the timeline stops with the run")
    }

    @Test
    fun SceneRun_GivesScriptsTheTimelinesActions() {
        if (!session.projects.hasProject()) create()
        val action = session.engine.systemManager.getSystem<InputSystem>().orFail().actionMap.names.first()
        withScript("Reader", "function onUpdate(ctx, dt)\n  if ctx.input.isActionDown('$action') then error('saw $action') end\nend") {
            val quiet = run(buildJsonObject { put("frames", 3) })
            assertTrue(quiet is OpResult.Ok, "no timeline, no action: $quiet")

            val result = run(buildJsonObject { put("frames", 3); put("input", """[{"frame": 1, "action": "$action", "press": true}]""") })
            assertTrue(result is OpResult.Failed, "the script read the scripted action: $result")
            val message = (result as OpResult.Failed).message
            assertTrue("Assets/Scripts/Reader.lua:2" in message && "saw $action" in message, message)
        }
    }

    @Test
    fun SceneRun_ReportsTheTimelinesParseError() {
        if (!session.projects.hasProject()) create()
        val result = run(buildJsonObject { put("input", """[{"frame": -1, "action": "Jump", "tap": true}]""") })
        assertTrue(result is OpResult.Failed, "$result")
        assertTrue((result as OpResult.Failed).message.startsWith("Input timeline: event 1:"), result.message)
    }
}
