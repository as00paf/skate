package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DefaultCubeFallbackTest {
    @TempDir
    lateinit var dir: File

    private fun manager(engineRoot: File): AssetsManager {
        val paths = AssetPaths().apply {
            projectRoot = File(dir, "project").apply { mkdirs() }
            engineDefaults = EngineDefaultResolver(engineRoot) { projectRoot }
        }
        return AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true))
    }

    @Test
    fun DefaultCube_LoadFailureThrowsInsteadOfRecursing() {
        val assets = manager(File(dir, "no-engine").apply { mkdirs() })
        assertThrows<RuntimeException> { assets.loadModel(EngineDefaults.Models.CUBE) }
        assertThrows<RuntimeException> { assets.loadModel("engine:Models/missing.obj") }
    }
}
