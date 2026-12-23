package com.pafoid.skate.templates

import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.textOrNull
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File

data class AiKitUpdateReport(
    val written: List<String>,
    val unchanged: List<String>,
    val kept: List<String>,
    val newFiles: List<String>,
    val deleted: List<String>,
    val engineVersion: String,
    val previousEngineVersion: String?,
)

data class AiKitManifestFile(
    val engineVersion: String?,
    val projectName: String?,
    val template: String?,
    val files: Map<String, String>,
)

object AiKitUpdater {
    const val NEW_SUFFIX = ".new"

    private val TEMPLATE_IN_HUB = Regex("created from the `([^`]+)` template")

    fun readManifest(projectDir: File): AiKitManifestFile? {
        val file = File(projectDir, AiKit.MANIFEST)
        if (!file.isFile) return null
        return try {
            val json = Json.parseToJsonElement(file.readText()).jsonObject
            val files = json.obj("files")?.mapNotNull { (k, v) -> v.textOrNull()?.let { k to it } }?.toMap()
            AiKitManifestFile(
                engineVersion = json.string("engineVersion"),
                projectName = json.string("projectName"),
                template = json.string("template"),
                files = files.orEmpty(),
            )
        } catch (e: Exception) {
            null
        }
    }

    fun templateOf(projectDir: File, manifest: AiKitManifestFile?): String =
        manifest?.template
            ?: File(projectDir, "AGENTS.md").takeIf { it.isFile }?.readText()?.let { TEMPLATE_IN_HUB.find(it)?.groupValues?.get(1) }
            ?: EmptyTemplate.ID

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
            val hash = Hashing.sha256(text)
            val sidecar = File(projectDir, path + NEW_SUFFIX)
            val onDisk = if (file.isFile) Hashing.sha256(file.readText()) else null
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
                Hashing.sha256(file.readText()) == recorded[path] -> {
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

    private fun isSafe(path: String): Boolean {
        val normal = path.replace('\\', '/')
        return normal.isNotEmpty() && !normal.startsWith("/") && !File(normal).isAbsolute && normal.split('/').none { it == ".." }
    }
}
