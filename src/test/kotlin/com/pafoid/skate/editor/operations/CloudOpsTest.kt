package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.clouds.CloudQuality
import com.pafoid.skate.engine.render.clouds.CloudWeather
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class CloudOpsTest {
    private val dir = createTempDirectory("skate-cloud-ops").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }
    private val scene get() = session.scenes.single()

    @BeforeEach
    fun createProject() {
        ok(ProjectLifecycleOps.create, buildJsonObject {
            put("name", "Clouds")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        if (scene.getComponent<CloudLayerComponent>() == null) {
            ok(ComponentOps.add, buildJsonObject { put("scene", scene.name); put("type", CLOUDS) })
        }
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun ok(op: Operation<*>, args: JsonObject): JsonElement {
        val result = op.invoke(session, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data
    }

    private fun shownClouds(): JsonObject {
        val shown = ok(QueryOps.entityGet, buildJsonObject { put("scene", scene.name) }).jsonObject
        assertFalse("children" in shown, "the scene's entities are left out")
        return shown.getValue("components").jsonArray.map { it.jsonObject }
            .single { it["name"]?.jsonPrimitive?.content == CLOUDS }
    }

    @Test
    fun CloudFields_AreAllSetAndReadBack_OnTheSceneRoot() {
        val fields = shownClouds().filterKeys { it !in setOf("type", "name", "enabled") }
        assertTrue(fields.keys.containsAll(setOf("coverage", "absorptionTint", "shadowStrength")), "${fields.keys}")
        val wanted = JsonObject(fields.mapValues { (name, value) ->
            when {
                name == "quality" -> JsonPrimitive(CloudQuality.OFF.name)
                name == "weatherMap" -> JsonPrimitive("Assets/Textures/weather.png")
                value is JsonObject -> JsonObject(value.mapValues { JsonPrimitive(0.5) })
                else -> value.jsonPrimitive.let { old ->
                    old.booleanOrNull?.let { JsonPrimitive(!it) }
                        ?: if ('.' in old.content) JsonPrimitive(old.doubleOrNull.orFail() + 0.25) else JsonPrimitive(7)
                }
            }
        })

        ok(ComponentOps.set, buildJsonObject {
            put("scene", scene.name)
            put("component", CLOUDS)
            put("fields", wanted)
        })

        val shown = shownClouds()
        wanted.forEach { (name, value) ->
            if (value is JsonPrimitive && value.doubleOrNull != null) {
                assertEquals(value.doubleOrNull.orFail(), shown[name]?.jsonPrimitive?.doubleOrNull.orFail(), 1e-3, name)
            } else {
                assertEquals(value, shown[name], name)
            }
        }
    }

    @Test
    fun EnvironmentPreset_ChangesTheClouds_UndoRestoresThem() {
        val clouds = scene.getComponent<CloudLayerComponent>().orFail()
        val before = CloudWeather.of(clouds)

        ok(LookOps.applyEnvironmentPreset, buildJsonObject { put("scene", scene.name); put("preset", "FOGGY") })
        assertEquals(CloudWeather.of(EnvironmentPreset.FOGGY), CloudWeather.of(clouds))

        assertTrue(session.undo())
        assertEquals(before, CloudWeather.of(clouds))
    }

    @Test
    fun CloudTransition_RunsFromAScriptTheOperationsAttach() {
        File(session.projectFile.parentFile, "Assets/Scripts/Weather.lua").apply { parentFile.mkdirs() }.writeText(
            """
            local frame = 0
            function onCreate(ctx) ctx.scene.clouds.transitionTo(1, 2, 0.5) end
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame == 15 and ctx.scene.clouds.transitioning then ctx.log.info('CLOUDS easing') end
              if frame == 60 then ctx.log.info('CLOUDS end ' .. string.format('%.1f', ctx.scene.clouds.coverage)) end
            end
            """.trimIndent(),
        )
        ok(EntityOps.create, buildJsonObject { put("scene", scene.name); put("name", "Weather") })
        val target = buildJsonObject { put("scene", scene.name); put("entity", "Weather") }
        ok(ComponentOps.add, JsonObject(target + ("type" to JsonPrimitive("ScriptComponent"))))
        ok(ScriptOps.setPath, JsonObject(target + ("path" to JsonPrimitive("Assets/Scripts/Weather.lua"))))

        ok(QueryOps.sceneRun, buildJsonObject { put("scene", scene.name); put("frames", 70) })

        val logs = ok(QueryOps.logs, buildJsonObject { put("limit", 200) }).toString()
        assertTrue("CLOUDS easing" in logs && "CLOUDS end 1.0" in logs, logs)
    }

    private companion object {
        const val CLOUDS = "CloudLayerComponent"
    }
}
