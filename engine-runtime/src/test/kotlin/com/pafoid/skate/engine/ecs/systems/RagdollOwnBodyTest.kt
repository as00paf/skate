package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.math.abs
import kotlin.math.hypot

/** A character on a floor with ragdoll bones inside and beside its capsule. */
class RagdollOwnBodyTest {
    private var backend: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        backend?.destroy()
    }

    /** Hips [x] m beside the feet and 1 m up, with one arm further out. */
    private fun skeleton(x: Float): Skeleton {
        val hips = bone(0, "mixamorig:Hips", Vector3f(x, 1f, 0f), Vector3f(x, 1f, 0f))
        val arm = bone(1, "mixamorig:LeftArm", Vector3f(0.2f, 0.4f, 0f), Vector3f(x + 0.2f, 1.4f, 0f))
        hips.children += arm
        arm.children += bone(2, "mixamorig:LeftForeArm", Vector3f(0.25f, 0f, 0f), Vector3f(x + 0.45f, 1.4f, 0f))
        return Skeleton(hips, 3)
    }

    private fun bone(index: Int, name: String, local: Vector3f, model: Vector3f) =
        Bone(index, name, localTransform = Matrix4f().translation(local))
            .also { it.inverseBindMatrix.translation(model).invert() }

    private fun character(name: String, x: Float) = GameObject(name).addComponent(Transform(Vector3f(x, 0.02f, 0f)))
        .addComponent(CharacterBody3D())

    private fun GameObject.withRagdoll(x: Float = AHEAD) =
        addComponent(SkeletonComponent(SkeletonPose(skeleton(x)))).addComponent(RagdollComponent())

    private val scene = Scene()

    private fun play(type: PhysicsBackend, vararg objects: GameObject): PhysicsSystem {
        scene.addChild(
            GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(BoxCollider3D(halfExtents = Vector3f(30f, 0.5f, 30f)))
                .addComponent(RigidBody3D(mass = 0f, bodyType = BodyType.Static)),
        )
        objects.forEach { scene.addChild(it) }
        val system = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(type).also { backend = it })
        SystemManager().apply {
            addSystem(system)
            loadScene(scene)
            start()
        }
        scene.start()
        return system
    }

    private fun PhysicsSystem.step(n: Int) = repeat(n) { fixedUpdate(1f / 60f) }

    private fun GameObject.at(): Vector3f = requireComponent<CharacterBody3D>().getWorldPosition()

    /** Walks [go] a second along +X at 1.5 m/s, into bones that stand [AHEAD] of it. */
    private fun PhysicsSystem.assertWalksThrough(go: GameObject) {
        val from = go.at()
        val body = go.requireComponent<CharacterBody3D>()
        repeat(60) {
            body.linearVelocity = Vector3f(1.5f, body.linearVelocity.y, 0f)
            step(1)
        }
        val to = go.at()
        assertTrue(to.x - from.x > 1.3f && abs(to.z - from.z) < 0.05f, "${go.name} walked from $from to $to")
        assertEquals(0f, to.y, 0.05f, "${go.name} on the floor: $to")
    }

    private fun assertStoodStill(go: GameObject, x: Float) {
        val at = go.at()
        assertTrue(hypot(at.x - x, at.z) < 0.05f, "${go.name} stood at $x, now $at")
        assertEquals(0f, at.y, 0.05f, "${go.name} on the floor: $at")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun Character_IsNotPushedByItsOwnBones_AnimatedOrLimp(type: PhysicsBackend) {
        val character = character("Character", 0f).withRagdoll(x = 0.1f)
        val system = play(type, character)
        system.step(120)
        val ragdoll = character.requireComponent<RagdollComponent>()
        assertEquals(2, ragdoll.boneBodies.size)
        assertStoodStill(character, 0f)

        ragdoll.state = RagdollState.RAGDOLL
        system.step(120)
        assertStoodStill(character, 0f)
        val hips = ragdoll.boneBodies.getValue("mixamorig:Hips").getLocation(Vector3f())
        assertTrue(hips.y > -0.2f && hips.y < 0.6f, "limp bones land on the floor: $hips")
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun CharacterBuiltAfterItsBones_AndCrouched_WalksThroughThem(type: PhysicsBackend) {
        val character = GameObject("Character").addComponent(Transform(Vector3f(0f, 0.02f, 0f))).withRagdoll()
        val system = play(type, character)
        system.step(5)
        character.addComponent(CharacterBody3D())
        system.step(30)
        character.requireComponent<CharacterBody3D>().crouching = true
        system.step(5)
        system.assertWalksThrough(character)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun RagdollMovedToAnotherCharacter_BelongsToThatOne(type: PhysicsBackend) {
        val model = GameObject("Model").addComponent(Transform()).withRagdoll()
        val first = character("First", 0f).also { it.addChild(model) }
        val second = character("Second", 5f)
        val system = play(type, first, second)
        system.step(30)

        first.removeChild(model)
        second.addChild(model)
        system.step(1)
        val bones = model.requireComponent<RagdollComponent>().boneBodies.values
        bones.forEach { it.setLocation(it.getLocation(Vector3f()).add(5f, 0f, 0f)) }
        system.assertWalksThrough(second)
    }

    /** An enemy whose arm bone reaches from 0.7 to 0.95 m beside it, and what a system damaged. */
    private fun outstretchedArm(
        type: PhysicsBackend,
        attack: (PhysicsSystem, EventSystem) -> Unit,
    ): Pair<GameObject, List<HitEvent>> {
        val enemy = character("Enemy", 0f).withRagdoll(x = 0.5f).addComponent(HealthComponent(max = 100f))
        val system = play(type, enemy)
        system.step(5)
        val events = EventSystem()
        val hits = ArrayList<HitEvent>()
        events.subscribe<HitEvent> { hits += it }
        attack(system, events)
        return enemy to hits
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun PistolShotAtAnOutstretchedArm_DamagesTheEnemyOnce(type: PhysicsBackend) {
        val (enemy, hits) = outstretchedArm(type) { system, events ->
            val holder = WeaponHolderComponent(mutableListOf("pistol"), eyeHeight = 0f)
            val shooter = GameObject("Shooter").addComponent(Transform(Vector3f(ARM))).addComponent(holder)
            shooter.requireComponent<Transform>().apply {
                translation.z = -3f
                worldMatrix.translation(ARM.x, ARM.y, -3f)
            }
            scene.addChild(shooter)
            val hit = system.queries.raycast(Vector3f(ARM.x, ARM.y, -3f), Vector3f(ARM.x, ARM.y, 3f))
            val bones = requireNotNull(hit?.gameObject).requireComponent<RagdollComponent>().boneBodies
            assertEquals("mixamorig:LeftArm", bones.entries.single { it.value === hit?.part }.key)

            val pistol = WeaponDefinition(
                "pistol", ammoType = "", magazineSize = 2, damage = 10f, range = 50f, drawSeconds = 0f,
            )
            val library = WeaponLibrary().apply { define(WeaponSet(listOf(pistol))) }
            val weapons = WeaponSystem(events, { system.queries }, library, CombatSystem(events) { system.queries })
            weapons.init(scene)
            holder.requestFire()
            weapons.update(1f / 60f)
        }
        assertEquals(listOf(enemy), hits.map { it.target })
        assertEquals(10f, hits.single().amount)
    }

    @ParameterizedTest
    @MethodSource("com.pafoid.skate.engine.physics3d.PhysicsBackends#joints")
    fun Blast_ReachesACharacterOnce_HoweverManyBonesItTouches(type: PhysicsBackend) {
        val (enemy, hits) = outstretchedArm(type) { system, events ->
            val atTheArm = system.queries.overlap(ColliderShape.Capsule(0.1f, 1e-3f, 1), ARM)
            assertEquals(listOf("Enemy"), atTheArm.map { it.name })
            val blast = AttackRequest(null, AttackKind.AREA, Vector3f(ARM), Vector3f(0f, 0f, 1f), 50f, "blast", 0f, 3f)
            CombatSystem(events) { system.queries }.resolve(system.queries, blast)
        }
        assertEquals(listOf(enemy), hits.map { it.target })
    }

    private companion object {
        val ARM = Vector3f(0.82f, 1.42f, 0f)
        const val AHEAD = 0.8f
    }
}
