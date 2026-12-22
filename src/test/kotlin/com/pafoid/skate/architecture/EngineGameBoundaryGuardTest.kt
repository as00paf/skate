package com.pafoid.skate.architecture

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.modules.CodeCompileResult
import com.pafoid.skate.engine.scripting.modules.FORBIDDEN_MODULE_PACKAGES
import com.pafoid.skate.engine.scripting.modules.ModuleClasspath
import com.pafoid.skate.engine.scripting.modules.ProjectCodeCompiler
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

class EngineGameBoundaryGuardTest {

    @Test
    fun EngineSources_ReferenceNoEditorOrTemplatesPackage() {
        assertAllowlisted("engine code must not use the editor or the templates", NO_EDITOR_ALLOWED, editorOffenders())
    }

    @Test
    fun Sources_DeclareNoGamePackage() {
        assertAllowlisted("no source may be in package com.pafoid.skate.game",
            GAME_PACKAGE_ALLOWED, gamePackageOffenders())
    }

    @Test
    fun EnginePackages_ReferenceNoGamePackage() {
        assertAllowlisted("engine.* code must not use com.pafoid.skate.game", ENGINE_TO_GAME_ALLOWED, engineToGameOffenders())
    }

    @Test
    fun EngineSources_HoldNoSampleOrTemplateContent() {
        assertAllowlisted("the engine must not hold sample or template content (it belongs in the editor's templates)",
            SAMPLE_CONTENT_ALLOWED, sampleContentOffenders())
    }

    @Test
    fun Scan_SeesTheEngineAndTestSources() {
        val engine = engineKotlinFiles()
        assertTrue(engine.size > 500, "expected the engine sources, found ${engine.size} files")
        assertTrue(engine.any { it.startsWith("engine-runtime/") } && engine.any { it.startsWith("engine-desktop/") },
            "both engine modules are scanned")
        val all = sourceFiles()
        assertTrue(all.any { it.startsWith("src/test/") } && all.any { it.startsWith("src/main/") }, "main and test sources are scanned")
    }

    @Test
    fun EditorReferences_FindImportsAndQualifiedNames_NotCommentsOrStrings() {
        val source = """
            package com.pafoid.skate.engine.x

            import com.pafoid.skate.templates.SkateGameTemplate
            // com.pafoid.skate.editor.InAComment
            val label = "com.pafoid.skate.templates.InAString"
            val icon = com.pafoid.skate.editor.imgui.data.Icons.CUBE
            import com.pafoid.skate.editorial.NotTheEditor
            import com.pafoid.skate.templatesx.NotTheTemplates
        """.trimIndent()
        assertEquals(listOf(3, 6), matchingCodeLines(source, EDITOR_OR_TEMPLATES))
    }

    @Test
    fun GamePackage_MatchesTheGamePackageAndItsSubpackages_Only() {
        assertTrue(declaresGamePackage("package com.pafoid.skate.game\n"))
        assertTrue(declaresGamePackage("/* header */\npackage com.pafoid.skate.game.player\n\nclass A"))
        assertTrue(!declaresGamePackage("package com.pafoid.skate.gameplay\n"))
        assertTrue(!declaresGamePackage("package com.pafoid.skate.engine.gameplay.skate\n"))
        assertTrue(!declaresGamePackage("// package com.pafoid.skate.game\npackage com.pafoid.skate.engine\n"))
    }

    @Test
    fun GameReferences_FindTheGamePackage_NotGameplay() {
        val source = """
            import com.pafoid.skate.game.player.SkateFeature
            import com.pafoid.skate.engine.gameplay.SwimSystem
            // com.pafoid.skate.game.InAComment
            val x = com.pafoid.skate.game.prefabs.PrefabCatalog.FLOOR
        """.trimIndent()
        assertEquals(listOf(1, 4), matchingCodeLines(source, GAME))
    }

