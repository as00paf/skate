package com.pafoid.skate.templates

import com.pafoid.skate.engine.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** What [AiKitUpdater.update] did, as project-relative paths. */
data class AiKitUpdateReport(
    /** New files and untouched files rewritten (or changed files, with `force`). */
    val written: List<String>,
    /** Already the same as the current kit. */
    val unchanged: List<String>,
    /** Changed by the user and left as they are; see [newFiles]. */
    val kept: List<String>,
    /** `<file>.new` beside each kept file the kit still has: the current kit's version, to merge by hand. */
    val newFiles: List<String>,
    /** Untouched files the current kit no longer has. */
    val deleted: List<String>,
    val engineVersion: String,
    val previousEngineVersion: String?,
)

/** `.skate-ai-kit.json`, read back. [files]: path to the hash of the content the kit wrote. */
data class AiKitManifestFile(val engineVersion: String?, val projectName: String?, val template: String?, val files: Map<String, String>)

/**
 * Updates a project's AI kit to the running engine's (docs/design/CLI-5.md, "Updating existing projects"). Per file:
 * missing, written; on disk with the recorded hash (untouched), overwritten; changed by the user, kept with the new
 * version written beside it as `<file>.new`, unless `force`. Files the kit no longer has are deleted only when
 * untouched. A file on disk with no recorded hash counts as changed by the user, unless it already matches.
 */
object AiKitUpdater {
    const val NEW_SUFFIX = ".new"

    private val TEMPLATE_IN_HUB = Regex("created from the `([^`]+)` template")

    fun readManifest(projectDir: File): AiKitManifestFile? {
        val file = File(projectDir, AiKit.MANIFEST)
        if (!file.isFile) return null
        return try {
            val json = Json.parseToJsonElement(file.readText()).jsonObject
            fun str(key: String) = json[key]?.jsonPrimitive?.contentOrNull
            val files = (json["files"] as? JsonObject)?.mapNotNull { (k, v) -> v.jsonPrimitive.contentOrNull?.let { k to it } }?.toMap()
            AiKitManifestFile(str("engineVersion"), str("projectName"), str("template"), files.orEmpty())
        } catch (e: Exception) {
            null
        }
    }

    /** The template the kit was rendered for: the manifest's, else the one the hub names, else [EmptyTemplate]. */
    fun templateOf(projectDir: File, manifest: AiKitManifestFile?): String =
        manifest?.template
            ?: File(projectDir, "AGENTS.md").takeIf { it.isFile }?.readText()?.let { TEMPLATE_IN_HUB.find(it)?.groupValues?.get(1) }
            ?: EmptyTemplate.ID

    /** [windows]: the MCP configs are rendered for Windows (see [AiKit.render]). */
    fun update(projectDir: File, projectName: String, force: Boolean = false, windows: Boolean = AiKit.isWindows()): AiKitUpdateReport {
        val manifest = readManifest(projectDir)
        val recorded = manifest?.files.orEmpty().filterKeys(::isSafe)
        val templateId = templateOf(projectDir, manifest)
        val rendered = AiKit.render(projectName, templateId, windows)
        val written = mutableListOf<String>()
        val unchanged = mutableListOf<String>()
        val kept = mutableListOf<String>()
        val newFiles = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val hashes = linkedMapOf<String, String>()

        rendered.forEach { (path, text) ->
            val file = File(projectDir, path)
            val hash = AiKit.sha256(text)
            val sidecar = File(projectDir, path + NEW_SUFFIX)
            val onDisk = if (file.isFile) AiKit.sha256(file.readText()) else null
            when {
                onDisk == hash -> {
                    unchanged += path
                    hashes[path] = hash
                    sidecar.delete()
                }
                onDisk == null || onDisk == recorded[path] || force -> {
                    file.parentFile.mkdirs()
                    file.writeText(text)
                    written += path
                    hashes[path] = hash
                    sidecar.delete()
                }
                else -> {
                    sidecar.writeText(text)
                    kept += path
                    newFiles += path + NEW_SUFFIX
                    recorded[path]?.let { hashes[path] = it }
                }
            }
        }
        (recorded.keys - rendered.keys).sorted().forEach { path ->
            val file = File(projectDir, path)
            when {
                !file.isFile -> Unit
                AiKit.sha256(file.readText()) == recorded[path] -> {
                    file.delete()
                    deleted += path
                }
                else -> kept += path
            }
        }

        File(projectDir, AiKit.MANIFEST).writeText(AiKit.manifestJson(projectName, templateId, hashes))
        AiKit.addGitIgnoreEntries(File(projectDir, ".gitignore"))
        return AiKitUpdateReport(written, unchanged, kept, newFiles, deleted, BuildConfig.ENGINE_VERSION, manifest?.engineVersion)
    }

    /**
     * A warning for `project.validate` when the project's kit is older than the running engine, or is the kit from
     * before the manifest existed; null when the kit is current or the project has none.
     */
    fun staleWarning(projectDir: File, engineVersion: String = BuildConfig.ENGINE_VERSION): String? {
        val manifest = readManifest(projectDir)
        val hint = "run `skate ai update .` (project.updateAiFiles)"
        if (manifest == null) {
            val oldKit = File(projectDir, "${AiKit.SKILLS_DIR}/skate-project/SKILL.md").isFile || File(projectDir, AiKit.MANIFEST).isFile
            return if (oldKit) "The AI files predate this engine's kit (no readable ${AiKit.MANIFEST}): $hint" else null
        }
        val version = manifest.engineVersion
        if (version != null && compareVersions(version, engineVersion) >= 0) return null
        return "The AI files were written by engine ${version ?: "(unknown)"}, older than $engineVersion: $hint"
    }

    /** Compares dotted versions number by number (`v0.46.0.1.19`); a part that is not a number compares as 0. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    /** A manifest path the update may touch: relative, inside the project. */
    private fun isSafe(path: String): Boolean {
        val normal = path.replace('\\', '/')
        return normal.isNotEmpty() && !normal.startsWith("/") && !File(normal).isAbsolute && normal.split('/').none { it == ".." }
    }
}
