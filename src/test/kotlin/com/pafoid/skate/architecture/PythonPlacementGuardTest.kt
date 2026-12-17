package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * GameEngine.md rule 16: Python lives only in the places the policy allows, and every generator under
 * `tools/scripts/` has a docstring that gives its purpose, a usage line and its dependencies.
 *
 * Allowed, at any depth below the folder unless noted: `src/main/resources/blender` and `src/main/resources/mocap`
 * (third-party tools the editor runs), `tools/herdr` and `.github/workflows` (herd and CI tooling), directly in
 * `tools/scripts` (asset generators), directly in `android/tools`, and in a module's `src/test/resources` folder that
 * holds a README (fixture generators).
 *
 * Dependencies: every import that is not the standard library (a third-party package or a sibling script) must be
 * named in the docstring (a module name or its package, such as `PIL` or `Pillow`). A script that imports
 * only the standard library already says what it needs.
 */
class PythonPlacementGuardTest {
    @Test
    fun PythonPlacement_OnlyInAllowedPlaces() {
        val files = pythonFiles()
        val misplaced = files.filterNot { isAllowedPythonPath(it) { dir -> hasReadme(File(dir)) } }
        assertEquals(emptyList<String>(), misplaced, "Python files outside the places GameEngine.md rule 16 allows")
    }

