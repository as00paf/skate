package com.pafoid.skate.cli

import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.engine.utils.GameJarLocator
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidTemplateLocationTest {

    private val rootLibs = File(System.getProperty("user.dir"), "build/libs").absoluteFile.normalize()

    @Test
    fun `project export looks for the template in the root build libs`() {
        val search = ExportWizard.gameJarLocator { null }.locate(GameJarLocator.ANDROID_TEMPLATE_NAME)
        assertEquals(rootLibs, search.searched.first())
    }

    @Test
    fun `the engine's default search looks there too`() {
        val search = GameJarLocator(systemProperty = { null }).locate(GameJarLocator.ANDROID_TEMPLATE_NAME)
        assertEquals(rootLibs, search.searched.first())
    }
}
