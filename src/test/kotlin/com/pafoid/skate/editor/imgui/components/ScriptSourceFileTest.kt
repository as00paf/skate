package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScriptSourceFileTest {
    @TempDir
    lateinit var project: File

    @Test
    fun aProjectPath_IsReadFromTheProject_NotTheWorkingFolder() {
        val script = File(project, "Assets/Scripts/Mover.kts")
        script.parentFile.mkdirs()
        script.writeText("// @param speed: Float = 5\n")
        val paths = AssetPaths().apply { projectRoot = project }

        val file = ScriptComponent("Assets/Scripts/Mover.kts").sourceFile(paths)

        assertEquals(script.absoluteFile, file.absoluteFile)
        assertEquals(listOf("speed"), ScriptParameterCache.of(file).map { it.name })
        assertEquals(script.absoluteFile, ScriptComponent(script.absolutePath).sourceFile(paths).absoluteFile)
    }

    @Test
    fun everyScriptLanguage_CanBePickedAsAScript() {
        listOf("Mover.kts", "Mover.lua", "Mover.ts", "Mover.js").forEach {
            assertTrue(AssetRefs.accepts(AssetFolder.SCRIPTS, "Assets/Scripts/$it"), it)
        }
    }
}
