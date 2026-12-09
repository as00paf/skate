package com.pafoid.skate.cli

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.assets.pack.FileChannelPackSource
import com.pafoid.skate.engine.assets.pack.PackIndexStats
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.TemplateRegistry
import java.io.File

class CliException(message: String) : Exception(message)

data class ValidationReport(val errors: List<String>, val warnings: List<String>, val sceneCount: Int) {
    val isValid get() = errors.isEmpty()
}

data class RunStats(
    val sceneName: String,
    val frames: Int,
    val simulatedSeconds: Float,
    val wallMillis: Double,
    val gameObjects: Int,
    val components: Int,
)

/** Headless project operations. Everything here reuses engine/editor services and never opens a window. */
class SkateCliService(
    private val engine: Engine = Engine(),
    private val serializer: Serializer = engine.serializer,
    private val out: (String) -> Unit = ::println,
) {

    /**
     * Creates [name] in [parent] from [settings] through the shared [ProjectCreator] (EDT-59), headless: prefabs keep
     * path references only. `skate create` defaults to the Empty template.
     */
    fun createProject(name: String, parent: File, settings: NewProjectSettings = NewProjectSettings(EmptyTemplate.ID)): File {
        val prefabs = PrefabsGenerator(engine, loadAssets = false)
        val project = ProjectCreator(serializer).create(name, parent, settings, prefabs).getOrElse { e ->
            throw CliException(e.message ?: e.javaClass.simpleName)
        }
        out("Created project '${project.name}' from the ${settings.template} template at ${project.projectPath}")
        return File(project.projectPath)
    }

    /**
     * `skate sample <id>`: the [TemplateRegistry.sampleNames] project from that template, in reference mode (AST-26
     * §6, EDT-59 answer 8).
     */
    fun createSample(templateId: String, parent: File): File {
        val name = TemplateRegistry.sampleNames[templateId]
            ?: throw CliException("Unknown sample '$templateId' (available: ${TemplateRegistry.sampleNames.keys.joinToString()})")
        return createProject(name, parent, NewProjectSettings(template = templateId, copyEngineDefaults = false))
    }

    fun loadProject(path: String): Project {
        val file = resolveProjectFile(path).absoluteFile
        // References are project-relative (AST-09): resolve them against this folder for the rest of the run.
        serializer.assetPaths.projectRoot = file.parentFile
        val project = try {
            serializer.decodeFile<Project>(FileKind.PROJECT, file.readText())
        } catch (e: Exception) {
            throw CliException("Could not read project ${file.path}: ${e.message}")
        }
        // The stored path may be stale when the project folder was moved
        project.projectPath = file.absolutePath
        return project
    }

    fun validate(path: String): ValidationReport {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val project = try {
            loadProject(path)
        } catch (e: CliException) {
            return ValidationReport(listOf(e.message.orEmpty()), emptyList(), 0)
        }
        val dir = project.getProjectDirectory()

        if (project.name.isBlank()) errors += "Project name is blank"
        if (!ProjectLayout.assetsDir(dir).isDirectory) warnings += "Missing ${ProjectLayout.ASSETS_DIR} folder"
        ProjectLayout.duplicateAssetFolders(dir).forEach { warnings += "Duplicate assets folder: ${it.relativeTo(dir).path}" }
        if (project.scenesPath.isEmpty()) errors += "Project has no scenes"

        val sceneFiles = project.scenesPath.map { locate(it, dir) }
        sceneFiles.forEachIndexed { i, file ->
            if (!file.exists()) {
                errors += "Scene file not found: ${project.scenesPath[i]}"
                return@forEachIndexed
            }
            try {
                serializer.decodeFile<Scene>(FileKind.SCENE, file.readText())
            } catch (e: Exception) {
                errors += "Scene ${file.name} is not valid: ${e.message?.lineSequence()?.firstOrNull()}"
            }
        }

        val defaultScene = locate(project.defaultScene, dir)
        if (!defaultScene.exists()) errors += "Default scene not found: ${project.defaultScene}"
        else if (sceneFiles.none { it.name == defaultScene.name }) warnings += "Default scene is not listed in scenesPath"

        return ValidationReport(errors, warnings, sceneFiles.count { it.exists() })
    }

    fun pack(path: String): File {
        val project = loadProject(path)
        // The packer writes to Builds/ (ProjectLayout.BUILDS_DIR): look there, not in a differently cased folder (TLG-19)
        val buildsDir = AssetsPacker.defaultOutputDir(project).also { it.mkdirs() }
        if (!AssetsPacker(engine.logger).pack(project)) throw CliException("Packing failed")
        val bin = File(buildsDir, AssetsPacker.BIN_FILE)
        if (!bin.exists()) throw CliException("Packing did not produce ${bin.path}")
        out("Packed assets into ${bin.path} (${bin.length()} bytes)")
        return bin
    }

    /**
     * Prints and returns what [bin]'s pack index costs to load (AST-18 §2, AST-32): its size, entries and decode time,
     * decoded the way the game reads it (`Serializer.decode<Atlas>`). Only the index header is read.
     */
    fun packStats(bin: File, runs: Int = 20): PackIndexStats {
        if (!bin.isFile) throw CliException("No pack at ${bin.path}")
        val stats = FileChannelPackSource(bin).use { source ->
            PackIndexStats.measure(source, bin.length(), runs) { text ->
                serializer.decode<Atlas?>(text)?.values?.sumOf { it.size } ?: throw CliException("${bin.name} has no readable index")
            }
        }
        out(stats.format())
        return stats
    }

    fun export(path: String, output: File): File {
        val report = validate(path)
        if (!report.isValid) throw CliException("Project is invalid:\n" + report.errors.joinToString("\n") { "  - $it" })
        val bin = pack(path)
        output.mkdirs()
        val target = File(output, bin.name)
        bin.copyTo(target, overwrite = true)
        out("Exported to ${target.path}")
        return target
    }

    val logs get() = engine.logger.logs

    fun loadScenes(project: Project): List<Scene> {
        val dir = project.getProjectDirectory()
        return project.scenesPath.map { locate(it, dir) }.filter { it.exists() }.map {
            try {
                serializer.decodeFile<Scene>(FileKind.SCENE, it.readText())
            } catch (e: Exception) {
                throw CliException("Scene ${it.name} is not valid: ${e.message?.lineSequence()?.firstOrNull()}")
            }
        }
    }

    fun run(path: String, sceneName: String?, frames: Int, dt: Float): RunStats {
        val project = loadProject(path)
        val scenes = loadScenes(project)
        if (scenes.isEmpty()) throw CliException("Project has no loadable scenes")
        val defaultName = File(project.defaultScene.replace('\\', '/')).nameWithoutExtension
        val scene = if (sceneName != null) {
            scenes.firstOrNull { it.name == sceneName } ?: throw CliException("Scene '$sceneName' not found")
        } else {
            scenes.firstOrNull { it.name == defaultName } ?: scenes.first()
        }

        // Nothing is drawn headless, and resolving the sky would upload a GL texture with no context (JVM abort).
        scene.getComponent<EnvironmentComponent>()?.skyTexture = null
        engine.sceneManager.openScene(scene, forceSingle = true)
        scene.start()
        val start = System.nanoTime()
        repeat(frames) { scene.update(dt) }
        val wallMillis = (System.nanoTime() - start) / 1_000_000.0

        val stats = RunStats(scene.name, frames, frames * dt, wallMillis, countObjects(scene) - 1, countComponents(scene))
        engine.sceneManager.closeAllScenes()
        out(
            "Scene '${stats.sceneName}': ${stats.frames} frames (${"%.2f".format(stats.simulatedSeconds)}s simulated) " +
                "in ${"%.2f".format(stats.wallMillis)} ms, ${stats.gameObjects} objects, ${stats.components} components"
        )
        return stats
    }

    private fun countObjects(obj: GameObject): Int = 1 + obj.children.sumOf { countObjects(it) }

    private fun countComponents(obj: GameObject): Int = obj.components.size + obj.children.sumOf { countComponents(it) }

    private fun resolveProjectFile(path: String): File {
        val file = File(path)
        if (file.isDirectory) {
            return file.listFiles { f -> f.extension == "skateproject" }?.firstOrNull()
                ?: throw CliException("No .skateproject file found in ${file.path}")
        }
        if (!file.exists()) throw CliException("Project not found: $path")
        return file
    }

    // Scene paths are project-relative (or absolute in projects saved before AST-09, maybe with Windows separators);
    // fall back to <project>/Scenes/<file>
    private fun locate(stored: String, projectDir: File): File {
        val direct = File(stored)
        if (direct.isAbsolute && direct.exists()) return direct
        File(projectDir, stored).takeIf { it.exists() }?.let { return it }
        val fileName = stored.substringAfterLast('\\').substringAfterLast('/')
        return File(ProjectLayout.scenesDir(projectDir), fileName)
    }
}
