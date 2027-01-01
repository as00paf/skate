package com.pafoid.skate.templates

import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.utils.Hashing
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

    private fun readManifest() = assertNotNull(AiKitUpdater.readManifest(dir))

    private fun oldManifest(version: String, template: String? = FallingBlocksTemplate.ID, files: Map<String, String>) {
        val text = AiKit.manifestJson("Demo", template ?: "", files).replace(BuildConfig.ENGINE_VERSION, version)
        file(AiKit.MANIFEST).writeText(if (template == null) text.replace(Regex("\\s*\"template\": \"\",?"), "") else text)
    }

    @Test
    fun Update_OnACurrentKit_ChangesNothing() {
        AiKit.write(dir, "Demo", FallingBlocksTemplate.ID)
        val report = AiKitUpdater.update(dir, "Demo")
        assertEquals(emptyList(), report.written + report.kept + report.deleted + report.newFiles)
        assertEquals(AiKit.render("Demo", FallingBlocksTemplate.ID).size, report.unchanged.size)
        assertEquals(BuildConfig.ENGINE_VERSION, report.previousEngineVersion)
    }

    @Test
    fun Update_RewritesUntouchedFiles_KeepsChangedOnes_WritesMissingOnes() {
        AiKit.write(dir, "Demo", FallingBlocksTemplate.ID)
        val hashes = readManifest().files.toMutableMap()
        file("AGENTS.md").writeText("old kit hub")
        hashes["AGENTS.md"] = Hashing.sha256("old kit hub")
        val skill = ".claude/skills/skate-physics/SKILL.md"
        file(skill).writeText("my notes")
        file("CLAUDE.md").delete()
        file(".claude/skills/skate-old/SKILL.md").apply { parentFile.mkdirs(); writeText("gone") }
        hashes[".claude/skills/skate-old/SKILL.md"] = Hashing.sha256("gone")
        file(".claude/skills/skate-older/SKILL.md").apply { parentFile.mkdirs(); writeText("edited") }
        hashes[".claude/skills/skate-older/SKILL.md"] = Hashing.sha256("original")
        oldManifest("v0.1.0", files = hashes)

        val report = AiKitUpdater.update(dir, "Demo")
        val rendered = AiKit.render("Demo", FallingBlocksTemplate.ID)
        assertEquals(listOf("AGENTS.md", "CLAUDE.md"), report.written.sorted())
        assertEquals(rendered.getValue("AGENTS.md"), file("AGENTS.md").readText())
        val agents = file("AGENTS.md").readText()
        assertTrue("`falling-blocks` template" in agents, "the manifest's template is rendered again")
        assertEquals(listOf(skill, ".claude/skills/skate-older/SKILL.md"), report.kept)
        assertEquals("my notes", file(skill).readText())
        assertEquals(listOf("$skill.new"), report.newFiles)
        assertEquals(rendered.getValue(skill), file("$skill.new").readText())
        assertEquals(listOf(".claude/skills/skate-old/SKILL.md"), report.deleted)
        assertFalse(file(".claude/skills/skate-old/SKILL.md").exists())
        assertEquals("edited", file(".claude/skills/skate-older/SKILL.md").readText())
        assertEquals("v0.1.0", report.previousEngineVersion)

        val manifest = readManifest()
        assertEquals(BuildConfig.ENGINE_VERSION, manifest.engineVersion)
        assertEquals(FallingBlocksTemplate.ID, manifest.template)
        assertEquals(Hashing.sha256(rendered.getValue("AGENTS.md")), manifest.files["AGENTS.md"])
        assertEquals(hashes[skill], manifest.files[skill], "a kept file keeps its recorded hash, so it still counts as changed")
        assertFalse(".claude/skills/skate-old/SKILL.md" in manifest.files)

        file(skill).writeText(file("$skill.new").readText())
        val second = AiKitUpdater.update(dir, "Demo")
        assertEquals(emptyList(), second.kept.filter { it == skill } + second.written)
        assertFalse(file("$skill.new").exists())
        assertEquals(Hashing.sha256(rendered.getValue(skill)), readManifest().files[skill])
    }

    @Test
    fun Update_WithTheSameEngineVersion_RewritesAnUntouchedFileWhoseContentChanged() {
        AiKit.write(dir, "Demo", EmptyTemplate.ID)
        val api = ".claude/skills/skate-scripting/references/script-api.md"
        val stale = file(api).readText().replace("ScriptUiText", "ScriptOld")
        file(api).writeText(stale)
        val hashes = readManifest().files.toMutableMap().apply { put(api, Hashing.sha256(stale)) }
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
        assertEquals("racing", readManifest().template)
        assertTrue(file(".gitignore").readText().contains("Captures/"))
    }

    @Test
    fun Update_NeverTouchesPathsOutsideTheProject() {
        val outside = File(dir.parentFile, "outside-${dir.name}.md").apply { writeText("x") }
        try {
            oldManifest("v0.1.0", files = mapOf("../${outside.name}" to Hashing.sha256("x")))
            val report = AiKitUpdater.update(dir, "Demo")
            assertTrue(outside.exists())
            assertEquals(emptyList(), report.deleted)
        } finally {
            outside.delete()
        }
    }

    @Test
    fun ReadManifest_IgnoresMistypedValuesAndRejectsAnythingButAnObject() {
        file(AiKit.MANIFEST).writeText(
            """{"engineVersion": {}, "projectName": "Demo", "template": null, "files": {"a.md": "1", "b.md": []}}""",
        )
        assertEquals(AiKitManifestFile(null, "Demo", null, mapOf("a.md" to "1")), readManifest())
        file(AiKit.MANIFEST).writeText("[]")
        assertNull(AiKitUpdater.readManifest(dir))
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
        val oldKitWarning = assertNotNull(AiKitUpdater.staleWarning(dir))
        assertTrue("predate" in oldKitWarning, "the kit from before the manifest")
        file(AiKit.MANIFEST).writeText("{broken")
        assertNotNull(AiKitUpdater.staleWarning(dir))
    }

    @Test
    fun StaleWarning_ForTheSameVersionWithOtherContents() {
        val skill = ".claude/skills/skate-physics/SKILL.md"
        val removed = ".claude/skills/skate-old/SKILL.md"
        AiKit.write(dir, "Demo", FallingBlocksTemplate.ID)
        val current = readManifest().files
        fun kit(files: Map<String, String>) = oldManifest(BuildConfig.ENGINE_VERSION, files = files)

        val skillText = file(skill).readText()
        file(skill).writeText("older build")
        kit(current + (skill to Hashing.sha256("older build")))
        val warning = assertNotNull(AiKitUpdater.staleWarning(dir))
        assertTrue("another build" in warning && "(1 outdated)" in warning && "skate ai update" in warning, warning)
        file(skill).writeText(skillText)

        file(removed).apply { parentFile.mkdirs(); writeText("gone") }
        kit(current + (removed to Hashing.sha256("gone")))
        assertNotNull(AiKitUpdater.staleWarning(dir), "a file the kit no longer has")
        file(removed).delete()

        file(skill).delete()
        kit(current - skill)
        assertNotNull(AiKitUpdater.staleWarning(dir), "a file the kit gained")

        AiKitUpdater.update(dir, "Demo")
        assertNull(AiKitUpdater.staleWarning(dir), "updated")
    }

    @Test
    fun StaleWarning_IgnoresFilesTheUserChangedOrDeleted() {
        AiKit.write(dir, "Demo", EmptyTemplate.ID)
        file("AGENTS.md").appendText("my notes")
        file("CLAUDE.md").delete()
        assertNull(AiKitUpdater.staleWarning(dir))

        val files = readManifest().files + ("AGENTS.md" to Hashing.sha256("older build"))
        oldManifest(BuildConfig.ENGINE_VERSION, EmptyTemplate.ID, files)
        assertNull(AiKitUpdater.staleWarning(dir), "changed by the user and by the kit")
    }

    @Test
    fun StaleWarning_IgnoresTheOsTheKitWasWrittenOn() {
        AiKit.write(dir, "Demo", EmptyTemplate.ID, windows = !AiKit.isWindows())
        assertNull(AiKitUpdater.staleWarning(dir))
    }

    @Test
    fun CompareVersions_ComparesNumberByNumber() {
        assertEquals(0, AiKitUpdater.compareVersions("v0.46.0.1.19", "v0.46.0.1.19"))
        assertTrue(AiKitUpdater.compareVersions("v0.46.0.1.9", "v0.46.0.1.19") < 0)
        assertTrue(AiKitUpdater.compareVersions("v0.47", "v0.46.0.1.19") > 0)
        assertEquals(0, AiKitUpdater.compareVersions("0.46", "v0.46.0"))
    }
}
