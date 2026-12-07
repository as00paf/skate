package com.pafoid.skate.engine.terrain

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.systems.TerrainSystem
import com.pafoid.skate.engine.ui.UIButtonComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** REN-66: TerrainSystem binds [TerrainComponent.rerollButton] to [TerrainComponent.reroll], like the fog cycle button. */
class TerrainRerollButtonTest {
    private fun scene(terrain: TerrainComponent, button: UIButtonComponent, buttonName: String = "Reroll") = Scene("S").also {
        it.addChild(GameObject("Hills").addComponent(terrain))
        it.addChild(GameObject(buttonName).addComponent(button))
    }

    @Test
    fun PressingTheBoundButton_RerollsTheTerrainSeed_AndRebuildsIt() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, rerollButton = "Reroll")
        val button = UIButtonComponent("showcase.reroll")
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene(terrain, button)) }
        system.update(0f)
        val before = terrain.runtime.key!!

        button.onClick!!.invoke()
        assertEquals(1, terrain.seedOffset)
        system.update(0f)

        assertEquals(1, system.rebuilt, "the new seed rebuilds the terrain")
        assertNotEquals(before, terrain.runtime.key)
        assertEquals(1, terrain.runtime.key!!.seedOffset)
        button.onClick!!.invoke()
        assertEquals(2, terrain.seedOffset, "every press is a new seed")
    }

    @Test
    fun TheClick_ActsOnTheTerrainInPlace_AfterTheComponentIsReplaced() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, rerollButton = "Reroll")
        val button = UIButtonComponent("showcase.reroll")
        val scene = scene(terrain, button)
        val system = TerrainSystem(debounceSeconds = 0f).apply { init(scene) }
        system.update(0f)

        val replacement = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, rerollButton = "Reroll")
        scene.findFirstByName("Hills")!!.addComponent(replacement)
        button.onClick!!.invoke()

        assertEquals(1, replacement.seedOffset)
        assertEquals(0, terrain.seedOffset)
    }

    @Test
    fun OtherButtons_AndButtonsWithTheirOwnClick_AreLeftAlone() {
        val terrain = TerrainComponent(sizeMetres = 64f, chunkQuads = 32, rerollButton = "Reroll")
        val other = UIButtonComponent("other")
        val own: () -> Unit = {}
        val taken = UIButtonComponent("taken").also { it.onClick = own }
        val scene = scene(terrain, other, buttonName = "Other").also { it.addChild(GameObject("Reroll").addComponent(taken)) }
        TerrainSystem(debounceSeconds = 0f).apply { init(scene) }.update(0f)

        assertEquals(null, other.onClick)
        assertSame(own, taken.onClick)
        assertEquals(0, terrain.seedOffset)
    }

    @Test
    fun RerollButton_IsAGameObjectReference_AndResetClearsIt() {
        assertTrue(TerrainComponent::class.java.getDeclaredField("rerollButton").isAnnotationPresent(GameObjectRef::class.java))
        val terrain = TerrainComponent(rerollButton = "Reroll").apply { reset() }
        assertEquals("", terrain.rerollButton)
    }
}
