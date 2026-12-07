package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.editor.ToggleIkDebugCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-31: "Create target here" adds a selected child target at the end bone and points the chain at it; undo reverts both. */
class CreateIkTargetCommandTest {
    private val setup = IkSetup(IkPreset.HUMANOID_WALKER.chains.toMutableList())
    private val hero = GameObject("Hero").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
        .addComponent(Animator()).addComponent(setup)
    private val scene = Scene("s").apply { addChild(hero) }
    private val objects = GameObjectManager().also { it.init(scene) }

    @Test
    fun Command_AddsASelectedTargetAtTheFoot_AndUndoRestores() {
        val command = CreateIkTargetCommand(setup, "Left foot", objects)
        assertFalse(command.isNoOp)
        command.execute()
        val target = command.target!!
        assertSame(hero, target.parent)
        assertEquals("Left foot target", target.name)
        assertEquals("Left foot", target.getComponent<IkTarget>()!!.label)
        assertEquals(0.05f, target.getComponent<Transform>()!!.translation.y, 1e-5f)
        assertEquals("Left foot target", setup.chains[0].target)
        assertSame(target, scene.selectedGameObject)

        command.undo()
        assertTrue(target !in hero.children)
        assertEquals(IkPreset.HUMANOID_WALKER.chains[0], setup.chains[0])
        assertTrue(target !in scene.selectedGameObjects)
    }

    @Test
    fun Command_NamesASecondTargetApart_AndUnknownChainsAreNoOps() {
        CreateIkTargetCommand(setup, "Left foot", objects).execute()
        val second = CreateIkTargetCommand(setup, "Left foot", objects)
        assertEquals("Left foot target 2", second.target!!.name)
        assertTrue(CreateIkTargetCommand(setup, "Tail", objects).isNoOp)
        assertNull(CreateIkTargetCommand(setup, "Tail", objects).target)
    }

    @Test
    fun ToggleIkDebug_FlipsTheAnimationSystemsDebugLines() {
        val animation = AnimationSystem()
        val systems = SystemManager().apply { addSystem(animation) }
        ToggleIkDebugCommand(systems).execute()
        assertTrue(animation.drawIkDebug)
        ToggleIkDebugCommand(systems).undo()
        assertFalse(animation.drawIkDebug)
    }
}