    @Test
    fun SampleContent_FindsShowcaseNamesAndSamplePaths_NotComments() {
        val source = """
            import com.pafoid.skate.game.samples.FeatureShowcase
            // the Feature Showcase uses this, see samples/showcase
            val clip = "engine:Animations/Showcase/Warp.skanim"
            val script = javaClass.getResource("/samples/x.kts")
            val project = File(root, "templates/skate")
            val fine = "examples/x"
            val forbidden = listOf("com/pafoid/skate/templates/")
        """.trimIndent()
        assertEquals(listOf(1, 3, 4, 5), matchingCodeOrStringLines(source, SAMPLE_CONTENT))
    }

    @Test
    fun SampleResources_FlagSampleAndTemplateFolders_AndShowcaseNames() {
        assertTrue(isSampleResource("samples/showcase/ShowcaseSeed.kts"))
        assertTrue(isSampleResource("templates/skate/Main.kts"))
        assertTrue(isSampleResource("scripts/ShowcasePicker.lua"))
        assertTrue(!isSampleResource("shaders/pbr.frag"))
        assertTrue(!isSampleResource("examples/x.kts"))
    }

    @Test
    fun ModuleClasspath_HoldsNoEditorTemplatesDesktopOrBackendClass() {
        val entries = ModuleClasspath.discover().map { it.absoluteFile }
        assertTrue(locationOf(Engine::class.java.name) in entries, "the engine is on the module classpath: $entries")

        val offending = entries.associateWith { forbiddenClassesIn(it).take(3) }.filterValues { it.isNotEmpty() }
        assertTrue(offending.isEmpty(), "Code/ classpath entries holding forbidden classes: $offending")
        val excluded = (BACKEND_CLASSES + DESKTOP_CLASS + EDITOR_CLASS).associateWith(::locationOf).filterValues { it in entries }
        assertTrue(excluded.isEmpty(), "Code/ classpath reaches the editor, the desktop module or a backend through: $excluded")
    }

    @Test
    fun ForbiddenClassScan_FindsTheEditorAndEveryBackend() {
        assertTrue(forbiddenClassesIn(locationOf(EDITOR_CLASS)).any { it.startsWith("com/pafoid/skate/editor/") })
        BACKEND_CLASSES.forEach { name ->
            val classFile = name.replace('.', '/') + ".class"
            assertTrue(classFile in forbiddenClassesIn(locationOf(name)), "the scan sees $name")
        }
        assertTrue(forbiddenClassesIn(locationOf(Engine::class.java.name)).isEmpty(), "the engine itself is clean")
    }

    @Test
    fun CodeModule_ImportingTheEditor_FailsToBuild(@TempDir project: File) {
        writeModule(project, "import com.pafoid.skate.editor.Editor", "val editor: Editor? = null")

        val errors = (moduleCompiler().compile(project) as? CodeCompileResult.Failure)?.errors

        assertTrue(errors != null && errors.any { it.path == FIXTURE_PATH && it.line == 3 && "editor" in it.message },
            "the editor import fails at line 3: $errors")
    }

    @Test
    fun CodeModule_ImportingTemplatesDesktopOrABackend_FailsToBuildOnEachImport(@TempDir project: File) {
        val imports = (listOf(TEMPLATES_CLASS, DESKTOP_CLASS) + BACKEND_CLASSES).map { "import $it" }
        writeModule(project, imports.joinToString("\n"), "")

        val errors = (moduleCompiler().compile(project) as? CodeCompileResult.Failure)?.errors.orEmpty()

        val failedLines = errors.filter { it.path == FIXTURE_PATH }.mapNotNull { it.line }.toSet()
        assertEquals((3 until 3 + imports.size).toSet(), failedLines, "every forbidden import fails: $errors")
    }

