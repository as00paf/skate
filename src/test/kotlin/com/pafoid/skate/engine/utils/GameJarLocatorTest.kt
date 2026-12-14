package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GameJarLocatorTest {
    @TempDir
    lateinit var dir: File

    private fun jar(path: String, ageMs: Long = 0) = File(dir, path).also {
        it.parentFile.mkdirs(); it.writeText("jar")
        if (ageMs > 0) it.setLastModified(System.currentTimeMillis() - ageMs)
    }

    private fun locator(codeSource: File?, configured: String? = null, property: String? = null, built: Long? = null) =
        GameJarLocator(codeSource, { configured }, { property }, { built })

    @Test
    fun Locate_DevRunUsesTheRepoBuildLibsFromTheClassesFolder() {
        val classes = File(dir, "repo/build/classes/kotlin/main").also { it.mkdirs() }
        val expected = jar("repo/build/libs/skate-game.jar")
        val search = locator(classes).locate()
        assertEquals(expected.absoluteFile, search.jar?.absoluteFile)
        assertEquals(File(dir, "repo/build/libs").absoluteFile.normalize(), search.searched.first())
    }

    @Test
    fun Locate_InstalledEditorUsesTheFolderOfItsJar() {
        val editorJar = jar("install/skate.jar")
        val expected = jar("install/skate-game.jar")
        assertEquals(expected.absoluteFile, locator(editorJar).locate().jar?.absoluteFile)
    }

    @Test
    fun Locate_OrderIsEditorLocationThenSettingsThenSystemProperty() {
        val editorJar = jar("install/skate.jar")
        val beside = jar("install/skate-game.jar")
        val configured = jar("configured/my-game.jar")
        val property = jar("property/other-game.jar")

        val all = locator(editorJar, configured.path, File(dir, "property").path)
        assertEquals(beside.absoluteFile, all.locate().jar?.absoluteFile)
        assertEquals(
            listOf(File(dir, "install"), configured, File(dir, "property")).map { it.absoluteFile.normalize() },
            all.locate().searched,
        )

        beside.delete()
        assertEquals(configured.absoluteFile, all.locate().jar?.absoluteFile, "settings next")
        configured.delete()
        assertEquals(property.absoluteFile, all.locate().jar?.absoluteFile, "then -Dskate.gameJar")
        property.delete()
        assertNull(all.locate().jar)
    }

    @Test
    fun Locate_IgnoresTheWorkingDirectory() {
        // The old lookup scanned <working dir>/build/libs: a stray jar there must not be picked any more.
        val cwdLibs = File(System.getProperty("user.dir"), "build/libs").also { it.mkdirs() }
        val decoy = File(cwdLibs, "ast11-decoy-${System.nanoTime()}-game.jar")
        try {
            decoy.writeText("stale")
            val search = locator(jar("install/skate.jar")).locate()
            assertNull(search.jar)
            assertTrue(search.searched.none { it == cwdLibs.absoluteFile.normalize() }, search.searched.toString())
        } finally {
            decoy.delete()
        }
    }

    @Test
    fun Locate_InAFolderPrefersSkateGameJarElseTheNewestGameJar() {
        jar("libs/old-game.jar", ageMs = 60_000)
        val newest = jar("libs/new-game.jar")
        jar("libs/skate.jar")
        assertEquals(newest.absoluteFile, GameJarLocator.jarIn(File(dir, "libs"))?.absoluteFile)
        val preferred = jar("libs/skate-game.jar", ageMs = 120_000)
        assertEquals(preferred.absoluteFile, GameJarLocator.jarIn(File(dir, "libs"))?.absoluteFile)
        assertNull(GameJarLocator.jarIn(File(dir, "libs/readme.txt").also { it.writeText("x") }))
    }

    @Test
    fun Locate_FlagsAJarOlderThanTheEditorBuild() {
        val editorJar = jar("install/skate.jar")
        jar("install/skate-game.jar", ageMs = 3_600_000)
        assertTrue(locator(editorJar, built = System.currentTimeMillis()).locate().stale)
        assertFalse(locator(editorJar, built = System.currentTimeMillis() - 7_200_000).locate().stale)
        assertFalse(locator(editorJar, built = null).locate().stale, "unknown build time never warns")
    }

    private fun splitRepo(): File = File(dir, "repo").also {
        it.mkdirs(); File(it, "settings.gradle").writeText("include(':engine-runtime')")
    }

    private fun classFile(path: String, time: Long) = File(dir, path).also {
        it.parentFile.mkdirs(); it.writeText("class"); it.setLastModified(time)
    }

    @Test
    fun Locate_DevRunFromAModuleClassFolderUsesTheRootBuildLibs() {
        splitRepo()
        val engineClasses = File(dir, "repo/engine-runtime/build/classes/kotlin/main").also { it.mkdirs() }
        val editorClasses = File(dir, "repo/build/classes/kotlin/main").also { it.mkdirs() }
        jar("repo/engine-runtime/build/libs/engine-runtime-game.jar")
        val expected = jar("repo/build/libs/skate-game.jar")
        val rootLibs = File(dir, "repo/build/libs").absoluteFile.normalize()

        for (classes in listOf(engineClasses, editorClasses)) {
            val search = locator(classes).locate()
            assertEquals(expected.absoluteFile, search.jar?.absoluteFile, classes.path)
            assertEquals(rootLibs, search.searched.first(), classes.path)
        }
    }

    @Test
    fun Locate_DevRunFromAModuleJarUsesTheRootBuildLibs() {
        splitRepo()
        val engineJar = jar("repo/engine-runtime/build/libs/engine-runtime.jar")
        val expected = jar("repo/build/libs/skate-game.jar")
        val search = locator(engineJar).locate()
        assertEquals(expected.absoluteFile, search.jar?.absoluteFile)
        assertEquals(File(dir, "repo/build/libs").absoluteFile.normalize(), search.searched.first())
    }

    @Test
    fun Locate_DistributionInsideTheRepoUsesItsOwnLibFolder() {
        splitRepo()
        val engineJar = jar("repo/tools/cli/build/install/skate/lib/engine-runtime.jar")
        val template = jar("repo/tools/cli/build/install/skate/lib/${GameJarLocator.ANDROID_TEMPLATE_NAME}")
        jar("repo/build/libs/${GameJarLocator.ANDROID_TEMPLATE_NAME}")
        assertEquals(template.absoluteFile, locator(engineJar).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).jar?.absoluteFile)
    }

    @Test
    fun Locate_FindsTheAndroidTemplateBesideTheGameJars() {
        val classes = File(dir, "repo/build/classes/kotlin/main").also { it.mkdirs() }
        jar("repo/build/libs/skate-game.jar")
        assertNull(locator(classes).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).jar, "no template until :android:playerTemplate ran")
        val apk = jar("repo/build/libs/${GameJarLocator.ANDROID_TEMPLATE_NAME}")
        assertEquals(apk.absoluteFile, locator(classes).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).jar?.absoluteFile)
        assertEquals(File(dir, "repo/build/libs/skate-game.jar").absoluteFile, locator(classes).locate().jar?.absoluteFile,
            "the template is never taken for the game jar")

        val installed = jar("install/lib/skate.jar")
        val installedApk = jar("install/lib/${GameJarLocator.ANDROID_TEMPLATE_NAME}")
        assertEquals(installedApk.absoluteFile, locator(installed).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).jar?.absoluteFile)

        val configured = jar("custom/my-game.jar")
        val configuredApk = jar("custom/${GameJarLocator.ANDROID_TEMPLATE_NAME}")
        assertEquals(configuredApk.absoluteFile, locator(null, configured.path).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).jar?.absoluteFile,
            "beside a configured game jar")
        assertTrue(locator(classes, built = System.currentTimeMillis() + 60_000).locate(GameJarLocator.ANDROID_TEMPLATE_NAME).stale,
            "a template older than the editor build is stale")
    }

    @Test
    fun BuildTime_DevRunIsTheNewestMainClassAcrossModules() {
        splitRepo()
        val now = System.currentTimeMillis()
        val older = now - 3_600_000
        val engineClasses = File(dir, "repo/engine-runtime/build/classes/kotlin/main")
        classFile("repo/build/classes/kotlin/main/com/Editor.class", older)
        val newestMain = classFile("repo/engine-runtime/build/classes/kotlin/main/com/Engine.class", now - 60_000)
        classFile("repo/engine-desktop/build/classes/java/main/com/Desktop.class", older)
        // Test classes compiled after the game jar do not make it stale.
        classFile("repo/build/classes/kotlin/test/com/EditorTest.class", now)

        val editorClasses = File(dir, "repo/build/classes/kotlin/main")
        assertEquals(newestMain.lastModified(), GameJarLocator.buildTimeOf(editorClasses), "from the editor's class folder")
        assertEquals(newestMain.lastModified(), GameJarLocator.buildTimeOf(engineClasses), "from a module's class folder")
    }

    @Test
    fun BuildTime_InstalledJarIsItsOwnTime() {
        val editorJar = jar("install/skate.jar", ageMs = 60_000)
        assertEquals(editorJar.lastModified(), GameJarLocator.buildTimeOf(editorJar))
    }

    @Test
    fun BesideEditor_ClassesFolderOutsideABuildFolderUsesItsLibs() {
        val classes = File(dir, "out/classes").also { it.mkdirs() }
        assertEquals(File(classes, "libs").absoluteFile, GameJarLocator.besideEditor(classes).absoluteFile)
    }

    @Test
    fun Export_MissingJarNamesEverySearchedPlace() {
        val scene = File(dir, "Game/Scenes/Main.scene").also { it.parentFile.mkdirs(); it.writeText("{}") }
        val projectFile = File(dir, "Game/Game.skateproject").also { it.writeText("{}") }
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
        val search = locator(jar("install/skate.jar"), configured = File(dir, "nowhere").path)::locate

        val result = ProjectExporter(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), launcherBuilder = TestLaunchers.fakeExe(), gameJarSearch = search).export(project)

        assertEquals(ExportFailure.GAME_JAR_MISSING, result.failure)
        assertEquals(ExportDetail.GAME_JAR_NOT_BUILT, result.detail)
        val named = result.detailArgs.single()
        assertTrue(File(dir, "install").absolutePath in named && File(dir, "nowhere").absolutePath in named, named)
    }
}
