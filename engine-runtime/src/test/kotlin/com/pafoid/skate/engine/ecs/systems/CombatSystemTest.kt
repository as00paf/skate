package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class CombatSystemTest {

    /** Objects on the +Z axis, each a 0.5 m sphere at its position; answers rays, sweeps and overlaps from that list. */
    private class FakeQueries(val bodies: MutableList<GameObject>) : ScenePhysicsQueries {
        var lastShape: ColliderShape? = null
        private fun pos(go: GameObject) = go.requireComponent<Transform>().translation

        private fun along(from: Vector3f, to: Vector3f, pad: Float): List<Pair<GameObject, Float>> {
            val dir = Vector3f(to).sub(from)
            val len = dir.length()
            dir.normalize()
            return bodies.mapNotNull { go ->
                val rel = Vector3f(pos(go)).sub(from)
                val t = rel.dot(dir)
                val off = Vector3f(dir).mul(t).sub(rel).length()
                if (t in 0f..len && off <= 0.5f + pad) go to t / len else null
            }.sortedBy { it.second }
        }

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            along(from, to, 0f).firstOrNull()?.let { (go, f) -> PhysicsHit(go, Vector3f(pos(go)), Vector3f(0f, 0f, -1f), f) }

        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            along(from, to, 0f).map { (go, f) -> PhysicsHit(go, Vector3f(pos(go)), Vector3f(0f, 0f, -1f), f) }

        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            lastShape = shape
            val r = (shape as ColliderShape.Capsule).radius
            return along(from, to, r).firstOrNull()?.let { (go, f) -> PhysicsHit(go, Vector3f(pos(go)), Vector3f(0f, 0f, -1f), f) }
        }

        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
            val r = (shape as ColliderShape.Capsule).radius
            return bodies.filter { pos(it).distance(position) <= r + 0.5f }.sortedBy { pos(it).distance(position) }
        }
    }

    private val events = EventSystem()
    private val scene = Scene("combat")
    private val queries = FakeQueries(ArrayList())
    private val combat = CombatSystem(events) { queries }
    private val health = HealthSystem(events)
    private val hits = ArrayList<HitEvent>()
    private val resolved = ArrayList<AttackResolved>()

    init {
        events.subscribe<HitEvent> { hits += it }
        events.subscribe<AttackResolved> { resolved += it }
        combat.init(scene)
        health.init(scene)
        scene.isRunning = true
    }

    private fun target(name: String, z: Float, hp: Float = 100f, x: Float = 0f) =
        GameObject(name).addComponent(Transform(Vector3f(x, 0f, z))).addComponent(HealthComponent(max = hp)).also {
            scene.addChild(it)
            it.requireComponent<Transform>().worldMatrix.translation(x, 0f, z)
            queries.bodies += it
        }

    private fun request(kind: AttackKind, damage: Float = 10f, range: Float = 10f, radius: Float = 0.4f, attacker: GameObject? = null) =
        AttackRequest(attacker, kind, Vector3f(), Vector3f(0f, 0f, 2f), damage, "fire", range, radius)

    @Test
    fun `a shot damages the first thing on its line, and a wall stops it`() {
        val near = target("Near", 3f)
        val far = target("Far", 6f)
        events.publish(request(AttackKind.RANGED))
        assertTrue(hits.isEmpty(), "queued until the next update")
        combat.update(0.016f)
        assertEquals(listOf(near), hits.map { it.target })
        assertEquals("fire", hits.single().type)
        assertEquals(resolved.single().request, hits.single().attack)
        assertEquals(90f, near.requireComponent<HealthComponent>().current)
        assertEquals(100f, far.requireComponent<HealthComponent>().current)

        val wall = GameObject("Wall").addComponent(Transform(Vector3f(0f, 0f, 1f)))
        wall.requireComponent<Transform>().worldMatrix.translation(0f, 0f, 1f)
        queries.bodies += wall
        events.publish(request(AttackKind.RANGED))
        combat.update(0.016f)
        assertEquals(emptyList<GameObject>(), resolved.last().targets, "blocked by something that takes no damage")
        assertEquals(1, hits.size)
    }

    @Test
    fun `a melee swing sweeps a sphere of its radius and hits the first damageable thing in reach`() {
        val side = target("Side", 1f, x = 0.7f)
        events.publish(request(AttackKind.MELEE, range = 1.5f, radius = 0.4f))
        combat.update(0.016f)
        assertEquals(listOf(side), hits.map { it.target }, "0.7 m aside: within the swing's 0.4 m plus the body")
        assertEquals(0.4f, (queries.lastShape as ColliderShape.Capsule).radius)
        target("OutOfReach", 4f)
        events.publish(request(AttackKind.MELEE, range = 1.5f).copy(direction = Vector3f(-1f, 0f, 0f)))
        combat.update(0.016f)
        assertEquals(emptyList<GameObject>(), resolved.last().targets)
    }

    @Test
    fun AnAisSwing_ReachesPastItsAlly_ButNotThroughAWall() {
        val rusher = target("Rusher", 0f).addComponent(AiComponent())
        target("Ally", 0.6f, x = 0.5f).addComponent(AiComponent())
        val player = target("Player", 1.4f)
        val swing = request(AttackKind.MELEE, range = 1.6f, radius = 0.5f, attacker = rusher)
        queries.bodies -= rusher
        combat.resolve(queries, swing)
        assertEquals(listOf(player), hits.map { it.target })

        val wall = GameObject("Wall").addComponent(Transform(Vector3f(0f, 0f, 1f)))
        queries.bodies += wall
        combat.resolve(queries, swing)
        assertEquals(1, hits.size, "sheltered by the wall")
    }

    @Test
    fun `an area attack hits everything in its sphere, less toward the edge, and never its attacker`() {
        val attacker = target("Attacker", 0f)
        val centre = target("Centre", 0.5f)
        val edge = target("Edge", 3f)
        target("Outside", 9f)
        events.publish(request(AttackKind.AREA, damage = 40f, radius = 4f, attacker = attacker))
        combat.update(0.016f)
        val byTarget = hits.associate { it.target.name to it.amount }
        assertEquals(setOf("Centre", "Edge"), byTarget.keys)
        assertEquals(35f, byTarget.getValue("Centre"), 1e-4f)
        assertEquals(10f, byTarget.getValue("Edge"), 1e-4f)
        assertEquals(100f, attacker.requireComponent<HealthComponent>().current)
        assertEquals(65f, centre.requireComponent<HealthComponent>().current)
        assertEquals(90f, edge.requireComponent<HealthComponent>().current)
    }

    @Test
    fun `a collider on a child hurts the parent that has the health`() {
        val body = GameObject("Body").addComponent(Transform()).addComponent(HealthComponent(max = 20f))
        val arm = GameObject("Arm").addComponent(Transform(Vector3f(0f, 0f, 2f)))
        body.addChild(arm)
        scene.addChild(body)
        arm.requireComponent<Transform>().worldMatrix.translation(0f, 0f, 2f)
        queries.bodies += arm
        var died: DiedEvent? = null
        events.subscribe<DiedEvent> { died = it }
        val shooter = GameObject("Shooter")
        events.publish(request(AttackKind.RANGED, damage = 25f, attacker = shooter))
        combat.update(0.016f)
        assertEquals(listOf(body), hits.map { it.target })
        assertNotNull(died)
        assertEquals(shooter, died.orFail().killer)
        assertEquals(null, Combat.damageable(arm, body), "never the attacker itself")
    }

    @Test
    fun `an attack component fires on its action while controlled, and by itself on its interval`() {
        val dummy = target("Dummy", 2f)
        val fighter = GameObject("Fighter").addComponent(Transform())
            .addComponent(InputStateComponent(source = InputSource.NONE))
            .addComponent(AttackComponent(AttackKind.RANGED, actionId = Combat.RANGED, damage = 5f, range = 5f, cooldown = 0.5f, height = 0f))
        scene.addChild(fighter)
        combat.init(scene)
        val input = fighter.requireComponent<InputStateComponent>()
        fun press(down: Boolean) {
            input.sampled.getOrPut(Combat.RANGED) { com.pafoid.skate.engine.ecs.components.ActionValue() }.pressed = down
        }
        press(true)
        combat.update(0.1f)
        combat.update(0.1f)
        assertTrue(hits.isEmpty(), "source None: the action is not read")

        input.source = InputSource.LOCAL
        combat.update(0.1f) // requests now, resolved on this update
        assertEquals(1, hits.size)
        combat.update(0.1f)
        assertEquals(1, hits.size, "still pressed, but cooling down")
        press(false)
        repeat(10) { combat.update(0.1f) }
        assertEquals(1, hits.size)
        assertEquals(95f, dummy.requireComponent<HealthComponent>().current)

        val turret = GameObject("Turret").addComponent(Transform())
            .addComponent(AttackComponent(AttackKind.RANGED, interval = 1f, damage = 1f, range = 5f, cooldown = 0f, height = 0f))
        scene.addChild(turret)
        combat.init(scene)
        repeat(25) { combat.update(0.1f) } // 2.5 s: an attack at once, then after 1 and 2 s
        assertEquals(4, hits.size)

        scene.isPaused = true
        repeat(30) { combat.update(0.1f) }
        assertEquals(4, hits.size, "paused: nothing")
    }

    @Test
    fun `an attack on a child belongs to the character, whose input fires it and whom it never hurts`() {
        val hero = target("Hero", 0f, hp = 50f)
        hero.addComponent(InputStateComponent(source = InputSource.LOCAL))
        val blast = GameObject("Blast").addComponent(Transform())
            .addComponent(AttackComponent(AttackKind.AREA, actionId = Combat.AREA, damage = 30f, radius = 3f, height = 0f))
        hero.addChild(blast)
        val foe = target("Foe", 1.5f)
        combat.init(scene)
        assertEquals(hero, combat.characterOf(blast))
        assertEquals(foe, combat.characterOf(foe))
        hero.requireComponent<InputStateComponent>().sampled.getOrPut(Combat.AREA) { ActionValue() }.pressed = true
        combat.update(0.016f)
        assertEquals(listOf(foe), hits.map { it.target })
        assertEquals(hero, hits.single().attacker)
        assertEquals(50f, hero.requireComponent<HealthComponent>().current)
    }

    @Test
    fun `the falloff and the action preset`() {
        assertEquals(10f, Combat.falloff(10f, 0f, 2f))
        assertEquals(5f, Combat.falloff(10f, 1f, 2f))
        assertEquals(0f, Combat.falloff(10f, 3f, 2f))
        assertEquals(0f, Combat.falloff(10f, 0f, 0f))
        val map = ActionMap()
        Combat.bindDefaults(map)
        Combat.bindDefaults(map)
        assertEquals(listOf(Combat.MELEE, Combat.RANGED, Combat.AREA), map.definitions().map { it.id })
    }

    @Test
    fun AShot_FollowsTheAimPitch_AMeleeSwingStaysLevel() {
        val shooter = GameObject("Shooter").addComponent(Transform()).addComponent(PlayerController())
        scene.addChild(shooter)
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 10f, height = 1.2f)
        shooter.addComponent(gun)
        val low = target("Low", 1.2f)

        val level = combat.requestOf(shooter, gun).orFail()
        assertEquals(0f, level.direction.y, 1e-6f, "no aim: level")
        events.publish(level)
        combat.update(0.016f)
        assertTrue(hits.isEmpty(), "a level shot at 1.2 m passes over the low target")

        shooter.requireComponent<PlayerController>().aimPitch = 45f
        val aimed = combat.requestOf(shooter, gun).orFail()
        assertEquals(-0.7071f, aimed.direction.y, 1e-3f)
        assertEquals(0.7071f, aimed.direction.z, 1e-3f)
        assertEquals(1f, aimed.direction.length(), 1e-5f)
        events.publish(aimed)
        combat.update(0.016f)
        assertEquals(listOf(low), hits.map { it.target }, "aimed 45 degrees down it hits the target at the shooter's feet ahead")

        shooter.requireComponent<PlayerController>().aimPitch = -30f
        assertEquals(0.5f, combat.requestOf(shooter, gun).orFail().direction.y, 1e-4f, "a negative pitch aims up")
        val sword = AttackComponent(kind = AttackKind.MELEE)
        assertEquals(0f, combat.requestOf(shooter, sword).orFail().direction.y, 1e-6f)
    }

    @Test
    fun Fire_AttacksNow_RespectsTheCooldown_AndMakesANoise() {
        val noises = ArrayList<NoiseEvent>()
        events.subscribe<NoiseEvent> { noises += it }
        val shooter = GameObject("Shooter").addComponent(Transform())
        scene.addChild(shooter)
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 10f, cooldown = 0.5f, height = 0f)
        shooter.addComponent(gun)
        val crate = target("Crate", 3f)

        assertTrue(combat.fire(shooter, gun))
        assertFalse(combat.fire(shooter, gun), "cooling down")
        combat.update(0.3f)
        assertEquals(listOf(crate), hits.map { it.target })
        assertFalse(combat.fire(shooter, gun))
        combat.update(0.3f)
        assertTrue(combat.fire(shooter, gun), "cooled down")
        assertEquals(listOf(30f, 30f), noises.map { it.loudness }, "a shot is heard 30 m away")
        assertTrue(noises.all { it.source === shooter })

        val sword = AttackComponent(kind = AttackKind.MELEE, cooldown = 0f)
        assertTrue(combat.fire(shooter, sword))
        assertEquals(5f, noises.last().loudness, "a swing 5 m")
        assertTrue(combat.fire(shooter, AttackComponent(kind = AttackKind.MELEE, cooldown = 0f, loudness = 12f)))
        assertEquals(12f, noises.last().loudness, "its own loudness")
        val quiet = noises.size
        assertTrue(combat.fire(shooter, AttackComponent(kind = AttackKind.MELEE, cooldown = 0f, loudness = 0f)))
        assertEquals(quiet, noises.size, "silent")
        gun.enabled = false
        gun.cooldownLeft = 0f
        assertFalse(combat.fire(shooter, gun), "disabled")
    }

    @Test
    fun AShot_FollowsTheAimHeading() {
        val shooter = GameObject("Shooter").addComponent(Transform()).addComponent(PlayerController())
        scene.addChild(shooter)
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 10f, height = 0f)
        shooter.addComponent(gun)
        val side = target("Side", 0f, x = 4f)
        shooter.requireComponent<PlayerController>().aimYaw = (Math.PI / 2).toFloat()
        val aimed = combat.requestOf(shooter, gun).orFail()
        assertEquals(1f, aimed.direction.x, 1e-5f, "heading 90 degrees: +X, whatever the body faces")
        events.publish(aimed)
        combat.update(0.016f)
        assertEquals(listOf(side), hits.map { it.target })
        assertEquals(
            0f,
            combat.requestOf(shooter, AttackComponent(kind = AttackKind.MELEE)).orFail().direction.x,
            1e-6f,
            "a swing follows the body",
        )
    }

    @Test
    fun AnAi_NeverHurtsItsOwnFaction_ButOthersCan() {
        val guard = GameObject("Guard").addComponent(Transform()).addComponent(AiComponent(faction = "bandits"))
        scene.addChild(guard)
        val gun = AttackComponent(kind = AttackKind.RANGED, range = 10f, height = 0f)
        guard.addComponent(gun)
        val ally = target("Ally", 3f).addComponent(AiComponent(faction = "bandits"))
        target("Behind", 6f)
        events.publish(combat.requestOf(guard, gun).orFail())
        combat.update(0.016f)
        assertTrue(hits.isEmpty(), "the shot stops on the ally without harming it")
        assertEquals(100f, ally.requireComponent<HealthComponent>().current)

        val player = GameObject("Player").addComponent(Transform()).addComponent(PlayerController())
        scene.addChild(player)
        val pistol = AttackComponent(kind = AttackKind.RANGED, range = 10f, height = 0f)
        player.addComponent(pistol)
        events.publish(combat.requestOf(player, pistol).orFail())
        combat.update(0.016f)
        assertEquals(listOf(ally), hits.map { it.target }, "the player hurts it")

        hits.clear()
        val rival = GameObject("Rival").addComponent(Transform()).addComponent(AiComponent(faction = "robots"))
        scene.addChild(rival)
        val laser = AttackComponent(kind = AttackKind.RANGED, range = 10f, height = 0f)
        rival.addComponent(laser)
        events.publish(combat.requestOf(rival, laser).orFail())
        combat.update(0.016f)
        assertEquals(listOf(ally), hits.map { it.target }, "another faction hurts it")
    }

    @ParameterizedTest
    @EnumSource(AttackKind::class)
    fun AttackDamage_ScalesTheObjectsOwnAttacks(kind: AttackKind) {
        fun damageWith(stat: String): Float {
            val attack = AttackComponent(kind = kind, damage = 10f, range = 5f, radius = 3f, height = 0f)
            val attacker = GameObject("Attacker").addComponent(Transform())
                .addComponent(StatsComponent(mutableListOf(stat))).addComponent(attack)
            scene.addChild(attacker)
            hits.clear()
            events.publish(combat.requestOf(attacker, attack).orFail())
            combat.update(0.016f)
            return hits.single().amount
        }
        target("Target", 1f)
        val plain = damageWith("strength=4")
        assertEquals(if (kind == AttackKind.AREA) 10f * 2f / 3f else 10f, plain, 1e-3f)
        assertEquals(plain * 1.5f, damageWith("attackDamage=1.5"), 1e-3f)
    }
}