    @Test
    fun CodeModule_UsingTheEngineAndItsApiLibraries_Builds(@TempDir project: File) {
        writeModule(project, "import com.pafoid.skate.engine.core.Engine\nimport org.joml.Vector3f", "val up = Vector3f(0f, 1f, 0f)\n    val engine: Engine? = null")

        val result = moduleCompiler().compile(project, useCache = false)

        assertTrue(result is CodeCompileResult.Success, "the fixture without forbidden imports builds, so the failures above are the imports: $result")
    }

    @Test
    fun CodeModule_EditorLeakedOntoTheClasspath_IsRefusedByTheBytecodeCheck(@TempDir project: File) {
        writeModule(project, "import com.pafoid.skate.editor.Editor", "val type = Editor::class.java")
        val leaky = ProjectCodeCompiler(classpath = { ModuleClasspath.discover() + locationOf(EDITOR_CLASS) }, entryType = Script::class.java.name)

        val errors = (leaky.compile(project, useCache = false) as? CodeCompileResult.Failure)?.errors

        assertTrue(errors != null && errors.any { "uses com.pafoid.skate.editor" in it.message }, "the bytecode check refuses it: $errors")
    }

    private fun assertAllowlisted(rule: String, allowed: Set<String>, offenders: List<String>) {
        val added = offenders.filterNot { it in allowed }
        val fixed = allowed.filterNot { it in offenders }.sorted()
        assertTrue(added.isEmpty(), "$rule; new offenders:\n" + added.joinToString("\n"))
        assertTrue(fixed.isEmpty(), "$rule; these allowlist entries no longer offend, delete them:\n" + fixed.joinToString("\n"))
    }

