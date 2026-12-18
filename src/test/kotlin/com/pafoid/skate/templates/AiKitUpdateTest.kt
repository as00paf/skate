package com.pafoid.skate.templates

import com.pafoid.skate.engine.BuildConfig
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiKitUpdateTest {
    @TempDir
    lateinit var dir: File

    private fun file(path: String) = File(dir, path)

    /** Rewrites the manifest as an older engine would have left it, with [files] as recorded hashes. */
    private fun oldManifest(version: String, template: String? = TetrisTemplate.ID, files: Map<String, String>) {
        val text = AiKit.manifestJson("Demo", template ?: "", files).replace(BuildConfig.ENGINE_VERSION, version)
        file(AiKit.MANIFEST).writeText(if (template == null) text.replace(Regex("\\s*\"template\": \"\",?"), "") else text)
    }

    @Test
    fun Update_OnACurrentKit_ChangesNothing() {
        AiKit.write(dir, "Demo", TetrisTemplate.ID)
        val report = AiKitUpdater.update(dir, "Demo")
        assertEquals(emptyList(), report.written + report.kept + report.deleted + report.newFiles)
        assertEquals(AiKit.render("Demo", TetrisTemplate.ID).size, report.unchanged.size)
        assertEquals(BuildConfig.ENGINE_VERSION, report.previousEngineVersion)
    }

    @Test
    fun Update_RewritesUntouchedFiles_KeepsChangedOnes_WritesMissingOnes() {
        AiKit.write(dir, "Demo", TetrisTemplate.ID)
        val hashes = AiKitUpdater.readManifest(dir)!!.files.toMutableMap()
        // Simulate the old engine: its AGENTS.md (untouched) differed from today's render.
        file("AGENTS.md").writeText("old kit hub")
        hashes["AGENTS.md"] = AiKit.sha256("old kit hub")
        // The user changed a skill after the old engine wrote it.
        val skill = ".claude/skills/skate-physics/SKILL.md"
        file(skill).writeText("my notes")
        // A file the user deleted comes back.
        file("CLAUDE.md").delete()
        // A file the old kit had and the new one does not: untouched is deleted, changed is kept.
        file(".claude/skills/skate-old/SKILL.md").apply { parentFile.mkdirs(); writeText("gone") }
        hashes[".claude/skills/skate-old/SKILL.md"] = AiKit.sha256("gone")
        file(".claude/skills/skate-older/SKILL.md").apply { parentFile.mkdirs(); writeText("edited") }
        hashes[".claude/skills/skate-older/SKILL.md"] = AiKit.sha256("original")
        oldManifest("v0.1.0", files = hashes)

        val report = AiKitUpdater.update(dir, "Demo")
        val rendered = AiKit.render("Demo", TetrisTemplate.ID)
        assertEquals(listOf("AGENTS.md", "CLAUDE.md"), report.written.sorted())
        assertEquals(rendered.getValue("AGENTS.md"), file("AGENTS.md").readText())
        assertTrue("`tetris` template" in file("AGENTS.md").readText(), "the manifest's template is rendered again")
        assertEquals(listOf(skill, ".claude/skills/skate-older/SKILL.md"), report.kept)
        assertEquals("my notes", file(skill).readText())
        assertEquals(listOf("$skill.new"), report.newFiles)
        assertEquals(rendered.getValue(skill), file("$skill.new").readText())
        assertEquals(listOf(".claude/skills/skate-old/SKILL.md"), report.deleted)
        assertFalse(file(".claude/skills/skate-old/SKILL.md").exists())
        assertEquals("edited", file(".claude/skills/skate-older/SKILL.md").readText())
        assertEquals("v0.1.0", report.previousEngineVersion)

        val manifest = AiKitUpdater.readManifest(dir)!!
        assertEquals(BuildConfig.ENGINE_VERSION, manifest.engineVersion)
        assertEquals(TetrisTemplate.ID, manifest.template)
        assertEquals(AiKit.sha256(rendered.getValue("AGENTS.md")), manifest.files["AGENTS.md"])
        assertEquals(hashes[skill], manifest.files[skill], "a kept file keeps its recorded hash, so it still counts as changed")
        assertFalse(".claude/skills/skate-old/SKILL.md" in manifest.files)

        // Merging the .new file by hand makes the next update see the file as current and drop the .new file.
        file(skill).writeText(file("$skill.new").readText())
        val second = AiKitUpdater.update(dir, "Demo")
        assertEquals(emptyList(), second.kept.filter { it == skill } + second.written)
        assertFalse(file("$skill.new").exists())
        assertEquals(AiKit.sha256(rendered.getValue(skill)), AiKitUpdater.readManifest(dir)!!.files[skill])
    }

    @Test
    fun Update_WithTheSameEngineVersion_RewritesAnUntouchedFileWhoseContentChanged() {
        // an engine rebuilt at the same version added script API types; the kit must follow its content.
        AiKit.write(dir, "Demo", EmptyTemplate.ID)
        val api = ".claude/skills/skate-scripting/references/script-api.md"
        val stale = file(api).readText().replace("ScriptUiText", "ScriptOld")
        file(api).writeText(stale)
        val hashes = AiKitUpdater.readManifest(dir)!!.files.toMutableMap().apply { put(api, AiKit.sha256(stale)) }
        oldManifest(BuildConfig.ENGINE_VERSION, EmptyTemplate.ID, hashes)

        val report = AiKitUpdater.update(dir, "Demo")
        assertEquals(listOf(api), report.written)
        assertEquals(BuildConfig.ENGINE_VERSION, report.previousEngineVersion)
        val text = file(api).readText()
        assertTrue(listOf("ScriptUiText", "ScriptAudioSource", "ScriptMaterial").all { it in text })
    }

    @Test
    fun Update_WithForce_OverwritesChangedFiles() {
        AiKit.write(dir, "Demo", EmptyTemplate.ID)
        file("AGENTS.md").writeText("mine")
        val report = AiKitUpdater.update(dir, "Demo", force = true)
        assertEquals(listOf("AGENTS.md"), report.written)
        assertEquals(emptyList(), report.kept + report.newFiles)
        assertEquals(AiKit.render("Demo", EmptyTemplate.ID).getValue("AGENTS.md"), file("AGENTS.md").readText())
    }

    @Test
    fun Update_OfAKitWithNoManifest_KeepsItsFilesAndReadsTheTemplateFromTheHub() {
        file("AGENTS.md").writeText("# Demo\n\nDemo is a game project for the Skate engine, created from the `racing` template.\n")
        val report = AiKitUpdater.update(dir, "Demo")
        assertEquals(listOf("AGENTS.md"), report.kept, "no recorded hash: the user's file")
        assertTrue("`racing` template" in file("AGENTS.md.new").readText())
        assertTrue(report.written.contains("CLAUDE.md"))
        assertNull(report.previousEngineVersion)
        assertEquals("racing", AiKitUpdater.readManifest(dir)!!.template)
        assertTrue(file(".gitignore").readText().contains("Captures/"))
    }

    @Test
    fun Update_NeverTouchesPathsOutsideTheProject() {
        val outside = File(dir.parentFile, "outside-${dir.name}.md").apply { writeText("x") }
        try {
            oldManifest("v0.1.0", files = mapOf("../${outside.name}" to AiKit.sha256("x")))
            val report = AiKitUpdater.update(dir, "Demo")
            assertTrue(outside.exists())
            assertEquals(emptyList(), report.deleted)
        } finally {
            outside.delete()
        }
    }

    @Test
    fun StaleWarning_ForAnOlderKitOrOneWithNoManifest() {
        assertNull(AiKitUpdater.staleWarning(dir), "no kit, no warning")
        AiKit.write(dir, "Demo", EmptyTemplate.ID)
        assertNull(AiKitUpdater.staleWarning(dir))
        assertNull(AiKitUpdater.staleWarning(dir, "v0.0.1"), "a kit newer than the engine is not stale")
        val warning = assertNotNull(AiKitUpdater.staleWarning(dir, "v99.0"))
        assertTrue("older than v99.0" in warning && "skate ai update" in warning, warning)
        file(AiKit.MANIFEST).delete()
        assertTrue(AiKitUpdater.staleWarning(dir)!!.contains("predate"), "the kit from before the manifest")
        file(AiKit.MANIFEST).writeText("{broken")
        assertNotNull(AiKitUpdater.staleWarning(dir))
    }

    @Test
    fun CompareVersions_ComparesNumberByNumber() {
        assertEquals(0, AiKitUpdater.compareVersions("v0.46.0.1.19", "v0.46.0.1.19"))
        assertTrue(AiKitUpdater.compareVersions("v0.46.0.1.9", "v0.46.0.1.19") < 0)
        assertTrue(AiKitUpdater.compareVersions("v0.47", "v0.46.0.1.19") > 0)
        assertEquals(0, AiKitUpdater.compareVersions("0.46", "v0.46.0"))
    }
}
