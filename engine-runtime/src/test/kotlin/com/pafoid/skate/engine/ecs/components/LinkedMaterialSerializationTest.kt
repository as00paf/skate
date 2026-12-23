package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class LinkedMaterialSerializationTest {
    private val serializer = Serializer()

    private fun saved(component: RenderComponent): RenderComponent =
        serializer.decode<GameObject>(serializer.encode(GameObject("Wall").addComponent(component))).requireComponent()

    private fun linked() =
        RenderComponent(material = Material(metallicFactor = 0.4f), castShadow = false, materialPath = "wall.skmat")

    @Test
    fun LinkedMaterial_IsSavedAsItsPathOnly() {
        val component = linked().apply { enabled = false; name = "Paint" }
        assertNull(component.resolveMaterialAsset({ "{}" }, { null }))

        val loaded = saved(component)

        assertNull(loaded.material)
        assertEquals("wall.skmat", loaded.materialPath)
        assertEquals(listOf(false, false, "Paint"), listOf(loaded.enabled, loaded.castShadow, loaded.name))
        assertNotNull(component.material, "saving leaves the scene as it is")
    }

    @Test
    fun LinkedMaterial_WhoseFileIsMissing_KeepsTheSceneCopy() {
        val component = linked()
        assertNotNull(component.resolveMaterialAsset({ null }, { null }))

        assertEquals(0.4f, saved(component).material?.metallicFactor)
    }

    @Test
    fun UnlinkedMaterial_IsSavedWithItsValues() {
        assertEquals(0.4f, saved(linked().apply { materialPath = null }).material?.metallicFactor)
    }
}
