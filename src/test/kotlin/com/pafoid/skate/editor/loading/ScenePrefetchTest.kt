package com.pafoid.skate.editor.loading

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.addComponent
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** EDT-117: decoded assets reach the GPU over several frames, and a failed operation frees what is left. */
class ScenePrefetchTest {
    @TempDir
    lateinit var project: File

    private val codec = FakeAssetCodec()
    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val assets by lazy { AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true), codec) }
    private val executor = WorkerStepExecutor()
    private val runner = LoadingRunner(EventSystem(mockk(relaxed = true)), executor)

    @AfterEach
    fun tearDown() = executor.shutdown()

    /** [n] scenes, each with its own sky texture. */
    private fun scene(n: Int) = (0 until n).map { i ->
        Scene("S$i").apply { addComponent(EnvironmentComponent(skyTexture = Texture(filePath = "Assets/sky$i.png"))) }
    }

    @Test
    fun UploadStep_SpreadsUploadsOverFramesWithAZeroBudget() {
        val prefetch = ScenePrefetch({ assets }, frameBudgetNanos = 0)
        val scenes = scene(3)
        val op = LoadingOperation.Builder("t", "")
            .background("decode") { prefetch.decode(scenes, paths) }
            .uploadPrefetched(prefetch)
            .build()
        runner.run(op, onDone = { prefetch.discard() })

        val uploadFrames = mutableListOf<Int>()
        while (runner.isRunning && executor.frames < 100) {
            val before = codec.ops("uploadTexture").size
            executor.frame()
            if (codec.ops("uploadTexture").size > before) uploadFrames += executor.frames
        }

        assertEquals(3, codec.ops("uploadTexture").size)
        assertEquals(3, uploadFrames.distinct().size, "one upload per frame: $uploadFrames")
        assertEquals(setOf(WorkerStepExecutor.WORKER), codec.decodeThreads())
    }

    @Test
    fun FailedOperation_DiscardFreesTheDecodedAssets() {
        val prefetch = ScenePrefetch({ assets })
        val scenes = scene(2)
        var failed = false
        val op = LoadingOperation.Builder("t", "")
            .background("decode") { prefetch.decode(scenes, paths) }
            .main("open") { throw IllegalStateException("open failed") }
            .build()
        runner.run(op, onFailed = { prefetch.discard(); failed = true })
        executor.runAll()

        assertTrue(failed)
        assertEquals(2, codec.ops("discardTexture").size)
        assertEquals(0, assets.prefetchedCount)
    }
}
