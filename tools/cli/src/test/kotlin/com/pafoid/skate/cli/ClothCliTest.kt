package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClothCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-cloth").toFile()
    private val out = mutableListOf<String>()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = { out += it }, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun op(id: String, project: File, vararg options: String): Int {
        val command = CliArguments.parse(listOf("op", id, project.path) + options) as CliCommand.Op
        return runner.run(command.id, command.project, command.args, command.dryRun)
    }

    private fun savedProfile(project: File, scene: String) = headlessEditorSession(project).let { session ->
        try {
            session.entity(session.scene(scene), "Banner").getComponent<ClothComponent>()?.profile
        } finally {
            session.close()
        }
    }

    @Test
    fun Cloth_PresetIsSavedOnTheComponentAndInspected() {
        val project = TestProjects.create("Cloth", dir)
        val scene = TestProjects.scenes(project).first().name
        val banner = arrayOf("--scene", scene, "--entity", "Banner")
        assertEquals(0, op("entity.create", project, "--scene", scene, "--name", "Banner"), err.joinToString())
        assertEquals(0, op("component.add", project, *banner, "--type", "ClothComponent"), err.joinToString())
        assertEquals(0, op("cloth.applyPreset", project, *banner, "--preset", "CAPE"), err.joinToString())
        assertEquals(ClothPreset.CAPE.profile(), savedProfile(project, scene))

        out.clear()
        assertEquals(0, op("cloth.inspect", project, *banner), err.joinToString())
        assertTrue("\"particles\":35" in out.single(), out.single())
        assertEquals(0, op("cloth.rebuild", project, *banner), err.joinToString())
        assertTrue("\"rebuilt\":false" in out.last(), out.last())
    }

    @Test
    fun Cloth_PresetIsWrittenToAnItemFileAndChecked() {
        val project = TestProjects.create("Jacket", dir)
        val item = File(project.parentFile, "Assets/Items/coat.item.json").also { it.parentFile.mkdirs() }
        item.writeText(
            """{"id":"coat","equip":{"slot":"TORSO","model":"engine:Models/skate_jacket.glb","skinned":true}}""",
        )
        val path = "Assets/Items/coat.item.json"
        assertEquals(0, op("cloth.applyPreset", project, "--item", path, "--preset", "JACKET"), err.joinToString())
        assertTrue("\"freeBelowBone\": \"Spine1\"" in item.readText(), item.readText())

        out.clear()
        assertEquals(0, op("cloth.inspect", project, "--item", path), err.joinToString())
        assertTrue("\"particles\":32" in out.single() && "\"problems\":[]" in out.single(), out.single())
    }
}