    @Test
    fun PythonPlacement_GeneratorsDocumentPurposeUsageAndDependencies() {
        val problems = pythonFiles().filter { generatorPath.matches(it) }.flatMap { path ->
            val file = File(path)
            val siblings = file.parentFile.listFiles { f -> f.extension == "py" }.orEmpty().map { it.nameWithoutExtension }.toSet()
            generatorDocstringProblems(file.name, SourceIndex.text(file), siblings).map { "$path: $it" }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun PythonPlacement_ListingIsLive() {
        // A broken listing (wrong working directory) would make both guards pass on nothing.
        val files = pythonFiles()
        assertTrue("tools/herdr/builder.py" in files, "the listing misses tools/herdr/builder.py: $files")
    }

    @Test
    fun PythonPlacement_RejectsStrayFiles() {
        val readmes = setOf(
            "src/test/resources/audio", "engine-runtime/src/test/resources/audio", "docs/src/test/resources/audio",
        )
        val allowed = { p: String -> isAllowedPythonPath(p) { it in readmes } }
        val good = listOf(
            "src/main/resources/blender/skate_export.py", "src/main/resources/mocap/mediapipe_extract.py",
            "tools/herdr/builder.py", ".github/workflows/shards/update_durations.py", "tools/scripts/metal_texture.py",
            "android/tools/make_vorbis_fixture.py", "src/test/resources/audio/make_mp3_fixtures.py",
            "engine-runtime/src/test/resources/audio/make_mp3_fixtures.py",
        )
        val bad = listOf(
            "stray.py", "assets/Textures/sources/generate_metal.py", "tools/module-split.py", "tools/scripts/sub/x.py",
            "src/main/kotlin/com/pafoid/skate/gen.py", "src/main/resources/scripts/x.py", "src/test/resources/fbx/x.py",
            "engine-runtime/src/main/resources/blender/x.py", "android/src/x.py",
            "engine-runtime/src/test/resources/fbx/x.py",
            "docs/src/test/resources/audio/x.py",
        )
        assertEquals(good, good.filter(allowed))
        assertEquals(emptyList<String>(), bad.filter(allowed))
    }

    @Test
    fun PythonPlacement_DocstringCheckNamesWhatIsMissing() {
        val complete = "#!/usr/bin/env python3\n\"\"\"Draws the steel texture for the demo.\n\nUsage: python3 tools/scripts/steel.py out.png   (needs Pillow)\n\"\"\"\nimport sys\nfrom PIL import Image\n"
        assertEquals(emptyList<String>(), generatorDocstringProblems("steel.py", complete, emptySet()))

        assertEquals(listOf("no module docstring"), generatorDocstringProblems("steel.py", "import sys\n", emptySet()))
        val noUsage = "\"\"\"Draws the steel texture for the demo, with Pillow.\"\"\"\nfrom PIL import Image\n"
        assertEquals(listOf("docstring has no usage line (`Usage:` or `python3 ... steel.py`)"), generatorDocstringProblems("steel.py", noUsage, emptySet()))
        val noPurpose = "\"\"\"\nUsage: python3 steel.py\n\"\"\"\n"
        assertTrue(generatorDocstringProblems("steel.py", noPurpose, emptySet()).any { "purpose" in it })
        val unnamedDep = "'''Draws the steel texture for the demo.\n\n    python3 steel.py out.png\n'''\nimport numpy as np\nimport json\n"
        assertEquals(listOf("docstring does not name dependency `numpy`"), generatorDocstringProblems("steel.py", unnamedDep, emptySet()))
        val sibling = "\"\"\"Builds the combat clips from the shared module.\n\n    python3 combat.py in.glb out.glb\n\"\"\"\nimport parkour\n"
        assertEquals(listOf("docstring does not name dependency `parkour`"), generatorDocstringProblems("combat.py", sibling, setOf("parkour", "combat")))
    }

    private fun pythonFiles(): List<String> = trackedFiles().filter { it.endsWith(".py") }

    private fun hasReadme(dir: File) = dir.listFiles().orEmpty().any { it.isFile && it.name.startsWith("README", ignoreCase = true) }

    /**
     * Every file in the checkout outside build output and hidden folders (except `.github`), committed or not, so a
     * stray file fails before it is committed. Not `git ls-files`: a herd worktree's `.git` names a WSL path that the
     * Windows git the tests run beside cannot open.
     */
    private fun trackedFiles(): List<String> {
        val root = File(".").canonicalFile
        return root.walkTopDown()
            .onEnter { it == root || (it.name !in skippedFolders && (!it.name.startsWith(".") || it.name == ".github")) }
            .filter { it.isFile }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .toList()
    }
}

private val skippedFolders = setOf("build", "out", "node_modules", "venv", "__pycache__", "graphify-out")

private val generatorPath = Regex("""tools/scripts/[^/]+\.py""")

internal fun isAllowedPythonPath(path: String, folderHasReadme: (String) -> Boolean): Boolean {
    val dir = path.substringBeforeLast('/', "")
    return path.startsWith("src/main/resources/blender/") || path.startsWith("src/main/resources/mocap/") ||
        path.startsWith("tools/herdr/") || path.startsWith(".github/workflows/") ||
        generatorPath.matches(path) || dir == "android/tools" ||
        (isTestResource(path) && folderHasReadme(dir))
}

private fun isTestResource(path: String) =
    SourceModules.all.any { path.startsWith(SourceModules.path(it, "src/test/resources/")) }

/** What a `tools/scripts` generator's docstring lacks: purpose, usage line, named dependencies. Empty when complete. */
internal fun generatorDocstringProblems(fileName: String, source: String, siblingModules: Set<String>): List<String> {
    val docstring = moduleDocstring(source) ?: return listOf("no module docstring")
    val problems = mutableListOf<String>()
    val purpose = docstring.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    if (purpose.startsWith("Usage", ignoreCase = true) || purpose.startsWith("python") || purpose.split(' ').size < 4) {
        problems += "docstring does not open with its purpose"
    }
    val usage = Regex("""(?im)^\s*usage:|python3?\s+(-\S+\s+)*\S*""" + Regex.escape(fileName))
    if (!usage.containsMatchIn(docstring)) problems += "docstring has no usage line (`Usage:` or `python3 ... $fileName`)"
    val own = fileName.removeSuffix(".py")
    for (module in importedModules(source)) {
        if (module == own || module in pythonStdlib) continue
        val names = listOf(module) + (distributionNames[module] ?: emptyList()) + if (module in siblingModules) listOf("$module.py") else emptyList()
        if (names.none { Regex("""(?i)\b${Regex.escape(it)}\b""").containsMatchIn(docstring) }) {
            problems += "docstring does not name dependency `$module`"
        }
    }
    return problems
}

private fun moduleDocstring(source: String): String? {
    val body = source.lines().dropWhile { it.isBlank() || it.trimStart().startsWith("#") }.joinToString("\n").trimStart()
    val prefix = Regex("""^[rRuU]?""").find(body)!!.value
    val rest = body.substring(prefix.length)
    val quote = listOf("\"\"\"", "'''").firstOrNull { rest.startsWith(it) } ?: return null
    val end = rest.indexOf(quote, quote.length)
    return if (end < 0) null else rest.substring(quote.length, end)
}

/** Top-level module names of every `import a.b, c` and `from a import b` line; relative imports are skipped. */
private fun importedModules(source: String): Set<String> = source.lines().flatMap { line ->
    val code = line.substringBefore('#').trim()
    when {
        code.startsWith("from ") -> listOfNotNull(code.removePrefix("from ").trim().substringBefore(' ').takeUnless { it.startsWith(".") })
        code.startsWith("import ") -> code.removePrefix("import ").split(',').map { it.trim().substringBefore(' ') }
        else -> emptyList()
    }
}.map { it.substringBefore('.') }.filter { it.isNotEmpty() }.toSet()

/** Package names a docstring may use for an import (`pip install` names). */
private val distributionNames = mapOf(
    "PIL" to listOf("Pillow"), "cv2" to listOf("OpenCV", "opencv-python"), "yaml" to listOf("PyYAML"),
    "skimage" to listOf("scikit-image"), "sklearn" to listOf("scikit-learn"), "bpy" to listOf("Blender"),
)

/** The Python 3 standard library modules a generator plausibly imports (subset of `sys.stdlib_module_names`). */
private val pythonStdlib = setOf(
    "__future__", "abc", "argparse", "array", "ast", "asyncio", "base64", "binascii", "bisect", "bz2", "calendar",
    "cmath", "codecs", "collections", "colorsys", "concurrent", "configparser", "contextlib", "copy", "csv", "ctypes",
    "dataclasses", "datetime", "decimal", "difflib", "enum", "errno", "fnmatch", "fractions", "functools", "gc",
    "getopt", "glob", "gzip", "hashlib", "heapq", "hmac", "html", "http", "importlib", "inspect", "io", "ipaddress",
    "itertools", "json", "logging", "lzma", "math", "mimetypes", "multiprocessing", "numbers", "operator", "os",
    "pathlib", "pickle", "platform", "pprint", "queue", "random", "re", "secrets", "select", "shlex", "shutil",
    "signal", "socket", "sqlite3", "stat", "statistics", "string", "struct", "subprocess", "sys", "tarfile",
    "tempfile", "textwrap", "threading", "time", "timeit", "traceback", "types", "typing", "unicodedata", "unittest",
    "urllib", "uuid", "warnings", "wave", "weakref", "xml", "zipfile", "zlib",
)
