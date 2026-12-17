package com.pafoid.skate.engine

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptInput
import com.pafoid.skate.engine.scripting.runtime.NoOpScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptPrimitives
import org.joml.Vector3f
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The engine side of `ctx.scene.spawn`: a real prefab file, an engine prefab id, a primitive's mesh. */
class EngineScriptSpawnTest {
    @TempDir
    lateinit var dir: File

    // Reference-only: the engine's model files are not on this module's test path, and no GL is needed.
    private val engine = Engine(referenceOnlyAssets = true)
    private val spawner = engine.scriptServices(NoOpScriptInput, NoOpScriptPhysics).spawner

    @Test
    fun ProjectPrefab_IsInstantiatedFromItsFile() {
        val template = GameObject("Snowball").addComponent(Transform(Vector3f(0f, 1f, 0f)))
            .also { it.addChild(GameObject("Trail").addComponent(Transform())) }
        val file = File(dir, "Snowball.prefab")
        PrefabStore(engine.serializer).save(PrefabService(engine.serializer).createAsset("snowball", template), file)

        val spawned = assertNotNull(spawner.prefab(file.absolutePath))

        assertEquals("Snowball", spawned.name)
        assertEquals("snowball", spawned.getComponent<PrefabInstance>()?.prefabId)
        assertEquals(listOf("Trail"), spawned.children.map { it.name })
        assertNull(spawner.prefab(File(dir, "Missing.prefab").absolutePath))
    }

    @Test
    fun EnginePrefabId_SpawnsTheLibrarysPrefab() {
        val crate = assertNotNull(spawner.prefab("crate"))

        assertEquals("Crate", crate.name)
        assertNotNull(crate.getComponent<RenderComponent>()?.model)
    }

    @Test
    fun Primitive_ItsModelGoesThroughTheAssetsManager() {
        val cube = assertNotNull(ScriptPrimitives.build("cube", "static"))
        assertEquals(EngineDefaults.Models.CUBE, cube.getComponent<RenderComponent>()?.model?.path)

        spawner.resolve(cube)

        val path = cube.getComponent<RenderComponent>()?.model?.path.orEmpty()
        val local = !EngineDefaults.isReference(path) && path.endsWith("cube.obj")
        assertTrue(local, "resolved to the local file, was $path")
    }
}