    companion object {
        private val repo: File = MainSources.repo
        private val ENGINE_MODULES = SourceModules.engine
        private val MODULES = SourceModules.all

        private val EDITOR_OR_TEMPLATES = Regex("""\bcom\.pafoid\.skate\.(editor|templates)\b(?!\w)""")
        private val EDITOR_OR_TEMPLATES_NEEDLES = arrayOf("com.pafoid.skate.editor", "com.pafoid.skate.templates")
        private val GAME = Regex("""\bcom\.pafoid\.skate\.game\b(?!\w)""")
        private val GAME_PACKAGE = Regex("""^\s*package\s+com\.pafoid\.skate\.game(\.|\s|$)""", RegexOption.MULTILINE)
        private val SAMPLE_CONTENT = Regex("""Showcase|\bsamples/|(?<!com/pafoid/skate/)\btemplates/""")

        private fun rel(file: File): String = file.absoluteFile.relativeTo(repo).invariantSeparatorsPath

        private fun kotlinFilesUnder(dir: File): List<File> =
            SourceIndex.kotlinFiles(dir)

        fun engineKotlinFiles(): List<String> =
            ENGINE_MODULES.flatMap { kotlinFilesUnder(File(repo, "$it/src/main/kotlin")) }.map(::rel).sorted()

        fun sourceFiles(): List<String> = MODULES.flatMap { module ->
            File(repo, SourceModules.path(module, "src")).listFiles().orEmpty().filter { it.isDirectory }
                .flatMap { set -> listOf("kotlin", "java").flatMap { kotlinFilesUnder(File(set, it)) } }
        }.map(::rel).distinct().sorted()

        private fun withoutComments(text: String, comments: String = scanKotlinSource(text).comments): String {
            return String(CharArray(text.length) { i -> if (comments[i].isWhitespace()) text[i] else ' ' })
        }

        private fun linesMatching(text: String, pattern: Regex): List<Int> =
            text.lines().withIndex().filter { pattern.containsMatchIn(it.value) }.map { it.index + 1 }

        fun matchingCodeLines(source: String, pattern: Regex): List<Int> = linesMatching(scanKotlinSource(source).code, pattern)

        private fun codeOf(path: String): String = SourceIndex.code(File(repo, path))

        fun matchingCodeOrStringLines(source: String, pattern: Regex): List<Int> = linesMatching(withoutComments(source), pattern)

        fun declaresGamePackage(source: String): Boolean = GAME_PACKAGE.containsMatchIn(scanKotlinSource(source).code)

        fun isSampleResource(path: String): Boolean {
            val segments = path.split('/')
            return segments.dropLast(1).any { it == "samples" || it == "templates" } || "Showcase" in segments.last()
        }

        private fun codeMatches(path: String, pattern: Regex, vararg needles: String): Boolean =
            needles.any { it in SourceIndex.text(File(repo, path)) } && pattern.containsMatchIn(codeOf(path))

        fun editorOffenders(): List<String> =
            engineKotlinFiles().filter { codeMatches(it, EDITOR_OR_TEMPLATES, *EDITOR_OR_TEMPLATES_NEEDLES) }

        fun gamePackageOffenders(): List<String> =
            sourceFiles().filter { codeMatches(it, GAME_PACKAGE, "com.pafoid.skate.game") }

        fun engineToGameOffenders(): List<String> = engineKotlinFiles()
            .filter { "/com/pafoid/skate/engine/" in it }
            .filter { codeMatches(it, GAME, "com.pafoid.skate.game") }

        fun sampleContentOffenders(): List<String> {
            val code = engineKotlinFiles().filter { path ->
                val file = File(repo, path)
                val text = SourceIndex.text(file)
                listOf("Showcase", "samples/", "templates/").any { it in text } &&
                    linesMatching(withoutComments(text, SourceIndex.scan(file).comments), SAMPLE_CONTENT).isNotEmpty()
            }
            val resources = ENGINE_MODULES.flatMap { module ->
                val root = File(repo, "$module/src/main/resources")
                if (!root.isDirectory) emptyList()
                else root.walkTopDown().filter { it.isFile && isSampleResource(it.relativeTo(root).invariantSeparatorsPath) }
                    .map(::rel).toList()
            }
            return (code + resources).sorted()
        }

        private const val EDITOR_CLASS = "com.pafoid.skate.editor.Editor"
        private const val TEMPLATES_CLASS = "com.pafoid.skate.templates.AiKit"
        private const val DESKTOP_CLASS = "com.pafoid.skate.engine.core.DesktopPlatformHost"

        private val BACKEND_CLASSES = listOf(
            "org.lwjgl.glfw.GLFW",
            "com.jme3.bullet.PhysicsSpace",
            "com.github.stephengold.joltjni.PhysicsSystem",
            "imgui.ImGui",
            "org.luaj.vm2.LuaValue",
        )

        private const val FIXTURE_PATH = "Code/Game.kt"

        fun locationOf(className: String): File =
            File(Class.forName(className, false, EngineGameBoundaryGuardTest::class.java.classLoader).protectionDomain.codeSource.location.toURI()).absoluteFile

        fun forbiddenClassesIn(entry: File): List<String> {
            val classes = if (entry.isDirectory) {
                entry.walkTopDown().filter { it.isFile }.map { it.relativeTo(entry).invariantSeparatorsPath }.toList()
            } else {
                ZipFile(entry).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
            }
            return classes.filter { name -> name.endsWith(".class") && FORBIDDEN_MODULE_PACKAGES.any { name.startsWith(it) } }
        }

        fun writeModule(project: File, imports: String, body: String) {
            File(project, FIXTURE_PATH).apply { parentFile.mkdirs() }.writeText(
                "package game\n\n$imports\nimport com.pafoid.skate.engine.scripting.api.Script\n\nobject Game : Script {\n    $body\n}\n",
            )
        }

        fun moduleCompiler() = ProjectCodeCompiler(entryType = Script::class.java.name)

        val NO_EDITOR_ALLOWED: Set<String> = emptySet()

        val GAME_PACKAGE_ALLOWED: Set<String> = SourceModules.GAME_PACKAGE_ALLOWED

        val ENGINE_TO_GAME_ALLOWED: Set<String> = emptySet()

        val SAMPLE_CONTENT_ALLOWED: Set<String> = emptySet()
    }
}
