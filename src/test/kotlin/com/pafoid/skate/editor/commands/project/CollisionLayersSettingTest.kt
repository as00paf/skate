package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.editor.ui.windows.project.CollisionLayerEdits
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-30: Project Settings › Collision Layers. */
class CollisionLayersSettingTest {
    @AfterEach
    fun reset() {
        Physics3DFactory.collisionLayers = CollisionLayerTable()
    }

    private fun project() = Project(name = "P", projectPath = "P/P.skateproject", defaultScene = "Main.scene", scenesPath = emptyList())

    @Test
    fun newProject_HasTheDefaultTable() {
        assertEquals(CollisionLayerTable(), project().collisionLayers)
    }

    @Test
    fun command_AppliesToTheProjectAndTheFactory_AndUndoes() {
        val project = project()
        val table = CollisionLayerTable().withName(1, "Player").withPair(0, 1, false)
        val command = SetCollisionLayersCommand(project, table)

        command.execute()
        assertEquals(table, project.collisionLayers)
        assertEquals(table, Physics3DFactory.collisionLayers)

        command.undo()
        assertEquals(CollisionLayerTable(), project.collisionLayers)
        assertEquals(CollisionLayerTable(), Physics3DFactory.collisionLayers)
    }

    @Test
    fun command_SameTable_IsNoOp() {
        assertTrue(SetCollisionLayersCommand(project(), CollisionLayerTable()).isNoOp)
    }

    @Test
    fun removeLayer_ClearsItsNameAndItsDisabledPairs() {
        val table = CollisionLayerTable().withName(1, "Player").withName(2, "Board").withPair(1, 2, false).withPair(0, 2, false)
        val removed = CollisionLayerEdits.remove(table, 2)
        assertEquals(CollisionLayerTable().withName(1, "Player"), removed)
    }
}
