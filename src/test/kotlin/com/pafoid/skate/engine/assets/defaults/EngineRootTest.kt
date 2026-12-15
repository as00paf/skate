package com.pafoid.skate.engine.assets.defaults

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where the engine's `assets/` is found: an install home, a checkout, never a game's own `Assets/`. */
class EngineRootTest {
    private val tmp: File = Files.createTempDirectory("skate-engine-root").toFile()

    @AfterTest
    fun cleanup() {
        tmp.deleteRecursively()
    }

    private fun dir(path: String) = File(tmp, path).apply { mkdirs() }
    private fun file(path: String) = File(tmp, path).apply { parentFile.mkdirs(); writeText("x") }

    @Test
    fun Resolve_JarInAnInstallsLib_IsTheInstallHome() {
        dir("Skate/assets/Shaders")
        val jar = file("Skate/lib/engine-runtime.jar")

        assertEquals(File(tmp, "Skate"), EngineRoot.resolve(null, jar, dir("Game")))
    }

    /** The CLI run from a game's folder: the game's `Assets/` is not the engine's, the install wins. */
    @Test
    fun Resolve_FromAGameFolder_IgnoresTheGamesAssets() {
        dir("Skate/assets")
        val jar = file("Skate/lib/engine-runtime.jar")
        val game = dir("Game").also { File(it, "assets").mkdirs() }

        assertEquals(File(tmp, "Skate"), EngineRoot.resolve(null, jar, game))
    }

    @Test
    fun Resolve_ClassFolderInACheckout_IsTheRepositoryRoot() {
        dir("repo/assets")
        file("repo/${EngineRoot.REPO_MARKER}")
        val classes = dir("repo/engine-runtime/build/classes/kotlin/main")

        assertEquals(File(tmp, "repo"), EngineRoot.resolve(null, classes, dir("elsewhere")))
    }

    /** A folder named `assets` above the code is not enough: it must be an install home or a checkout. */
    @Test
    fun Resolve_AssetsWithoutLibOrMarker_FallsBackToTheWorkingDirectory() {
        dir("other/assets")
        val classes = dir("other/build/classes")
        val work = dir("work")

        assertEquals(work, EngineRoot.resolve(null, classes, work))
    }

    @Test
    fun Resolve_ACheckoutsOwnInstallDist_FindsTheCheckout() {
        dir("repo/assets")
        file("repo/${EngineRoot.REPO_MARKER}")
        val jar = file("repo/tools/cli/build/install/skate/lib/cli.jar")

        assertEquals(File(tmp, "repo"), EngineRoot.resolve(null, jar, dir("Game")))
    }

    @Test
    fun Resolve_TheProperty_WinsOverTheSearch() {
        dir("Skate/assets")
        val jar = file("Skate/lib/engine-runtime.jar")
        val configured = dir("custom")

        assertEquals(configured.absoluteFile, EngineRoot.resolve(configured.path, jar, dir("Game")))
        assertEquals(File(tmp, "Skate"), EngineRoot.resolve(" ", jar, dir("Game")))
    }

    @Test
    fun Resolve_NoCodeSource_IsTheWorkingDirectory() {
        val work = dir("work")

        assertEquals(work, EngineRoot.resolve(null, null, work))
    }

    /** The tests run from the checkout's class folders: the engine root is the checkout. */
    @Test
    fun Dir_InTheTests_IsTheCheckout() {
        assertEquals(File(System.getProperty("user.dir")).canonicalFile, EngineRoot.dir.canonicalFile)
    }
}
