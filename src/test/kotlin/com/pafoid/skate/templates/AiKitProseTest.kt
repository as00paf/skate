package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorOperations
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleWheelComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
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

class AiKitProseTest {
    private fun skill(name: String): AiSkill? = AiKitManifest.skills.firstOrNull { it.name == name }

    private val rendered by lazy { AiKit.render(AiKitSyncTest.GOLDEN_PROJECT, EmptyTemplate.ID, windows = false) }

    /** The batch lines of the worked examples run, in order, on a new empty project, as a reader would run them. */
    @Test
    fun AiKitProse_WorkedExampleBatchesRunOnAnEmptyProject() {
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
                rendered.getValue("${skill(name).orFail().folder}/SKILL.md").lines()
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
            assertTrue("BoxCollider3D" in components(find("Crate")), "createPrimitive gives the crate its collider")
            assertTrue("DestructibleComponent" in components(find("Crate")), "the skate-physics destructible crate")
            assertTrue(scene.children.any { "rail" in it.name.lowercase() }, "the skate-scenes rail prefab: ${scene.children.map { it.name }}")
            listOf("RampLight", "PlayerStart", "GoalPad").forEach { find(it) }
            val car = find("Car")
            val chassis = setOf("BoxCollider3D", "RigidBody3D", "VehicleComponent")
            assertEquals(chassis, components(car) intersect chassis)
            assertEquals(0.6f, car.requireComponent<VehicleComponent>().maxPitchRollAngle)
            val wheel = find("Car/Wheel_0")
            val wheelParts = components(wheel)
            assertTrue("VehicleWheelComponent" in wheelParts, "wheel: $wheelParts")
            assertTrue(wheelParts.none { "Collider" in it }, "the wheel keeps no collider: $wheelParts")
            assertEquals(90f, wheel.requireComponent<VehicleWheelComponent>().restRotation.z)
            assertTrue("CharacterBody3D" in components(find("Player")) && "RigidBody3D" !in components(find("Player")))
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun components(go: GameObject): Set<String> = go.components.map { it::class.simpleName.orEmpty() }.toSet()

    private companion object {
        val WRITTEN = listOf("skate-project", "skate-scenes", "skate-scripting", "skate-operations", "skate-physics")
    }
}
