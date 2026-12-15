package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The boundary between the engine and the editor, its templates and the samples. The engine is the `engine-runtime`
 * and `engine-desktop` modules: what exported games run.
 *
 * 1. Engine code uses no `com.pafoid.skate.editor` or `com.pafoid.skate.templates` class.
 * 2. No source file, main or test, in any module, declares package `com.pafoid.skate.game` (skate becomes an engine
 *    feature, the launcher becomes `engine.launcher`); until then, `engine.*` code uses no `game` class.
 * 3. The engine holds no sample or template content: no `Showcase` name and no `samples/` or `templates/` path in its
 *    code, and no such resource.
 *
 * Today's offenders are allowlisted per rule, by repo-relative path. The lists may only shrink: a new offender fails,
 * and so does an entry that no longer offends (delete it). Comments may name anything.
 */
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
            import com.pafoid.skate.game.player.SkateGameplay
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

    private fun assertAllowlisted(rule: String, allowed: Set<String>, offenders: List<String>) {
        val added = offenders.filterNot { it in allowed }
        val fixed = allowed.filterNot { it in offenders }.sorted()
        assertTrue(added.isEmpty(), "$rule; new offenders:\n" + added.joinToString("\n"))
        assertTrue(fixed.isEmpty(), "$rule; these allowlist entries no longer offend, delete them:\n" + fixed.joinToString("\n"))
    }

    companion object {
        private val repo: File = MainSources.repo
        private val ENGINE_MODULES = listOf("engine-runtime", "engine-desktop")
        private val MODULES = listOf(".", "engine-runtime", "engine-desktop", "android", "tools/cli", "tools/mcp")

        private val EDITOR_OR_TEMPLATES = Regex("""\bcom\.pafoid\.skate\.(editor|templates)\b(?!\w)""")
        private val GAME = Regex("""\bcom\.pafoid\.skate\.game\b(?!\w)""")
        private val GAME_PACKAGE = Regex("""^\s*package\s+com\.pafoid\.skate\.game(\.|\s|$)""", RegexOption.MULTILINE)
        private val SAMPLE_CONTENT = Regex("""Showcase|\bsamples/|\btemplates/""")

        /** Repo-relative path of [file], with `/` separators. */
        private fun rel(file: File): String = file.absoluteFile.relativeTo(repo).invariantSeparatorsPath

        private fun kotlinFilesUnder(dir: File): List<File> =
            if (!dir.isDirectory) emptyList() else dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

        /** Every Kotlin file of the engine modules' main sources, repo-relative. */
        fun engineKotlinFiles(): List<String> =
            ENGINE_MODULES.flatMap { kotlinFilesUnder(File(repo, "$it/src/main/kotlin")) }.map(::rel).sorted()

        /** Every Kotlin file of every module's source sets (main, test, testGpu, android test, ...), repo-relative. */
        fun sourceFiles(): List<String> = MODULES.flatMap { module ->
            File(repo, "$module/src").listFiles().orEmpty().filter { it.isDirectory }
                .flatMap { set -> listOf("kotlin", "java").flatMap { kotlinFilesUnder(File(set, it)) } }
        }.map(::rel).distinct().sorted()

        private fun read(path: String): String = File(repo, path).readText()

        /** [text] with its comments blanked: code and string literals stay, at their lines. */
        private fun withoutComments(text: String): String {
            val comments = scanKotlinSource(text).comments
            return String(CharArray(text.length) { i -> if (comments[i].isWhitespace()) text[i] else ' ' })
        }

        private fun linesMatching(text: String, pattern: Regex): List<Int> =
            text.lines().withIndex().filter { pattern.containsMatchIn(it.value) }.map { it.index + 1 }

        fun matchingCodeLines(source: String, pattern: Regex): List<Int> = linesMatching(scanKotlinSource(source).code, pattern)

        fun matchingCodeOrStringLines(source: String, pattern: Regex): List<Int> = linesMatching(withoutComments(source), pattern)

        fun declaresGamePackage(source: String): Boolean = GAME_PACKAGE.containsMatchIn(scanKotlinSource(source).code)

        fun isSampleResource(path: String): Boolean {
            val segments = path.split('/')
            return segments.dropLast(1).any { it == "samples" || it == "templates" } || "Showcase" in segments.last()
        }

        fun editorOffenders(): List<String> =
            engineKotlinFiles().filter { matchingCodeLines(read(it), EDITOR_OR_TEMPLATES).isNotEmpty() }

        fun gamePackageOffenders(): List<String> = sourceFiles().filter { declaresGamePackage(read(it)) }

        fun engineToGameOffenders(): List<String> = engineKotlinFiles()
            .filter { "/com/pafoid/skate/engine/" in it }
            .filter { matchingCodeLines(read(it), GAME).isNotEmpty() }

        fun sampleContentOffenders(): List<String> {
            val code = engineKotlinFiles().filter { matchingCodeOrStringLines(read(it), SAMPLE_CONTENT).isNotEmpty() }
            val resources = ENGINE_MODULES.flatMap { module ->
                val root = File(repo, "$module/src/main/resources")
                if (!root.isDirectory) emptyList()
                else root.walkTopDown().filter { it.isFile && isSampleResource(it.relativeTo(root).invariantSeparatorsPath) }
                    .map(::rel).toList()
            }
            return (code + resources).sorted()
        }

        /** Rule 1: empty, and it stays empty. */
        val NO_EDITOR_ALLOWED: Set<String> = emptySet()

        /** Rule 2: the `game` package, until skate moves into the engine. Main files are also exempt from [ModuleLayoutGuardTest]. */
        val GAME_PACKAGE_ALLOWED: Set<String> = setOf(
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameBin.kt",
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameGraphics.kt",
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameLoop.kt",
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameMain.kt",
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameStartup.kt",
            "engine-desktop/src/main/kotlin/com/pafoid/skate/game/GameView.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/ControlSchemes.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/ControlTuning.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/FlickRecognizer.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/SkateActions.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/SkateInputContext.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/SkateIntent.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/input/SkateTrickInput.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/items/SkateItems.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/net/SkaterPredictionModel.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/net/SkaterPredictionStep.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/Combo.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateBailCraterSystem.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateCharacter.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateControllerConfig.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateGameplay.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateLandingLook.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateStateComponent.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateStep.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSurfaceAudio.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSurfaceParticles.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSurfaceResponse.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSurfaceSystem.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateSystems.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/SkateTrickInputComponent.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/player/Tricks.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/Floor.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/MaterialType.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/PrefabCatalog.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/Skateboard.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/SkateboardShape.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/SkateparkShapes.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/prefabs/Skater.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/FeatureShowcase.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/MixamoParkourClips.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/MixamoSwimClips.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/ParkourClips.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/skateboard/PreferredStance.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/skateboard/SkateboardController.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/skateboard/Stance.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/ui/ControlHints.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/ui/GameUi.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/ui/SkateHudSystem.kt",
            "src/test/kotlin/com/pafoid/skate/game/ExportedGameModelsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameBinTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameFoliageMasksTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameGraphicsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameLoopTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameStartupTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameViewTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/GameVulkanStartGpuTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/ControlSchemesTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/ControlTuningTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/FakeActions.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/FlickRecognizerTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/MainSceneControlSchemesTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/MainSceneInputRig.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/SavedControlSchemeStartupTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/SchemeGestures.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/SkateInputContextTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/input/SkateTricksTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/items/SkaterAccessoriesTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/items/SkaterJacketTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/net/SkaterPredictionStepTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/BoardFlickTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/ComboTrackerTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/MainSceneFootIkPoseTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/MainScenePlayTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/MainSceneTrailsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/MountPoseTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/MountTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateAnimationFromDiskTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateAnimationParametersTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateAnimationPipelineTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateCharacterTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateComboBehaviorTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateLandingLookTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateSurfaceAudioTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateSurfaceParticlesTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateSurfaceResponseTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateTrickInputControlsPickerTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkateWaterBailTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterConfigOverrideTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterFootIkBoneLengthTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterFootIkTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterLocomotionPresetTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterRigs.kt",
            "src/test/kotlin/com/pafoid/skate/game/player/SkaterSwimMainSceneTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/GenerationWithoutAssetLoadsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/PrefabColliderBoundsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/PrefabGeometryTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/SkateboardModelTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/SkateboardSocketsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/SkateparkLayoutTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/SkateparkShapesTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/prefabs/SkaterSwimDefaultsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseAiTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCameraCycleTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCityGpuTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCityLayersTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCombatTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCratePickerTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseCreateAndPlayTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseDestructionTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseDrivingTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseExportedScriptsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseImportedModelTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseInputTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseIslandShelfTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseItemsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseJoltSmokeTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseMusicTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseOceanTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcasePlayTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcasePoolAudioTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseShelfGpuTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseSmokeTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseSwimTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseVehicleTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/FeatureShowcaseWalkerTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/MixamoClipBuild.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/MixamoParkourBuildTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/MixamoParkourClipsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/MixamoSwimBuildTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/MixamoSwimClipsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/ParkourClipsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/ShowcaseChartTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/ShowcaseClipsGoldenTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/samples/ShowcaseCoverageTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/ui/BreathMeterHudTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/ui/ControlHintsTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/ui/InteractionPromptHudTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/ui/PauseMenuParityTest.kt",
            "src/test/kotlin/com/pafoid/skate/game/ui/SkateHudSystemTest.kt",
        )

        /** Rule 2, engine side: until the prefab catalog and the Feature Showcase leave the `game` package. */
        val ENGINE_TO_GAME_ALLOWED: Set<String> = setOf(
            "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/assets/prefab/PrefabsGenerator.kt",
        )

        /** Rule 3: until the Feature Showcase moves to the editor's templates. */
        val SAMPLE_CONTENT_ALLOWED: Set<String> = setOf(
            "engine-runtime/src/main/kotlin/com/pafoid/skate/engine/assets/prefab/PrefabsGenerator.kt",
            "engine-runtime/src/main/kotlin/com/pafoid/skate/game/samples/FeatureShowcase.kt",
            "engine-runtime/src/main/resources/samples/showcase/ShowcaseInput.kts",
            "engine-runtime/src/main/resources/samples/showcase/ShowcasePicker.lua",
            "engine-runtime/src/main/resources/samples/showcase/ShowcaseSeed.kts",
            "engine-runtime/src/main/resources/samples/showcase/ShowcaseVehicle.kts",
        )
    }
}
