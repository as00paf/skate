package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.editor.commands.project.TestScenes
import com.pafoid.skate.engine.project.Project
import java.io.File

internal object SceneFileArguments {
    private const val EXTENSION = ".scene"

    val EXCLUDED = OpParam(
        "excludedScenes", OpParamType.STRING, required = false,
        doc = "Comma-separated names or paths of the scenes left out " +
            "(default: the test scenes; empty leaves none out); " +
            "an unknown scene, a name two scenes share or the default scene is an error",
    )

    fun parseExcluded(args: OpArgs): List<String>? =
        args.optString(EXCLUDED.name)?.split(',')?.map(String::trim)?.filter(String::isNotEmpty)

    fun leftOut(project: Project, scenes: List<String>?, sceneFiles: () -> List<File>): Set<String> = when {
        scenes == null -> TestScenes.files(project).map { it.path }.toSet()
        scenes.isEmpty() -> emptySet()
        else -> excluded(project, sceneFiles(), scenes)
    }

    fun find(files: Collection<File>, projectDir: File, arg: String): File? {
        val scenes = files.distinctBy { it.canonicalFile }
        val path = arg.replace('\\', '/')
        if ('/' in path) {
            val direct = File(path).let { if (it.isAbsolute) it else File(projectDir, path) }
            val targets = setOf(direct.canonicalFile, File(direct.path + EXTENSION).canonicalFile)
            return scenes.firstOrNull { it.canonicalFile in targets }
        }
        val named = scenes.filter { it.name == arg || it.name == arg + EXTENSION }
        if (named.size > 1) {
            throw OpFailure(
                "${named.size} scenes are named '$arg' (${list(named, projectDir)}): give the path of the one you mean",
            )
        }
        return named.singleOrNull()
    }

    private fun excluded(project: Project, files: List<File>, args: List<String>): Set<String> {
        val dir = project.getProjectDirectory()
        val found = args.associateWith { find(files, dir, it) }
        val unknown = found.filterValues { it == null }.keys
        if (unknown.isNotEmpty()) {
            val names = unknown.joinToString { "'$it'" }
            throw OpFailure("excludedScenes: no scene $names in the project (its scenes: ${list(files, dir)})")
        }
        val defaultScene = ProjectSceneList.resolve(project.defaultScene, dir).canonicalFile
        found.entries.firstOrNull { it.value?.canonicalFile == defaultScene }?.let {
            throw OpFailure(
                "excludedScenes: '${it.key}' is the default scene, which every pack holds: " +
                    "choose another one with project.setDefaultScene first",
            )
        }
        return found.values.mapNotNull { it?.path }.toSet()
    }

    private fun list(files: List<File>, projectDir: File): String {
        val dir = projectDir.absoluteFile.normalize()
        return files.joinToString { it.absoluteFile.normalize().relativeTo(dir).invariantSeparatorsPath }
    }
}
