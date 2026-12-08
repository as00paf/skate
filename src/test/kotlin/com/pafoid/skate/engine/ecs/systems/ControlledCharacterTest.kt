package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.isControlledCharacter
import com.pafoid.skate.engine.events.InteractEvent
import com.pafoid.skate.engine.events.InteractionFocusChanged
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.InventoryScreenSystem
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-65: with two characters that have an inventory, B (equip screen) and F (interact) act only on the one under
 * control, not the first one found.
 */
class ControlledCharacterTest {
    private val events = EventSystem()
    private val items = ItemDatabase().apply { register(ItemDef("hat")) }

    private fun character(name: String, source: InputSource, x: Float) = GameObject(name)
        .addComponent(Transform(Vector3f(x, 0f, 0f))).addComponent(PlayerController())
        .addComponent(InputStateComponent(source = source)).addComponent(InventoryComponent(4))

    // The waiting one comes first, as the Items area's player came after other characters.
    private val waiting = character("Waiting", InputSource.NONE, 0f)
    private val driven = character("Driven", InputSource.LOCAL, 0.5f)
    private val hat = GameObject("Hat").addComponent(Transform(Vector3f(0.25f, 0f, 0.5f)))
        .addComponent(InteractableComponent(radius = 3f)).addComponent(PickupComponent("hat", 1))
    private val scene = Scene("s").also {
        it.isRunning = true
        listOf(waiting, driven, hat).forEach(it::addChild)
    }
    private val transforms = TransformSystem().also { it.init(scene) }
    private fun count(go: GameObject) = go.getComponent<InventoryComponent>()!!.inventory.count("hat")

    @Test
    fun OnlyTheLocalPlayer_IsControlled() {
        assertTrue(isControlledCharacter(driven))
        assertFalse(isControlledCharacter(waiting), "waiting for Take Control")
        assertFalse(isControlledCharacter(character("Net", InputSource.NETWORK, 0f)))
        assertTrue(isControlledCharacter(GameObject("Plain").addComponent(PlayerController())), "nothing else drives it")
        assertFalse(isControlledCharacter(GameObject("Npc").addComponent(InputStateComponent())), "no player")
    }

    @Test
    fun TheEquipScreen_OpensOnTheControlledCharacter() {
        val screen = InventoryScreenSystem(events, items).also { it.init(scene) }
        screen.open()
        assertSame(driven, screen.owner, "not the first character with an inventory")
        screen.close()

        // Take Control moves to the other character.
        driven.getComponent<InputStateComponent>()!!.source = InputSource.NONE
        waiting.getComponent<InputStateComponent>()!!.source = InputSource.LOCAL
        screen.open()
        assertSame(waiting, screen.owner)
        screen.close()

        waiting.getComponent<InputStateComponent>()!!.source = InputSource.NONE
        screen.open()
        assertNull(screen.owner, "nobody under control: nothing opens")
    }

    @Test
    fun F_InteractsOnlyForTheControlledCharacter() {
        InventorySystem(events, items).init(scene)
        val interacts = mutableListOf<InteractEvent>()
        val focus = mutableListOf<InteractionFocusChanged>()
        events.subscribe<InteractEvent> { interacts += it }
        events.subscribe<InteractionFocusChanged> { focus += it }
        // F is pressed for everyone: the action is global, the system decides who acts on it.
        val interaction = InteractionSystem(events, pressed = { true }, remove = {}).also { it.init(scene) }
        transforms.update(0f)

        interaction.update(0f)
        assertEquals(listOf(driven), interacts.map { it.interactor }, "both are in reach; only the driven one interacts")
        assertEquals(1, count(driven))
        assertEquals(0, count(waiting))
        assertNull(focus.single { it.interactor === waiting }.target, "no focus, so no prompt, for the waiting one")
        assertSame(hat, focus.single { it.interactor === driven }.target)
    }

    @Test
    fun GivingBackControl_ClearsTheFocus() {
        val focus = mutableListOf<InteractionFocusChanged>()
        events.subscribe<InteractionFocusChanged> { focus += it }
        val interaction = InteractionSystem(events).also { it.init(scene) }
        transforms.update(0f)
        interaction.update(0f)
        focus.clear()

        driven.getComponent<InputStateComponent>()!!.source = InputSource.NONE
        waiting.getComponent<InputStateComponent>()!!.source = InputSource.LOCAL
        interaction.update(0f)
        assertNull(focus.single { it.interactor === driven }.target, "its prompt goes away")
        assertSame(hat, focus.single { it.interactor === waiting }.target)
    }
}
