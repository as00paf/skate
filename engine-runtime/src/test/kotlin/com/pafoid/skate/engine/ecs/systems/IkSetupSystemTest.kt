package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.removeComponent
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IkSetupSystemTest {
    private val chain = IkChainDef("Left hand", IkChainKind.LIMB, listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND), target = "Grip", rampSeconds = 0f)

    private fun character(name: String, setup: IkSetup) = GameObject(name)
        .addComponent(Transform())
        .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
        .addComponent(Animator())
        .addComponent(setup)

    private fun target(name: String, at: Vector3f) = GameObject(name).addComponent(Transform()).addComponent(IkTarget()).also {
        it.requireComponent<Transform>().worldMatrix.translation(at)
    }

    @Test
    fun TargetsAreFoundInTheCharacterFirst_ThenTheScene() {
        val scene = Scene("s")
        val setupA = IkSetup(mutableListOf(chain))
        val setupB = IkSetup(mutableListOf(chain))
        val a = character("A", setupA).also { it.addChild(target("Grip", Vector3f(1f, 1f, 0f))) }
        val b = character("B", setupB)
        scene.addChild(a); scene.addChild(b)
        scene.addChild(target("Grip", Vector3f(5f, 0f, 0f)))
        val system = IkSetupSystem().also { it.init(scene) }

        system.update(1f / 60f)
        assertTrue(a.requireComponent<Animator>().ik.twoBone.isEmpty(), "nothing while the scene is not playing")
        scene.isRunning = true
        system.update(1f / 60f)
        val ikA = a.requireComponent<Animator>().ik.twoBone.single()
        val ikB = b.requireComponent<Animator>().ik.twoBone.single()
        assertEquals(Vector3f(1f, 1f, 0f), ikA.target, "A reaches its own Grip")
        assertEquals(Vector3f(5f, 0f, 0f), ikB.target, "B has none: the scene's Grip")
        assertEquals(1f, ikA.weight)

        a.removeComponent(setupA)
        system.update(1f / 60f)
        assertTrue(a.requireComponent<Animator>().ik.twoBone.isEmpty(), "a removed setup takes its constraints with it")
    }

    private fun playing(vararg objects: GameObject): Pair<Scene, IkSetupSystem> {
        val scene = Scene("s").also { it.isRunning = true }
        objects.forEach(scene::addChild)
        return scene to IkSetupSystem().also { it.init(scene) }
    }

    private fun GameObject.ikTarget() = requireComponent<Animator>().ik.twoBone.single().target

    @Test
    fun ACachedTarget_IsNotSearchedForAgain() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val (_, system) = playing(a, target("Grip", Vector3f(5f, 0f, 0f)))

        system.update(1f / 60f)
        val searches = system.targetSearchCount
        assertTrue(searches > 0)
        repeat(200) { system.update(1f / 60f) }
        assertEquals(searches, system.targetSearchCount, "no scene search while the cached target stays valid")
        assertEquals(Vector3f(5f, 0f, 0f), a.ikTarget())
    }

    @Test
    fun ACachedTarget_FollowsItsTransform() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val grip = target("Grip", Vector3f(5f, 0f, 0f))
        val (_, system) = playing(a, grip)
        system.update(1f / 60f)

        grip.requireComponent<Transform>().worldMatrix.translation(2f, 3f, 0f)
        system.update(1f / 60f)
        assertEquals(Vector3f(2f, 3f, 0f), a.ikTarget())
    }

    @Test
    fun RenamingTheCachedTarget_ResolvesTheNextOne() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val first = target("Grip", Vector3f(5f, 0f, 0f))
        val (_, system) = playing(a, first, target("Grip", Vector3f(7f, 0f, 0f)))
        system.update(1f / 60f)
        assertEquals(Vector3f(5f, 0f, 0f), a.ikTarget())

        first.name = "Old grip"
        system.update(1f / 60f)
        assertEquals(Vector3f(7f, 0f, 0f), a.ikTarget(), "a rename does not bump the structure version, yet is seen")
    }

    @Test
    fun RemovingTheCachedTarget_ResolvesTheNextOne() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val first = target("Grip", Vector3f(5f, 0f, 0f))
        val (scene, system) = playing(a, first, target("Grip", Vector3f(7f, 0f, 0f)))
        system.update(1f / 60f)

        scene.removeChild(first)
        system.update(1f / 60f)
        assertEquals(Vector3f(7f, 0f, 0f), a.ikTarget())
    }

    @Test
    fun ATargetMovedIntoAnotherCharacter_IsNoLongerShared() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val b = character("B", IkSetup(mutableListOf(chain)))
        val grip = target("Grip", Vector3f(5f, 0f, 0f))
        val (_, system) = playing(a, b, grip)
        system.update(1f / 60f)
        assertEquals(Vector3f(5f, 0f, 0f), a.ikTarget())

        b.addChild(grip)
        system.update(1f / 60f)
        assertEquals(Vector3f(5f, 0f, 0f), b.ikTarget(), "B reaches its own Grip")
        assertEquals(0f, a.requireComponent<Animator>().ik.twoBone.single().weight, "A no longer reaches into B")
    }

    @Test
    fun AMissingTarget_IsRetriedSparingly_AndFoundAfterARename() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val later = target("Not yet", Vector3f(4f, 0f, 0f))
        val (_, system) = playing(a, later)
        system.update(1f / 60f)
        val searches = system.targetSearchCount

        repeat(IkSetupSystem.MISS_RETRY_FRAMES.toInt() - 1) { system.update(1f / 60f) }
        assertEquals(searches, system.targetSearchCount, "a miss is not searched for every frame")

        later.name = "Grip"
        repeat(IkSetupSystem.MISS_RETRY_FRAMES.toInt()) { system.update(1f / 60f) }
        assertEquals(Vector3f(4f, 0f, 0f), a.ikTarget(), "found within the retry interval")
    }

    @Test
    fun AStructureChange_ResolvesAgain() {
        val a = character("A", IkSetup(mutableListOf(chain)))
        val (_, system) = playing(a, target("Grip", Vector3f(5f, 0f, 0f)))
        system.update(1f / 60f)

        a.addChild(target("Grip", Vector3f(1f, 0f, 0f)))
        system.update(1f / 60f)
        assertEquals(Vector3f(1f, 0f, 0f), a.ikTarget(), "a new Grip in the character itself wins over the scene's")
    }

    private fun sled(name: String, rider: GameObject, grip: Vector3f) = GameObject(name).addComponent(Transform()).also {
        it.addChild(rider)
        val steer = GameObject("Steer").addComponent(Transform())
        steer.addChild(target("Grip", grip))
        it.addChild(steer)
    }

    @Test
    fun TwoCharactersOnTheirOwnSleds_EachReachTheirOwnTargetOfTheSameName() {
        val a = character("Rider", IkSetup(mutableListOf(chain)))
        val b = character("Rider", IkSetup(mutableListOf(chain)))
        val (_, system) = playing(sled("Sled A", a, Vector3f(1f, 0f, 0f)), sled("Sled B", b, Vector3f(9f, 0f, 0f)))

        system.update(1f / 60f)

        assertEquals(Vector3f(1f, 0f, 0f), a.ikTarget())
        assertEquals(Vector3f(9f, 0f, 0f), b.ikTarget())
    }

    @Test
    fun ACharacterMovedToAnotherSled_ReachesForThatSledsTarget() {
        val rider = character("Rider", IkSetup(mutableListOf(chain)))
        val other = sled("Sled B", GameObject("Empty"), Vector3f(9f, 0f, 0f))
        val (_, system) = playing(sled("Sled A", rider, Vector3f(1f, 0f, 0f)), other)
        system.update(1f / 60f)
        assertEquals(Vector3f(1f, 0f, 0f), rider.ikTarget())

        other.addChild(rider)
        system.update(1f / 60f)
        assertEquals(Vector3f(9f, 0f, 0f), rider.ikTarget())
    }
}
