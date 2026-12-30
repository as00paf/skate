package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.RhiDevice
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

class ScenarioOffRenderThreadTest {
    @TempDir
    lateinit var dir: File

    private val worker = Executors.newSingleThreadExecutor()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterEach
    fun cleanup() {
        RhiContext.device = null
        session.close()
        worker.shutdown()
    }

    @Test
    fun ABreakingScene_OffTheRenderThread_NeverCallsTheEditorsDevice() {
        ok(ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Cli90")
            put("folder", dir.path)
            put("template", FeatureShowcaseTemplate.ID)
            put("copyEngineDefaults", false)
        }))
        val calls = CopyOnWriteArrayList<String>()
        RhiContext.device = editorDevice(calls)

        val result = ok(worker.submit(Callable {
            ScenarioOps.run.invoke(session, buildJsonObject {
                put("scenarios", "Scenarios/areas/destruction.scenario.json")
            })
        }).get())

        assertEquals(emptyList<String>(), calls, "each call would abort the JVM on the real device")
        assertEquals(1, result.data.jsonObject.getValue("passed").jsonPrimitive.int, "${result.data}")
    }

    private fun editorDevice(calls: MutableList<String>): RhiDevice = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(RhiDevice::class.java),
    ) { proxy, method, args ->
        when (method.name) {
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args?.get(0)
            "toString" -> "editor device"
            else -> {
                calls += "${method.name} on ${Thread.currentThread().name}"
                throw UnsupportedOperationException(method.name)
            }
        }
    } as RhiDevice

    private fun ok(result: OpResult): OpResult.Ok {
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }
}
