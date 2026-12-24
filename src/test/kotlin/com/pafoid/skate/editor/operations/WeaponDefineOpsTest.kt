package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.WeaponSamples
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WeaponDefineOpsTest {
    private val dir = createTempDirectory("skate-weapon-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow().projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String = "{}"): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    @Test
    fun Define_WritesTheFile_AndUndoes() {
        val rifle = """{"set":{"weapons":[{"id":"rifle","damage":20}]}}"""
        assertTrue(call(WeaponOps.define, rifle).changed)
        assertEquals(listOf("rifle"), session.engine.weapons.all.map { it.id })
        assertEquals(1, WeaponSet.decode(WeaponOps.weaponsFile(session).readText()).weapons.size)
        assertTrue(session.undo())
        assertEquals(WeaponSamples.weaponSet().weapons.map { it.id }, session.engine.weapons.all.map { it.id })
    }

    @Test
    fun Define_RefusesAnInvalidSet() {
        val twice = """{"set":{"weapons":[{"id":"a"},{"id":"a"}]}}"""
        assertTrue(call(WeaponOps.define, twice) is OpResult.Failed)
    }

    @Test
    fun List_NamesTheClassAndItsSlot() {
        val rocket = """{"set":{"weapons":[{"id":"rocket","weaponClass":"LAUNCHER"}]}}"""
        assertTrue(call(WeaponOps.define, rocket).changed)
        val weapon = (call(WeaponOps.list) as OpResult.Ok).data.jsonObject.getValue("weapons").jsonArray.single()
        assertEquals("LAUNCHER", weapon.jsonObject.getValue("weaponClass").jsonPrimitive.content)
        assertEquals("HEAVY", weapon.jsonObject.getValue("slot").jsonPrimitive.content)
        assertTrue(session.undo())
    }
}
