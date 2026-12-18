package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.ComponentRef
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class PlayHistoryRebinderTest {
    private abstract class Step : Command {
        override fun execute() = Unit
        override fun undo() = Unit
        override fun getDisplayName() = "Step"
        override fun getTargetName(): String? = null
    }

    private class Holds(val target: GameObject, val scene: Scene) : Step()
    private class HoldsMany(val targets: List<GameObject>, val byComponent: Map<Component, GameObject>) : Step()
    private class HoldsRef(val ref: ComponentRef<PointLightComponent>) : Step()
    private class HoldsLambda(val read: () -> String) : Step()

    private fun scene(name: String = "Main"): Scene = Scene(name).apply {
        addChild(GameObject("Lamp").addComponent(PointLightComponent()).apply { addChild(GameObject("Bulb")) })
    }

    /** A restored copy: new objects with the same guids. */
    private fun copyOf(scene: Scene): Scene = Scene(scene.name).also { copy ->
        copy.guid = scene.guid
        fun copyChildren(from: GameObject, to: GameObject): Unit = from.children.forEach { child ->
            val made = GameObject(child.name).also { it.guid = child.guid }
            child.components.filterIsInstance<PointLightComponent>()
                .forEach { made.addComponent(PointLightComponent()) }
            to.addChild(made)
            copyChildren(child, made)
        }
        copyChildren(scene, copy)
    }

    private val main = scene()
    private val lamp = main.children.single()
    private val bulb = lamp.children.single()
    private val light = lamp.getComponent<PointLightComponent>()!!
    private val objects = PrePlayObjects(listOf(main))
    private val restored = copyOf(main)
    private val newLamp = restored.children.single()

    private fun rebinder(scenes: List<Scene?> = listOf(restored)) = PlayHistoryRebinder(objects.mapping(scenes))

    @Test
    fun PlayHistoryRebinder_PointsFieldsListsMapsAndRefsAtTheCopies() {
        val plain = Holds(lamp, main)
        val many = HoldsMany(listOf(lamp, bulb), mapOf(light to bulb))
        val ref = HoldsRef(ComponentRef(light))
        val history = UndoRedoManager.History(listOf(plain, many, ref), emptyList())

        val (kept, dropped) = rebinder().rebind(history)

        assertEquals(0, dropped)
        assertEquals(3, kept.undo.size)
        assertSame(newLamp, plain.target)
        assertSame(restored, plain.scene)
        assertEquals(listOf(newLamp, newLamp.children.single()), many.targets)
        val newLight = newLamp.getComponent<PointLightComponent>()!!
        assertSame(newLamp.children.single(), many.byComponent[newLight])
        assertSame(newLight, ref.ref.get())
    }

    @Test
    fun PlayHistoryRebinder_AnObjectDeletedBeforePlay_IsKeptAsIs() {
        val deleted = GameObject("Gone")
        val step = Holds(deleted, main)

        val (kept, _) = rebinder().rebind(UndoRedoManager.History(listOf(step), emptyList()))

        assertEquals(1, kept.undo.size)
        assertSame(deleted, step.target)
        assertSame(restored, step.scene)
    }

    @Test
    fun PlayHistoryRebinder_ALambdaHoldingAnObject_IsDroppedWithTheOlderSteps() {
        val older = Holds(lamp, main)
        val target = lamp
        val lambda = HoldsLambda { target.name }
        val newer = Holds(bulb, main)
        val redoNext = Holds(lamp, main)
        val redoAfterLambda = HoldsLambda { target.name }
        val redoLater = Holds(bulb, main)
        // Next redo is last: redoNext, then redoAfterLambda (lost), then redoLater.
        val history =
            UndoRedoManager.History(listOf(older, lambda, newer), listOf(redoLater, redoAfterLambda, redoNext))

        val (kept, dropped) = rebinder().rebind(history)

        if (lambda.read.javaClass.isHidden) {
            assertEquals(listOf<Command>(newer), kept.undo)
            assertEquals(listOf<Command>(redoNext), kept.redo)
            assertEquals(4, dropped)
        } else {
            // A lambda compiled to a plain class has a settable field: it follows the object like any other step.
            assertEquals(0, dropped)
            assertEquals("Lamp", lambda.read())
        }
        assertSame(newLamp.children.single(), newer.target)
    }

    @Test
    fun PlayHistoryRebinder_ASceneClosedDuringPlay_DropsItsSteps() {
        val other = scene("Other")
        val both = PrePlayObjects(listOf(main, other))
        val inMain = Holds(lamp, main)
        val inOther = Holds(other.children.single(), other)

        val (kept, dropped) = PlayHistoryRebinder(both.mapping(listOf(restored, null)))
            .rebind(UndoRedoManager.History(listOf(inOther, inMain), emptyList()))

        assertEquals(listOf<Command>(inMain), kept.undo)
        assertEquals(1, dropped)
    }
}
