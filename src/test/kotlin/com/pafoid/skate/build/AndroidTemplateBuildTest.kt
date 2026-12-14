package com.pafoid.skate.build

import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.engine.utils.GameJarLocator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The unsigned release player APK is the Android export's template. `:android:playerTemplate` writes it
 * beside the game jars, both distributions ship it in lib/, and the editor's export looks there.
 */
class AndroidTemplateBuildTest {

    private val root = File(System.getProperty("user.dir"))
    private val template = GameJarLocator.ANDROID_TEMPLATE_NAME

    @Test
    fun `the android module copies its release APK beside the game jars`() {
        val build = File(root, "android/build.gradle.kts").readText()
        assertTrue("tasks.register<PlayerTemplate>(\"playerTemplate\")" in build, "no playerTemplate task")
        assertTrue("""template.set(rootProject.layout.buildDirectory.file("libs/$template"))""" in build, "the template must land in the root build/libs")
        assertTrue("""androidComponents.selector().withBuildType("release")""" in build, "the template is the release build")
    }

    @Test
    fun `the editor and CLI distributions ship the template in lib`() {
        for (script in listOf("build.gradle.kts", "tools/cli/build.gradle.kts")) {
            val build = File(root, script).readText()
            assertTrue("libs/$template" in build, "$script must take build/libs/$template")
            assertTrue(Regex("""distributions\.named\("main"\)\s*\{\s*contents\s*\{\s*from\([^)]*\)+\s*\{\s*into\("lib"\)""").containsMatchIn(build),
                "$script must put the template in the distribution's lib/")
            assertTrue("""dependsOn(":android:playerTemplate")""" in build, "$script must build the template when :android is included")
        }
    }

    @Test
    fun `the build queue builds the template`() {
        val builder = File(root, "tools/herdr/builder.py").readText()
        assertTrue(""""template": ("apk", [":android:playerTemplate"])""" in builder, "build.sh android template")
    }

    @Test
    fun `the editor's export looks for the template in the root build libs`() {
        val search = ExportWizard.gameJarLocator { null }.locate(template)
        assertEquals(File(root, "build/libs").absoluteFile.normalize(), search.searched.first())
    }
}
