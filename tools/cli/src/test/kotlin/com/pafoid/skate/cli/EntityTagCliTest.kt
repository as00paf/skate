package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.headlessEditorSession
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class EntityTagCliTest {
    private val dir: File = Files.createTempDirectory("skate-cli-entity-tag").toFile()
    private val err = mutableListOf<String>()
    private val runner = OperationRunner(out = {}, err = { err += it }, log = {})

    @AfterTest
    fun cleanup() {
        runCatching { dir.deleteRecursively() }
    }

    private fun <T> reload(project: File, block: (EditorSession) -> T): T {
        val session = headlessEditorSession(project)
        try {
            return block(session)
        } finally {
            session.close()
        }
    }

    private fun op(id: String, project: File, vararg options: String) {
        val command = CliArguments.parse(listOf("op", id, project.path) + options) as CliCommand.Op
        assertEquals(0, runner.run(command.id, command.project, command.args, command.dryRun), err.joinToString())
    }

    @Test
    fun EntityTag_IsSavedReloadedAndCleared() {
        val project = TestProjects.create("Tag", dir)
        val scene = reload(project) { it.scenes.first().name }
        val savedTag = { reload(project) { it.entity(it.scene(scene), "Ammo").tag } }

        op("entity.create", project, "--scene", scene, "--name", "Ammo")
        op("entity.setTag", project, "--scene", scene, "--entity", "Ammo", "--tag", "AmmoWidget")
        assertEquals("AmmoWidget", savedTag())

        op("entity.setTag", project, "--scene", scene, "--entity", "Ammo", "--tag", "")
        assertEquals("", savedTag())
    }
}
