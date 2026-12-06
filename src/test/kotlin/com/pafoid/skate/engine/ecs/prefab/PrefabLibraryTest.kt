package com.pafoid.skate.engine.ecs.prefab

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** ECS-28: prefab assets of the open project, found by id for the inspector's overrides list. */
class PrefabLibraryTest {
    private val serializer = Serializer()
    private val service = PrefabService(serializer)
    private val store = PrefabStore(serializer)

    private fun save(project: File, file: String, id: String, scale: Float = 1f): File {
        val source = GameObject("Crate").addComponent(Transform(scale = Vector3f(scale)))
        return File(ProjectLayout.typeDir(project, AssetFolder.PREFABS), file).also { store.save(service.createAsset(id, source), it) }
    }

    @Test
    fun PrefabLibrary_FindsAPrefabByIdAnywhereUnderAssets(@TempDir project: File) {
        save(project, "a.prefab", "crate")
        store.save(service.createAsset("lamp", GameObject("Lamp")), File(ProjectLayout.assetsDir(project), "Props/lamp.prefab"))
        val library = PrefabLibrary(serializer)

        assertEquals("crate", library.find(project, "crate")?.id)
        assertEquals("lamp", library.find(project, "lamp")?.id)
        assertNull(library.find(project, "missing"))
        assertNull(library.find(null, "crate"))
    }

    @Test
    fun PrefabLibrary_SeesAPrefabFileChangedOnDisk(@TempDir project: File) {
        val file = save(project, "a.prefab", "crate", scale = 1f)
        val library = PrefabLibrary(serializer)
        val before = checkNotNull(library.find(project, "crate"))

        save(project, "a.prefab", "crate", scale = 3f)
        file.setLastModified(file.lastModified() + 2_000)
        val after = library.find(project, "crate")!!

        assertEquals(false, before.template == after.template)
        assertEquals(3f, service.instantiate(after).components.filterIsInstance<Transform>().single().scale.x)
    }

    @Test
    fun PrefabLibrary_ReportsAnUnreadableFileAndKeepsTheOthers(@TempDir project: File) {
        save(project, "good.prefab", "crate")
        File(ProjectLayout.typeDir(project, AssetFolder.PREFABS), "bad.prefab").writeText("{ not json")
        val errors = mutableListOf<String>()
        val library = PrefabLibrary(serializer) { f, _ -> errors += f.name }

        assertNotNull(library.find(project, "crate"))
        assertEquals(listOf("bad.prefab"), errors)
    }
}
