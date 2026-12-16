package com.pafoid.skate.editor.scripting.code

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class CodeTemplatesTest {

    @TempDir
    lateinit var project: File

    private val code get() = File(project, "Code")

    private fun write(plan: CodeTemplates.Plan): List<File> {
        assertTrue(plan is CodeTemplates.Plan.Write, "$plan")
        return (plan as CodeTemplates.Plan.Write).files.map { (file, text) -> file.apply { parentFile.mkdirs(); writeText(text) } }
    }

    @Test
    fun ClassName_AcceptsKotlinNamesAndCapitalises() {
        assertEquals("Spinner", CodeTemplates.className("Spinner.kt"))
        assertEquals("Spinner", CodeTemplates.className(" spinner "))
        assertEquals("_Hp2", CodeTemplates.className("_Hp2"))
        assertNull(CodeTemplates.className("2fast"))
        assertNull(CodeTemplates.className("my-system"))
        assertNull(CodeTemplates.className("object"))
        assertNull(CodeTemplates.className(""))
    }

    @Test
    fun FirstComponent_AlsoCreatesTheModuleThatRegistersIt() {
        val files = write(CodeTemplates.plan(code, code, CodeFileKind.COMPONENT, "Spinner"))

        assertEquals(listOf("Game.kt", "Spinner.kt"), files.map { it.name })
        assertTrue(files[0].readText().contains("hooks.component { Spinner() }"))
        assertTrue(files[0].readText().contains("// hooks.system(MySystem())"))
        assertTrue(files[1].readText().contains("@Serializable\nclass Spinner("))
        assertTrue(CodeTemplates.hasModule(code))
    }

    @Test
    fun FirstSystem_ModuleInstallsIt() {
        val files = write(CodeTemplates.plan(code, code, CodeFileKind.SYSTEM, "SpinnerSystem"))

        assertTrue(files[0].readText().contains("hooks.system(SpinnerSystem())"))
        assertTrue(files[1].readText().contains("class SpinnerSystem : System()"))
    }

    @Test
    fun LaterFiles_AreWrittenAloneInTheChosenFolder() {
        write(CodeTemplates.plan(code, code, CodeFileKind.COMPONENT, "Spinner"))
        val sub = File(code, "systems")

        val files = write(CodeTemplates.plan(code, sub, CodeFileKind.SYSTEM, "SpinnerSystem"))

        assertEquals(listOf(File(sub, "SpinnerSystem.kt")), files)
    }

    @Test
    fun Plan_RefusesASecondModuleAnExistingFileAndABadName() {
        write(CodeTemplates.plan(code, code, CodeFileKind.MODULE, "Game"))

        assertEquals(CodeTemplates.Plan.Refused("error.new_code.module_exists"), CodeTemplates.plan(code, code, CodeFileKind.MODULE, "Other"))
        assertEquals(CodeTemplates.Plan.Refused("error.new_code.exists"), CodeTemplates.plan(code, code, CodeFileKind.COMPONENT, "Game"))
        assertEquals(CodeTemplates.Plan.Refused("error.new_code.invalid_name"), CodeTemplates.plan(code, code, CodeFileKind.SYSTEM, "a b"))
    }

    @Test
    fun HasModule_FindsAnObjectOrClassImplementingGameModule() {
        assertFalse(CodeTemplates.hasModule(code))
        File(code, "a/My.kt").apply { parentFile.mkdirs(); writeText("class My(val x: Int) : Foo(), GameModule {\n}") }
        assertTrue(CodeTemplates.hasModule(code))
    }

    @Test
    fun IsCodeFile_OnlyUnderTheProjectsCodeFolder() {
        assertTrue(CodeTemplates.isCodeFile(File(code, "Game.kt"), project))
        assertTrue(CodeTemplates.isCodeFile(code, project))
        assertFalse(CodeTemplates.isCodeFile(File(project, "Assets/Scripts/a.kt"), project))
        assertFalse(CodeTemplates.isCodeFile(File(project, "CodeX/a.kt"), project))
        assertFalse(CodeTemplates.isCodeFile(File(code, "Game.kt"), null))
    }
}
