package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class UndoCoverageGuardTest {
    private val editor = File("src/main/kotlin/com/pafoid/skate/editor").absoluteFile
    private val uiRoots = listOf("ui/windows", "ui/menus", "imgui", "search/providers").map { File(editor, it) }

    private fun kotlinFiles(roots: List<File>) = roots.flatMap { SourceIndex.kotlinFiles(it) }

    private fun File.rel() = relativeTo(editor).invariantSeparatorsPath

    private fun codeLines(file: File) = SourceIndex.lines(file).withIndex()
        .filter { (_, l) -> l.trimStart().let { !it.startsWith("//") && !it.startsWith("*") } }

    private val fileCommandsAllowed = mapOf(
        "animation/CreateAnimationClipCommand.kt" to "writes a new .skanim clip file (ANI-17); undo never deletes files",
        "animation/SaveAnimationClipCommand.kt" to "writes the edited .skanim file (ANI-14); undo never rewrites files, the edits stay undoable",
        "animation/CreateControllerCommand.kt" to "writes a new .controller.json (ANI-21); undo never deletes files",
        "animation/SaveControllerCommand.kt" to "writes the edited .controller.json (ANI-21); undo never rewrites files, the edits stay undoable",
        "objects/MaterialCommands.kt" to "SaveMaterialAssetCommand writes a file; undo never deletes or rewrites files",
        "project/CloseOtherScenesCommand.kt" to "scene tabs (session state, not scene data)",
        "project/CloseAllScenesCommand.kt" to "scene tabs (session state, not scene data)",
        "project/CloseSceneCommand.kt" to "scene tabs (session state, not scene data)",
        "project/CloseProjectCommand.kt" to "project lifecycle",
        "project/CreateProjectCommand.kt" to "project lifecycle (creates files)",
        "project/OpenProjectFileCommand.kt" to "project lifecycle",
        "project/LoadLastProjectCommand.kt" to "project lifecycle",
        "project/CreateSceneCommand.kt" to "writes a new .scene file; undo never deletes files",
        "project/DuplicateSceneAsTestCommand.kt" to "writes a new .scene file; undo never deletes files",
        "project/DeleteSceneCommand.kt" to "deletes a file, after a confirmation",
        "project/SaveSceneCommand.kt" to "file write",
        "project/SaveSceneAsCommand.kt" to "file write",
        "project/SaveProjectCommand.kt" to "file write",
        "project/WriteTextFileCommand.kt" to "SaveScriptCommand writes a script; the script editor has its own undo",
        "scene/SwitchSceneCommand.kt" to "scene tab navigation",
        "terrain/CreateTerrainAssetCommand.kt" to "writes the terrain's asset files; undo never deletes files",
        "vcs/VcsCommands.kt" to "Git actions (EDT-60): history cannot be undone with Ctrl+Z; discard asks first",
    )

    @Test
    fun FileCommands_AreAllListedWithAReason() {
        val commands = File(editor, "commands")
        val fileCommand = Regex("""\bopKind\b[^\n]*\bOpKind\.FILE\b""")
        val found = kotlinFiles(listOf(commands))
            .filter { fileCommand.containsMatchIn(SourceIndex.text(it)) }
            .map { it.relativeTo(commands).invariantSeparatorsPath }
            .toSet()
        assertEquals(
            emptySet<String>(),
            found - fileCommandsAllowed.keys,
            "New file commands (no undo step): make them undoable, or add them here with a reason",
        )
        assertEquals(
            emptySet<String>(),
            fileCommandsAllowed.keys - found,
            "Stale entries: these commands are undoable now; remove them from the list",
        )
    }

    @Test
    fun UiCode_DoesNotAddRemoveOrResetComponentsAndObjectsDirectly() {
        val mutation = Regex("""\b(addComponent|removeComponent|attachComponent|addChild|removeChild)\s*\(|\b(component|cmp|it)\.reset\(\)""")
        val violations = kotlinFiles(uiRoots).flatMap { file ->
            codeLines(file).filter { (_, l) -> mutation.containsMatchIn(l) }.map { (i, l) -> "${file.rel()}:${i + 1}: ${l.trim()}" }
        }
        assertTrue(violations.isEmpty(), "Publish an event handled by a command instead:\n" + violations.joinToString("\n"))
    }

    private val inspectorCallsAllowed = mapOf(
        "imgui/components/GameObject.kt" to "receiver is a Component",
        "ui/windows/scene/PropertiesWindow.kt" to "receiver is a Component",
        "ui/windows/audio/AudioInspectorWindow.kt" to "AudioComponent inspector keeps a draft and commits through EditAudioComponentCommand",
    )

    @Test
    fun ComponentInspectors_AreOnlyCalledThroughTheTrackedDispatcher() {
        val call = Regex("""\.imgui\(engine\)""")
        val files = kotlinFiles(uiRoots)
            .filter { it.rel() != "imgui/components/Component.kt" }
            .filter { f -> codeLines(f).any { (_, l) -> call.containsMatchIn(l) } }
            .map { it.rel() }
            .toSet()
        assertEquals(emptySet<String>(), files - inspectorCallsAllowed.keys, "Call component inspectors through Component.imgui (a Component receiver)")
    }

    @Test
    fun Guard_DetectsADirectMutation() {
        val mutation = Regex("""\b(addComponent|removeComponent|attachComponent|addChild|removeChild)\s*\(|\b(component|cmp|it)\.reset\(\)""")
        assertTrue(mutation.containsMatchIn("go.addComponent(BoneOverride())"))
        assertTrue(mutation.containsMatchIn("component.reset()"))
        assertTrue(!mutation.containsMatchIn("wizard.reset()"))
    }
}
