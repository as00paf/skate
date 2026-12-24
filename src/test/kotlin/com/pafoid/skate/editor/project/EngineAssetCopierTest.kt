package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.utils.Hashing
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class EngineAssetCopierTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game").also { ProjectLayout.create(it) }
    private val assets get() = ProjectLayout.assetsDir(project)

    @Test
    fun Catalog_EverySourceExistsInTheRepo_AndLogicalPathsAreUnique() {
        val missing = EngineDefaults.CATALOG.filterNot { File("assets/" + EngineDefaults.logicalPath(it)).isFile }
        assertEquals(emptyList<String>(), missing, "catalog entries without a source in assets/")
        val logical = EngineDefaults.CATALOG.map { EngineDefaults.logicalPath(it).orFail().lowercase() }
        assertEquals(logical.size, logical.toSet().size, "two catalog entries share a logical path")
    }

    @Test
    fun Catalog_EveryRepoShaderIsBasicOrInternal() {
        val repo = File("assets/Shaders").listFiles { f -> f.extension == "glsl" }.orFail()
            .map { EngineDefaults.reference("Shaders/" + it.name) }
            .toSet()
        val basic = EngineDefaults.Shaders.BASIC.toSet()
        val internal = EngineDefaults.Shaders.INTERNAL.toSet()
        assertTrue((basic intersect internal).isEmpty())
        assertEquals(repo, basic + internal)
        assertTrue(EngineDefaults.Shaders.INTERNAL.none { it in EngineDefaults.CATALOG }, "internal shaders are never copied")
    }

    @Test
    fun CopyMode_CopiesEveryEntryWithItsEngineMeta() {
        val report = EngineAssetCopier().copyEngineDefaults(project, copyAll = true).getOrThrow()

        assertEquals(EngineDefaults.CATALOG.size, report.copied.size)
        for (ref in EngineDefaults.CATALOG) {
            val logical = EngineDefaults.logicalPath(ref).orFail()
            val copy = File(assets, logical)
            assertTrue(copy.isFile, "$logical copied")
            val meta = AssetMeta.read(copy).orFail()
            assertEquals(logical, meta.settings[EngineDefaults.META_SOURCE])
            assertEquals(Hashing.sha256(copy), meta.settings[EngineDefaults.META_SHA256])
        }
        assertFalse(File(assets, "EngineDefaults").exists())
    }

    /** A copier whose override lookup counts its calls; each call is one scan of the project's sidecars. */
    private class CountingCopier {
        var scans = 0
        private val scan = EngineAssetCopier.overridesScan(File(System.getProperty("user.dir")))
        val copier = EngineAssetCopier(overriddenIn = { projectDir, paths -> scans++; scan(projectDir, paths) })
    }

    @Test
    fun CopyMode_ScansTheProjectsSidecarsOncePerBatch() {
        val counting = CountingCopier()
        val report = counting.copier.copyEngineDefaults(project, copyAll = true).getOrThrow()

        assertEquals(EngineDefaults.CATALOG.size, report.copied.size)
        assertEquals(1, counting.scans, "one sidecar scan for ${report.copied.size} copies")

        counting.copier.copyEngineDefaults(project, copyAll = false).getOrThrow()
        assertEquals(2, counting.scans, "a second batch scans once more")
    }

    @Test
    fun Batch_SkipsDefaultsTheProjectAlreadyOverrides_WithOneScan() {
        EngineAssetCopier().copy(project, EngineDefaults.Models.CUBE).orFail()
        val counting = CountingCopier()

        val report = counting.copier.copyEngineDefaults(project, copyAll = true).getOrThrow()

        assertEquals(1, counting.scans)
        assertEquals(EngineDefaults.CATALOG.size - 1, report.copied.size)
        assertFalse(File(assets, "Models/cube (engine).obj").exists(), "the existing override is not copied again")
        val again = counting.copier.copyEngineDefaults(project, copyAll = true).getOrThrow()
        assertEquals(emptyList<File>(), again.copied, "everything is overridden now")
    }

    @Test
    fun ReferenceMode_CopiesOnlyTheBasicShadersAndTheSkaterConfigs() {
        val report = EngineAssetCopier().copyEngineDefaults(project, copyAll = false).getOrThrow()

        assertEquals(EngineDefaults.ALWAYS_COPIED.size, report.copied.size)
        assertEquals(EngineDefaults.Shaders.BASIC.size, report.copied.count { it.parentFile.name == "Shaders" })
        assertTrue(File(assets, "Data/skater.character.json").isFile)
        assertTrue(File(assets, "Animations/skater.controller.json").isFile)
        assertTrue(File(assets, "Fonts/VictorMono-Regular.ttf").isFile)
        assertTrue(File(assets, "Fonts/VictorMono-OFL.txt").isFile)
        assertFalse(File(assets, "Animations/idle_0.fbx").exists())
        assertFalse(File(assets, "Models/cube.obj").exists())
    }

    @Test
    fun NameClash_KeepsTheUsersFile_AndTheEngineCopyBecomesTheOverride() {
        val mine = File(assets, "Models/cube.obj").apply { parentFile.mkdirs(); writeText("my cube") }

        val copy = EngineAssetCopier().copy(project, EngineDefaults.Models.CUBE).orFail()

        assertEquals("cube (engine).obj", copy.name)
        assertEquals("my cube", mine.readText())
        assertEquals(copy.absoluteFile, EngineDefaultResolver { project }.resolve(EngineDefaults.Models.CUBE))
    }

    @Test
    fun AnExistingOverride_IsNotCopiedAgain() {
        EngineAssetCopier().copy(project, EngineDefaults.Models.CUBE).orFail()
        assertNull(EngineAssetCopier().copy(project, EngineDefaults.Models.CUBE))
        assertFalse(File(assets, "Models/cube (engine).obj").exists())
    }

    @Test
    fun MissingSource_IsAFailureListingIt() {
        val emptyEngine = File(dir, "engine").apply { mkdirs() }
        val result = EngineAssetCopier(emptyEngine).copyEngineDefaults(project, copyAll = true)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull().orFail().message.orFail().contains("Models/cube.obj"))
        assertTrue(File(assets, "Shaders/shader_3d_default.glsl").isFile)
        assertTrue(File(assets, "Textures/app_icon.png").isFile)
    }

    @Test
    fun UnchangedShaderCopies_FollowTheEngine_ModifiedOnesAreKept() {
        val engine = File(dir, "engine")
        val engineShaders = File(engine, "assets/Shaders").apply { mkdirs() }
        EngineDefaults.Shaders.BASIC.forEach { File(engineShaders, it.substringAfterLast('/')).writeText("// v1 $it") }
        File(engine, "assets/Fonts").apply { mkdirs() }.let { fonts -> EngineDefaults.Fonts.ALL.forEach { File(fonts, it.substringAfterLast('/')).writeText("font") } }
        val copier = EngineAssetCopier(engine)
        copier.copyEngineDefaults(project, copyAll = false).getOrThrow()
        val skydome = File(assets, "Shaders/skydome.glsl")
        val bloom = File(assets, "Shaders/post_bloom.glsl").apply { writeText("// my bloom") }

        File(engineShaders, "skydome.glsl").writeText("// v2 skydome")
        File(engineShaders, "post_bloom.glsl").writeText("// v2 bloom")
        val refreshed = copier.refreshUnchangedShaders(project)

        assertEquals(listOf(skydome.absoluteFile), refreshed.map { it.absoluteFile })
        assertEquals("// v2 skydome", skydome.readText())
        assertEquals(Hashing.sha256(skydome), AssetMeta.read(skydome).orFail().settings[EngineDefaults.META_SHA256])
        assertEquals("// my bloom", bloom.readText())
    }

    @Test
    fun CopyStatus_UnchangedModifiedAndUpdateAvailable() {
        val engine = File(dir, "engine")
        listOf("Models/cube.obj", "Models/sphere.obj", "Models/bank.obj", "Models/bench.obj").forEach {
            File(engine, "assets/$it").apply { parentFile.mkdirs(); writeText("v1 $it") }
        }
        val copier = EngineAssetCopier(engine)
        listOf(EngineDefaults.Models.CUBE, EngineDefaults.Models.SPHERE, EngineDefaults.Models.BANK, EngineDefaults.Models.BENCH)
            .forEach { copier.copy(project, it).orFail() }
        File(assets, "Models/sphere.obj").writeText("mine")
        File(engine, "assets/Models/bank.obj").writeText("v2")
        File(assets, "Models/bench.obj").writeText("mine")
        File(engine, "assets/Models/bench.obj").writeText("v2")

        val states = copier.copyStatuses(project).associate { it.reference to it.state }

        assertEquals(EngineAssetCopier.CopyState.UNCHANGED, states[EngineDefaults.Models.CUBE])
        assertEquals(EngineAssetCopier.CopyState.MODIFIED, states[EngineDefaults.Models.SPHERE])
        assertEquals(EngineAssetCopier.CopyState.UPDATE_AVAILABLE, states[EngineDefaults.Models.BANK])
        assertEquals(EngineAssetCopier.CopyState.MODIFIED_AND_UPDATED, states[EngineDefaults.Models.BENCH])
        assertEquals(4, states.size, "only copies are listed")
    }

    @Test
    fun LightingInclude_IsCopiedAndOverridable() {
        assertTrue("engine:Shaders/lighting.glsl" in EngineDefaults.Shaders.BASIC)
        EngineAssetCopier().copyEngineDefaults(project, copyAll = false).getOrThrow()
        val copy = File(assets, "Shaders/lighting.glsl")
        assertTrue(copy.isFile)
        assertEquals("Shaders/lighting.glsl", AssetMeta.read(copy).orFail().settings[EngineDefaults.META_SOURCE])

        val resolver = EngineDefaultResolver { project }
        assertEquals(File("assets/Shaders/lighting.glsl").absoluteFile, resolver.resolve("engine:Shaders/lighting.glsl"), "unchanged: the engine's")
        copy.appendText("\n// my lighting tweak\n")
        assertEquals(copy.absoluteFile, resolver.resolve("engine:Shaders/lighting.glsl"), "edited: the override")
    }
}
