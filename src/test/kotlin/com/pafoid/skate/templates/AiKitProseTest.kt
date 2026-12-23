package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.getComponent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The hand-written kit prose (CLI-5 slices SMP-a and SMP-b): every finished skill teaches by a worked example that
 * runs real operations, and the hub tells the agent how to check its work. [AiKitSyncTest] checks that every name
 * in the prose exists; this checks the prose is there.
 */
class AiKitProseTest {
    private fun skill(name: String): AiSkill? = AiKitManifest.skills.firstOrNull { it.name == name }

    private val rendered by lazy { AiKit.render(AiKitSyncTest.GOLDEN_PROJECT, EmptyTemplate.ID, windows = false) }

    @Test
    fun AiKitProse_EveryFinishedSkillHasAWorkedExampleWithRealOperations() {
        WRITTEN.forEach { name ->
            val skill = skill(name) ?: error("no skill $name")
            val text = rendered.getValue("${skill.folder}/SKILL.md")
            val example = text.substringAfter("\n## Worked example", missingDelimiterValue = "")
                .substringBefore("\n## ")
            assertTrue(example.isNotEmpty(), "$name: no '## Worked example' section")
            val ops = AiKitSyncTest.operationIds(example)
            assertTrue(ops.isNotEmpty(), "$name: the worked example runs no operation")
            ops.forEach { assertTrue(EditorOperations.find(it) != null, "$name: no operation `$it`") }
            assertTrue("## Common mistakes" in text, "$name: no '## Common mistakes' section")
        }
    }

    @Test
    fun AiKitProse_OnlineSkillSaysOneThingAboutCtxNetInClientRuns() {
        val testing = rendered.getValue("${skill("skate-online")?.folder}/SKILL.md")
            .substringAfter("\n## Testing").substringBefore("\n## ").replace(Regex("\\s+"), " ")
        assertTrue("every peer has its own `ctx.net` session" in testing, testing)
        assertTrue("`ctx.net` offline in such a run" !in testing, testing)
    }

    @Test
    fun AiKitProse_HubTellsTheAgentHowToCheckItsWork() {
        val hub = rendered.getValue("AGENTS.md")
        listOf("## Rules", "## How to work", "skate validate .", "logs.list", "skate batch", "GAME.md").forEach {
            assertTrue(it in hub, "AGENTS.md lacks '$it'")
        }
        WRITTEN.forEach { assertTrue("`$it`" in hub, "AGENTS.md does not name skill $it") }
        val copilot = rendered.getValue(".github/copilot-instructions.md")
        assertTrue("AGENTS.md" in copilot && ".claude/skills/" in copilot, "the Copilot file must point at the hub and the skills")
    }

    /** SMP-c: every agent body is a job with boundaries, a way to check it and a report form; the rules say how to read logs. */
    @Test
    fun AiKitProse_EveryAgentHasAJobBoundariesChecksAndAReport() {
        AiKitManifest.agents.forEach { agent ->
            listOf(AiTool.CLAUDE_CODE, AiTool.COPILOT).forEach { tool ->
                val body = rendered.getValue("${tool.agentsDir}/${agent.name}${tool.agentSuffix}").substringAfter("\n---\n")
                listOf("## Job", "## Boundaries", "## Report", "## Rules").forEach {
                    assertTrue(it in body, "${agent.name} (${tool.name}): no '$it' section")
                }
                assertTrue("## Checking your work" in body || agent.name == "skate-playtester", "${agent.name}: no '## Checking your work'")
                // One session for the run and its log: a lone `skate op logs.list .` after `skate run` shows nothing.
                assertTrue("skate batch" in body && "logs.list" in body && "skate validate ." in body, "${agent.name}: rules lack the checks")
                agent.skills.forEach { assertTrue(".claude/skills/$it/SKILL.md" in body, "${agent.name}: does not name skill $it") }
            }
        }
        val playtester = AiKitManifest.agents.single { it.name == "skate-playtester" }
        assertTrue(AiCapability.EDIT !in playtester.capabilities && AiCapability.MCP !in playtester.capabilities, "the playtester is read-only")
        val body = AiKit.resource("agents/skate-playtester.md")
        assertTrue("--dry-run" in body && "never fix" in body, "the playtester's body must keep it read-only")
    }

    /** The batch lines of the worked examples run, in order, on a new empty project, as a reader would run them. */
    @Test
    fun AiKitProse_WorkedExampleBatchesRunOnAnEmptyProject() {
        // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
        val dir = createTempDirectory("skate-ai-kit-prose").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "KitTest")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val lines = WRITTEN.flatMap { name ->
                rendered.getValue("${skill(name)!!.folder}/SKILL.md").lines()
                    .map { it.trim() }.filter { it.startsWith("{\"op\"") }.map { name to it }
            }
            assertTrue(lines.size >= 10, "the worked examples hold ${lines.size} batch lines")
            lines.forEach { (name, line) ->
                val call = Json.parseToJsonElement(line).jsonObject
                val id = call.getValue("op").jsonPrimitive.content
                val op = EditorOperations.find(id) ?: error("$name: no operation $id")
                val result = op.invoke(session, call["args"]?.jsonObject ?: JsonObject(emptyMap()))
                assertTrue(result is OpResult.Ok, "$name: $line -> $result")
            }
            val scene = session.scenes.single { it.name == "MainScene" }
            fun find(path: String): GameObject = path.split('/').fold<String, GameObject>(scene) { parent, child ->
                parent.children.single { it.name == child }
            }
            assertEquals(setOf("BoxCollider3D", "RigidBody3D"), components(find("Level/Ramp")) intersect setOf("BoxCollider3D", "RigidBody3D"))
            assertTrue("CapsuleCollider3D" in components(find("Ball")) && "RigidBody3D" in components(find("Ball")))
            assertTrue("RigidBody3D" in components(find("Crate")), "the skate-operations crate")
            // CLI-12: primitives come solid, prefabs spawn headless and the Destructible is added by operation.
            assertTrue("BoxCollider3D" in components(find("Crate")), "createPrimitive gives the crate its collider")
            assertTrue("DestructibleComponent" in components(find("Crate")), "the skate-physics destructible crate")
            assertTrue(scene.children.any { "rail" in it.name.lowercase() }, "the skate-scenes rail prefab: ${scene.children.map { it.name }}")
            listOf("RampLight", "PlayerStart", "GoalPad").forEach { find(it) }
            // SMP-14: the skate-physics car (roll limit, a collider-free wheel child) and the character-body player.
            val car = find("Car")
            val chassis = setOf("BoxCollider3D", "RigidBody3D", "VehicleComponent")
            assertEquals(chassis, components(car) intersect chassis)
            assertEquals(0.6f, car.getComponent<VehicleComponent>()!!.maxPitchRollAngle)
            val wheel = find("Car/Wheel_0")
            val wheelParts = components(wheel)
            assertTrue("VehicleWheelComponent" in wheelParts, "wheel: $wheelParts")
            assertTrue(wheelParts.none { "Collider" in it }, "the wheel keeps no collider: $wheelParts")
            assertEquals(90f, wheel.getComponent<VehicleWheelComponent>()!!.restRotation.z)
            assertTrue("CharacterBody3D" in components(find("Player")) && "RigidBody3D" !in components(find("Player")))
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun components(go: GameObject): Set<String> = go.components.map { it::class.simpleName.orEmpty() }.toSet()

    private companion object {
        /** Skills whose prose is written; SMP-b adds the other five. */
        val WRITTEN = listOf("skate-project", "skate-scenes", "skate-scripting", "skate-operations", "skate-physics")
    }
}
