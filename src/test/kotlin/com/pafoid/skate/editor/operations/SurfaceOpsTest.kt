package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.surface.ProjectSurfaces
import com.pafoid.skate.engine.assets.surface.SurfaceAsset
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class SurfaceOpsTest {
    private val dir = createTempDirectory("skate-surface-ops").toFile()
    private val root: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("SurfaceOps", dir, settings, prefabs).getOrThrow()
        File(project.projectPath).parentFile
    }
    private val session = headlessEditorSession(root)
    private val file = File(root, "Assets/Data/Surfaces/moon_dust.sksurface")

    @AfterEach
    fun cleanup() {
        session.close()
        ProjectSurfaces.reset()
        runCatching { dir.deleteRecursively() }
    }

    private fun save(args: String): OpResult =
        SurfaceOps.saveSurface.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun saved(): SurfaceAsset = SurfaceAsset.decode(file.readText())

    @Test
    fun SaveSurface_CreatesTheFile_ThenChangesOnlyTheGivenFields_AndUndoes() {
        File(root, "Assets/Sounds/puff.wav").apply { parentFile.mkdirs() }.writeBytes(ByteArray(1))
        val puff = listOf("Assets/Sounds/puff.wav")
        val create = save(
            """{"id": "moon_dust", "fields": {"base": "sand", "friction": 0.3,
                "sounds": {"footstep": ["Assets/Sounds/puff.wav"], "roll": []}}}""",
        )
        assertTrue(create is OpResult.Ok, "$create")
        val created = mapOf("footstep" to puff, "roll" to emptyList())
        assertEquals(created, SurfaceTypes["moon_dust"].sounds, "in use at once")

        save("""{"id": "moon_dust", "fields": {"friction": null, "sounds": {"roll": null, "land": []}}}""")
        val expected = mapOf("footstep" to puff, "land" to emptyList())
        assertEquals(SurfaceAsset(id = "moon_dust", base = "sand", sounds = expected), saved())

        assertTrue(session.undo())
        assertEquals(0.3f, saved().friction)
        assertTrue(session.undo())
        assertFalse(file.exists())
        assertEquals(null, SurfaceTypes.find("moon_dust"))
    }

    @Test
    fun SaveSurface_RefusesWhatTheGameCouldNotRead_AndWritesNothing() {
        listOf(
            """{"grip": 1}""", """{"base": "lava"}""", """{"sounds": {"rolling": []}}""",
            """{"sounds": {"roll": ["Assets/Sounds/none.wav"]}}""",
        ).forEach { fields ->
            val result = save("""{"id": "moon_dust", "fields": $fields}""")
            assertTrue(result is OpResult.Failed, "$fields: $result")
        }
        assertFalse(file.exists())
    }
}
