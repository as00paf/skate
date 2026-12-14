package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.SceneManager
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import io.mockk.every
import io.mockk.mockk
import java.io.File

/**
 * One Feature Showcase project per test JVM, created once and kept read-only: a test that changes the
 * project works on its own copy ([copyTo]). Creating the showcase builds every sample scene; copying it is a fraction
 * of that.
 */
object SharedShowcaseProject {
    const val NAME = "Showcase"

    private val source: File by lazy { create() }

    /** Copies the project into [folder] (which must not exist) and returns the copy's project file. */
    @Synchronized
    fun copyTo(folder: File): File {
        check(!folder.exists()) { "$folder exists" }
        source.copyRecursively(folder) // copies are writable: copyRecursively does not keep the read-only flag
        return File(folder, "$NAME.skateproject")
    }

    private fun create(): File {
        val parent = kotlin.io.path.createTempDirectory("skate-shared-showcase").toFile()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val serializer = Serializer()
        val events = EventSystem(logger)
        val skeleton = Skeleton(Bone(0, "root"), 1)
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } answers {
                `3dModel`(firstArg(), skeleton = skeleton.takeUnless { firstArg<String>().endsWith("cube.obj") })
            }
            every { it.loadAnimationSync(any()) } answers { Animation("clip", emptyList(), 1f, firstArg()) }
            every { it.getTexture(any()) } answers { Texture(filePath = firstArg()) }
        }
        val engine = mockk<Engine>(relaxed = true).also {
            every { it.eventSystem } returns events
            every { it.sceneManager } returns SceneManager(assets, events, serializer, mockk(relaxed = true), logger)
            every { it.serializer } returns serializer
            every { it.assetsManager } returns assets
            every { it.logger } returns logger
        }
        every { engine.prefabsGenerator } returns PrefabsGenerator(engine)
        // Its own copier: read-only links into SharedEngineDefaults would make that cache read-only. Reference mode
        // keeps the per-test copy small; the copied defaults are ProjectManagerCreateTest's.
        val projects = ProjectManager(engine)
        projects.createProject(NAME, parent, NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)).getOrThrow()
        projects.closeProject()
        val dir = File(parent, NAME)
        dir.walk().filter { it.isFile }.forEach { it.setReadOnly() }
        Runtime.getRuntime().addShutdownHook(Thread {
            runCatching {
                parent.walk().forEach { it.setWritable(true) }
                parent.deleteRecursively()
            }
        })
        return dir
    }
}
