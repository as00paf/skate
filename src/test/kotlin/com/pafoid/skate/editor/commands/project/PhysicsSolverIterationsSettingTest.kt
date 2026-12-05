package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-40: Project Settings › Physics › Solver iterations. */
class PhysicsSolverIterationsSettingTest {
    @AfterEach
    fun reset() {
        Physics3DFactory.solverIterations = SolverIterations.DEFAULT
    }

    private fun project() = Project(name = "P", projectPath = "P/P.skateproject", defaultScene = "Main.scene", scenesPath = emptyList())

    @Test
    fun newProject_UsesTheBackendDefault() {
        assertEquals(SolverIterations.DEFAULT, project().physicsSolverIterations)
    }

    @Test
    fun command_AppliesToTheProjectAndTheFactory_AndUndoes() {
        val project = project()
        val command = SetPhysicsSolverIterationsCommand(project, 24)

        command.execute()
        assertEquals(24, project.physicsSolverIterations)
        assertEquals(24, Physics3DFactory.solverIterations)

        command.undo()
        assertEquals(SolverIterations.DEFAULT, project.physicsSolverIterations)
        assertEquals(SolverIterations.DEFAULT, Physics3DFactory.solverIterations)
    }

    @Test
    fun command_ClampsOutOfRangeValues() {
        val project = project()
        SetPhysicsSolverIterationsCommand(project, 1_000).execute()
        assertEquals(SolverIterations.MAX, project.physicsSolverIterations)
    }

    @Test
    fun command_IsANoOpForTheCurrentValue() {
        assertTrue(SetPhysicsSolverIterationsCommand(project(), SolverIterations.DEFAULT).isNoOp)
    }
}
