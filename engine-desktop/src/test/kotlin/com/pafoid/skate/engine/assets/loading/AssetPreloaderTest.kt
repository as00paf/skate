package com.pafoid.skate.engine.assets.loading

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.loaders.TextureData
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.JobSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.ecs.systems.PrefabTemplates
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.CountDownLatch

class AssetPreloaderTest {
    @TempDir
    lateinit var project: File

    private val codec = FakeAssetCodec(fail = setOf("bad.png"))
    private val held = CountDownLatch(1)
    private var holdTextures = false
    private val serializer by lazy { Serializer(AssetPaths().apply { projectRoot = project }) }
    private val jobs = JobSystem()
    private val assets by lazy {
        val holding = object : AssetCodec by codec {
            override fun decodeTexture(path: String): TextureData {
                if (holdTextures) held.await()
                return codec.decodeTexture(path)
            }
        }
        AssetsManager(serializer, mockk<LoggerService>(relaxed = true), holding)
            .also { it.attachAsyncLoading(jobs, null) }
    }
    private val templates by lazy { PrefabTemplates(serializer, assets.paths::localPath) }
    private val errors = ArrayList<String>()
    private var scene = "Title"
    private val preloads by lazy {
        val planner = PreloadPlanner(assets, serializer, templates) { GameObject("engine") }
        AssetPreloader(assets, jobs, planner, { scene }, errors::add)
    }

    @AfterEach
    fun release() {
        held.countDown()
        jobs.destroy()
    }

    private fun file(rel: String, text: String = "x") {
        File(project, rel).apply { parentFile.mkdirs() }.writeText(text)
    }

    /** A prefab with a model and a material of one texture. */
    private fun prefab(name: String, texture: String = "$name.png"): String {
        file("Assets/$name.obj")
        file("Assets/$texture")
        val material = MaterialAsset(name = name, textures = mapOf("baseColor" to "Assets/$texture"))
        file("Assets/$name.skmat", material.toJson())
        val render = RenderComponent(`3dModel`("Assets/$name.obj"), materialPath = "Assets/$name.skmat")
        val go = GameObject(name).addComponent(render)
        val path = "Assets/$name.prefab"
        PrefabStore(serializer).save(PrefabService(serializer).createAsset(name, go), File(project, path))
        return path
    }

    private fun spawn(path: String): GameObject? = PrefabFileResolver(
        serializer,
        assets.paths::localPath,
        { it.getComponent<RenderComponent>()?.resolveModelFromPath(assets) },
        templates,
        { assets.prefetch(SceneAssetCollector.collectFrom(it, assets::readText)) },
    ).instantiate(path)

    private fun updateUntil(done: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!done()) {
            check(System.nanoTime() < end) { "nothing happened" }
            preloads.update()
            Thread.sleep(1)
        }
    }

    @Test
    fun Preload_DecodesOffTheMainThread_AndTheSpawnLoadsNothing() {
        val rider = prefab("rider")
        val seen = ArrayList<Float>()
        var ready = 0

        val preload = preloads.preload(listOf(rider))
        preload.onReady { ready++ }
        updateUntil { seen += preload.progress; preload.isReady }
        val loaded = codec.calls.toList()
        spawn(rider)

        assertFalse(Thread.currentThread().name in codec.decodeThreads())
        assertEquals(2, loaded.count { it.first.startsWith("decode") })
        assertEquals(loaded, codec.calls)
        assertEquals(seen.sorted(), seen)
        assertEquals(1f, preload.progress)
        assertEquals(1, ready)
    }

    @Test
    fun SpawningWhileItLoads_WaitsForIt_AndDecodesEachFileOnce() {
        holdTextures = true
        val rider = prefab("rider")
        val preload = preloads.preload(listOf(rider))
        updateUntil { codec.ops("decodeModel").isNotEmpty() }
        Thread { Thread.sleep(50); held.countDown() }.start()

        val render = spawn(rider)?.getComponent<RenderComponent>()

        assertEquals(File(project, "Assets/rider.png").absolutePath, render?.material?.baseColorTexture?.filePath)
        updateUntil { preload.isReady }
        assertEquals(1, codec.ops("decodeTexture").size)
        assertEquals(1, codec.ops("uploadTexture").size)
        assertEquals(1, codec.ops("decodeModel").size)
    }

    @Test
    fun WhatCannotBeLoaded_IsReported_AndTheRestLoads() {
        val broken = prefab("broken", texture = "bad.png")
        val preload = preloads.preload(listOf("Assets/missing.prefab", broken, prefab("rider")))

        updateUntil { preload.isReady }

        assertEquals(2, preload.failures.size, "${preload.failures}")
        assertTrue(preload.failures.any { "missing.prefab" in it } && preload.failures.any { "bad.png" in it })
        assertEquals(2, errors.size)
        assertEquals(2, codec.ops("buildModel").size)
    }

    @Test
    fun AnotherScene_CancelsWhatStillLoads() {
        holdTextures = true
        val preload = preloads.preload((1..30).map { prefab("rider$it") })
        updateUntil { preload.progress > 0f }

        scene = "Race"
        preloads.update()
        held.countDown()
        val next = preloads.preload(listOf(prefab("other")))
        updateUntil { next.isReady }

        assertTrue(preload.isCancelled)
        assertFalse(preload.isReady)
        assertTrue(codec.ops("decodeTexture").size < 30)
    }

    @Test
    fun APrefabEditedAfterItsFirstSpawn_SpawnsAsEdited() {
        val rider = prefab("rider")
        spawn(rider)
        prefab("skier")
        val edited = GameObject("Edited rider").addComponent(RenderComponent(`3dModel`("Assets/skier.obj")))
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("rider", edited), File(project, rider))

        val spawned = spawn(rider)

        assertEquals("Edited rider", spawned?.name)
        val model = spawned?.getComponent<RenderComponent>()?.model
        assertEquals(File(project, "Assets/skier.obj").absolutePath, model?.path)
    }
}
