package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSlot
import com.pafoid.skate.engine.gameplay.weapons.Weapons
import com.pafoid.skate.engine.getComponent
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponSystemTest {

    /** Each body is a 0.5 m sphere on the world; rays and overlaps answer from that list. */
    private class FakeQueries(val bodies: MutableList<GameObject>) : ScenePhysicsQueries {
        private fun pos(go: GameObject) = go.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())

        private fun along(from: Vector3f, to: Vector3f): List<Pair<GameObject, Float>> {
            val dir = Vector3f(to).sub(from)
            val len = dir.length()
            dir.normalize()
            return bodies.mapNotNull { go ->
                val rel = Vector3f(pos(go)).sub(from)
                val t = rel.dot(dir)
                val off = Vector3f(dir).mul(t).sub(rel).length()
                if (t in 0f..len && off <= RADIUS) go to t / len else null
            }.sortedBy { it.second }
        }

        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            along(from, to).firstOrNull()?.let { (go, f) ->
                PhysicsHit(go, Vector3f(pos(go)), Vector3f(0f, 0f, -1f), f)
            }

        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            along(from, to).map { (go, f) -> PhysicsHit(go, Vector3f(pos(go)), Vector3f(0f, 0f, -1f), f) }

        override fun shapeCast(
            shape: ColliderShape,
            from: Vector3f,
            to: Vector3f,
            layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ): PhysicsHit? = null

        override fun overlap(
            shape: ColliderShape,
            position: Vector3f,
            rotation: Quaternionf,
            layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ): List<GameObject> {
            val r = (shape as ColliderShape.Capsule).radius
            return bodies.filter { pos(it).distance(position) <= r + RADIUS }
        }

        companion object {
            const val RADIUS = 0.5f
        }
    }

    private val events = EventSystem()
    private val scene = Scene("weapons")
    private val queries = FakeQueries(ArrayList())
    private val library = WeaponLibrary()
    private val items = ItemDatabase().also {
        it.register(ItemDef("ammo.9mm", maxStack = 50))
        it.register(ItemDef("ammo.shell", maxStack = 50))
    }
    private val combat = CombatSystem(events) { queries }
    private val system = WeaponSystem(events, { queries }, library, combat)
    private val projectiles = ProjectileSystem(events) { queries }
    private val pickups = WeaponPickupSystem(events, library, items)
    private val health = HealthSystem(events)
    private val hits = ArrayList<HitEvent>()
    private val ammo = ArrayList<AmmoChanged>()

    init {
        library.define(
            WeaponSet(
                listOf(
                    WeaponDefinition(
                        "pistol", ammoType = "ammo.9mm", magazineSize = 3, damage = 10f, range = 50f,
                        reloadSeconds = 1f, drawSeconds = 0f,
                    ),
                    WeaponDefinition(
                        "shotgun", ammoType = "ammo.shell", magazineSize = 4, damage = 5f, pellets = 4, spreadDeg = 0f,
                        fireMode = FireMode.SEMI, drawSeconds = 0f,
                    ),
                    WeaponDefinition(
                        "flare", ammoType = "", magazineSize = 2, drawSeconds = 0f, range = 50f, damage = 5f,
                    ),
                    WeaponDefinition(
                        "launcher", kind = WeaponKind.PROJECTILE, ammoType = "ammo.shell", magazineSize = 2,
                        damage = 30f, drawSeconds = 0f,
                        projectile = ProjectileDefinition(
                            speed = 20f, splashRadius = 3f, splashDamage = 40f, lifetime = 2f,
                        ),
                        muzzleOffset = 0f,
                    ),
                ),
            ),
        )
        events.subscribe<HitEvent> { hits += it }
        events.subscribe<AmmoChanged> { ammo += it }
        listOf(system, projectiles, pickups, health, combat).forEach { it.init(scene) }
        scene.isRunning = true
    }

    private fun shooter(vararg weapons: String, reserve: Int = 10, eyeHeight: Float = 0f): GameObject {
        val go = GameObject("Shooter").addComponent(Transform())
            .addComponent(WeaponHolderComponent(weapons.toMutableList(), eyeHeight = eyeHeight))
            .addComponent(InventoryComponent(4))
        if (reserve > 0) {
            val inv = go.requireComponent<InventoryComponent>().inventory
            inv.add(items["ammo.9mm"].orFail(), reserve)
        }
        scene.addChild(go)
        return go
    }

    private fun target(z: Float, hp: Float = 100f, x: Float = 0f) =
        GameObject("Target$z").addComponent(Transform(Vector3f(x, 0f, z)))
            .addComponent(HealthComponent(max = hp)).also {
                scene.addChild(it)
                it.requireComponent<Transform>().worldMatrix.translation(x, 0f, z)
                queries.bodies += it
            }

    private fun step(dt: Float = 0.016f) {
        system.update(dt)
        projectiles.update(dt)
        pickups.update(dt)
    }

    private fun GameObject.holder() = requireComponent<WeaponHolderComponent>()

    private fun GameObject.reserve(item: String) = requireComponent<InventoryComponent>().inventory.count(item)

    @Test
    fun Weapon_HitscanShotDamagesTheFirstTargetAndSpendsARound() {
        val go = shooter("pistol")
        val near = target(5f)
        val far = target(9f)
        go.holder().requestFire()
        step()
        assertEquals(listOf(near), hits.map { it.target })
        assertEquals(10f, hits.single().amount)
        assertEquals(90f, near.requireComponent<HealthComponent>().current)
        assertEquals(100f, far.requireComponent<HealthComponent>().current)
        assertEquals(2, system.stateOf(go.holder()).orFail().magazine)
        assertEquals(2, go.holder().magazines["pistol"])
    }

    @Test
    fun Weapon_ShotgunFiresAllPelletsAtOneRound() {
        val go = shooter("shotgun")
        go.requireComponent<InventoryComponent>().inventory.add(items["ammo.shell"].orFail(), 8)
        val dummy = target(4f)
        go.holder().requestFire()
        step()
        assertEquals(4, hits.size)
        assertEquals(80f, dummy.requireComponent<HealthComponent>().current)
        assertEquals(3, system.stateOf(go.holder()).orFail().magazine)
    }

    @Test
    fun Weapon_ReloadMovesRoundsFromTheInventoryIntoTheMagazine() {
        val go = shooter("pistol", reserve = 5)
        go.holder().requestFire()
        step()
        go.holder().requestFire()
        step(0.2f)
        assertEquals(1, system.stateOf(go.holder()).orFail().magazine)
        go.holder().requestReload()
        step()
        repeat(70) { step() }
        assertEquals(3, system.stateOf(go.holder()).orFail().magazine)
        assertEquals(3, go.reserve("ammo.9mm"))
        assertEquals(AmmoChanged(go, "pistol", 3, 3), ammo.last())
    }

    @Test
    fun Weapon_WithoutAnAmmoItemTheReserveIsUnlimited() {
        val go = shooter("flare", reserve = 0)
        repeat(3) {
            go.holder().requestFire()
            step(0.5f)
        }
        repeat(150) { step() }
        assertTrue(system.stateOf(go.holder()).orFail().magazine > 0)
    }

    @Test
    fun Weapon_SwitchingChangesTheWeaponInHandAndWrapsAround() {
        val go = shooter("pistol", "shotgun")
        go.holder().requestSwitch(1)
        step()
        assertEquals("shotgun", go.holder().activeId)
        go.holder().requestSwitch(0)
        step()
        assertEquals("pistol", go.holder().activeId)
        go.holder().requestSwitch(9)
        step()
        assertEquals("pistol", go.holder().activeId, "out of range is ignored")
    }

    @Test
    fun Weapon_ProjectileFliesStopsAtAWallAndSplashesNearbyTargets() {
        val go = shooter("launcher")
        go.requireComponent<InventoryComponent>().inventory.add(items["ammo.shell"].orFail(), 4)
        val direct = target(5f)
        val nearby = target(5f, x = 2f)
        go.holder().requestFire()
        step(0.016f)
        val shot = scene.children.first { it.getComponent<ProjectileComponent>() != null }
        assertTrue(shot.requireComponent<ProjectileComponent>().velocity.z > 19f)
        repeat(20) { step(0.016f) }
        val byTarget = hits.associate { it.target to it.amount }
        assertEquals(30f, byTarget.getValue(direct), 1e-3f)
        assertEquals(40f * (1f - 2f / 3f), byTarget.getValue(nearby), 1e-3f, "linear splash falloff")
        assertTrue(shot.isDead)
    }

    @Test
    fun Weapon_ProjectileThatHitsNothingExpiresAfterItsLifetime() {
        val go = shooter("launcher")
        go.requireComponent<InventoryComponent>().inventory.add(items["ammo.shell"].orFail(), 4)
        go.holder().requestFire()
        step(0.1f)
        val shot = scene.children.first { it.getComponent<ProjectileComponent>() != null }
        repeat(25) { step(0.1f) }
        assertTrue(shot.isDead)
        assertTrue(hits.isEmpty())
    }

    @Test
    fun Weapon_PickupGivesTheWeaponAndAmmoThenRespawns() {
        val go = shooter("pistol", reserve = 0)
        val pickup = GameObject("Pickup").addComponent(Transform())
            .addComponent(WeaponPickupComponent("shotgun", "ammo.shell", 6, radius = 1f, respawnSeconds = 2f))
        scene.addChild(pickup)
        step()
        assertEquals(listOf("pistol", "shotgun"), go.holder().weapons)
        assertEquals(6, go.reserve("ammo.shell"))
        assertFalse(pickup.isEnabled)
        repeat(30) { step(0.1f) }
        assertEquals(listOf("pistol", "shotgun"), go.holder().weapons, "owned: no second copy")
        assertTrue(go.reserve("ammo.shell") in listOf(12, 18), "ammo only once it is back")
    }

    @Test
    fun Weapon_PickupOfAnOwnedWeaponWithNoRoomIsLeftAlone() {
        val go = shooter("pistol", reserve = 0)
        val inv = go.requireComponent<InventoryComponent>().inventory
        repeat(4) { inv.put(ItemStack("junk$it", 1)) }
        val pickup = GameObject("Pickup").addComponent(Transform())
            .addComponent(WeaponPickupComponent("pistol", "ammo.9mm", 5, radius = 1f))
        scene.addChild(pickup)
        step()
        assertTrue(pickup.isEnabled)
        assertFalse(pickup.isDead)
    }

    @Test
    fun Weapon_SaveKeepsWeaponsInHandAndMagazinesAndDropsUnknownOnes() {
        val go = shooter("pistol", "shotgun")
        go.holder().requestSwitch(1)
        step()
        go.requireComponent<InventoryComponent>().inventory.add(items["ammo.shell"].orFail(), 2)
        go.holder().requestFire()
        step()
        val save = SaveGame()
        system.write(save)

        go.holder().weapons.clear()
        go.holder().weapons += listOf("pistol", "gone")
        go.holder().active = 0
        go.holder().magazines.clear()
        system.read(save)
        step()
        assertEquals(listOf("pistol", "shotgun"), go.holder().weapons)

        go.holder().weapons.clear()
        go.holder().weapons += listOf("pistol", "shotgun")
        val whole = SaveGame()
        system.write(whole)
        library.define(WeaponSet(listOf(WeaponDefinition("pistol", ammoType = "ammo.9mm"))))
        system.read(whole)
        step()
        assertEquals(listOf("pistol"), go.holder().weapons)

        library.define(
            WeaponSet(
                listOf(
                    WeaponDefinition("pistol", ammoType = "ammo.9mm"),
                    WeaponDefinition("shotgun", ammoType = "ammo.shell", magazineSize = 4, pellets = 4),
                ),
            ),
        )
        go.holder().weapons.clear()
        system.read(save)
        step()
        assertEquals(listOf("pistol", "shotgun"), go.holder().weapons)
        assertEquals("shotgun", go.holder().activeId)
        assertEquals(3, go.holder().magazines["shotgun"])
    }

    private fun kill(go: GameObject) {
        go.addComponent(HealthComponent(max = 10f))
        events.publish(HitEvent(null, go, 50f))
    }

    private fun droppedPickup() =
        scene.children.mapNotNull { it.getComponent<WeaponPickupComponent>() }
            .singleOrNull { !it.gameObject.orFail().isDead }

    @Test
    fun DeadHolder_FiresNothing_AndItsWeaponIsAPickupWithTheRoundsLeft() {
        val go = shooter("pistol", "flare")
        go.holder().requestFire()
        step()
        kill(go)
        val pickup = droppedPickup().orFail()
        assertEquals("pistol" to 2, pickup.weaponId to pickup.loadedRounds)
        assertEquals(listOf("flare"), go.holder().weapons)
        go.holder().requestFire()
        repeat(5) { step() }
        assertEquals(listOf("flare"), go.holder().weapons, "a corpse picks nothing up")
        assertEquals(2, system.stateOf(go.holder())?.magazine, "the flare was not fired")

        val finder = shooter("shotgun", reserve = 0)
        step()
        assertEquals(listOf("shotgun", "pistol"), finder.holder().weapons)
        assertEquals(2, finder.holder().magazines["pistol"])
        assertEquals(null, droppedPickup())
    }

    @Test
    fun DroppedWeapon_GivesItsRoundsToSomeoneWhoOwnsOne() {
        kill(shooter("pistol", reserve = 0))
        val owner = shooter("pistol", reserve = 0)
        step()
        assertEquals(3, owner.reserve("ammo.9mm"))
        assertEquals(null, droppedPickup())
    }

    @Test
    fun DropOnDeathOff_KeepsTheWeapon() {
        val go = shooter("pistol")
        go.holder().dropOnDeath = false
        kill(go)
        assertEquals(listOf("pistol"), go.holder().weapons)
        assertEquals(null, droppedPickup())
    }

    private fun press(shooter: GameObject, action: String) {
        val input = shooter.requireComponent<InputStateComponent>()
        input.sampled.getOrPut(action, ::ActionValue).set(true, pressed = true, released = false, value = 1f)
        system.update(1f / 60f)
        input.sampled.clear()
    }

    @Test
    fun Slots_AKeyTakesTheNextWeaponOfItsClass_AndTheAimActionSetsOffChargesInHand() {
        val shot = ProjectileDefinition(contact = ProjectileContact.STICK, remote = true, splashRadius = 2f)
        fun gun(id: String, type: WeaponClass, kind: WeaponKind = WeaponKind.HITSCAN) =
            WeaponDefinition(id, weaponClass = type, kind = kind, drawSeconds = 0f, projectile = shot)
        library.define(
            WeaponSet(
                listOf(
                    gun("pistol", WeaponClass.PISTOL), gun("rifle", WeaponClass.RIFLE), gun("smg", WeaponClass.SMG),
                    gun("c4", WeaponClass.THROWN, WeaponKind.PROJECTILE),
                ),
            ),
        )
        val shooter = shooter("pistol", "rifle", "smg", "c4")
            .addComponent(InputStateComponent(source = InputSource.LOCAL))
        val holder = shooter.requireComponent<WeaponHolderComponent>()
        fun inHandAfter(slot: WeaponSlot): String? {
            press(shooter, slot.action)
            return holder.activeId
        }
        assertEquals("rifle", inHandAfter(WeaponSlot.PRIMARY))
        assertEquals("smg", inHandAfter(WeaponSlot.PRIMARY))
        assertEquals("rifle", inHandAfter(WeaponSlot.PRIMARY))
        assertEquals("rifle", inHandAfter(WeaponSlot.HEAVY), "none carried")
        assertEquals("pistol", inHandAfter(WeaponSlot.SIDEARM))

        assertEquals("c4", inHandAfter(WeaponSlot.THROWN))
        holder.requestFire()
        system.update(1f / 60f)
        val charge = scene.children.firstNotNullOf { it.getComponent<ProjectileComponent>() }
        press(shooter, WeaponSlot.SIDEARM.action)
        press(shooter, Weapons.AIM)
        assertFalse(charge.triggered, "the pistol only aims")
        press(shooter, WeaponSlot.THROWN.action)
        press(shooter, Weapons.AIM)
        assertTrue(charge.triggered)
    }

    @Test
    fun AttackDamage_ScalesHitscanProjectileAndSplash() {
        fun shotWith(weapon: String, stat: String): List<Float> {
            val go = shooter(weapon).addComponent(StatsComponent(mutableListOf(stat)))
            hits.clear()
            go.holder().requestFire()
            repeat(40) { step() }
            scene.removeChild(go)
            return hits.sortedBy { it.target.name }.map { it.amount }
        }
        target(5f, hp = 1000f)
        target(6.5f, hp = 1000f)
        assertEquals(listOf(10f), shotWith("pistol", "strength=2"))
        assertEquals(listOf(15f), shotWith("pistol", "attackDamage=1.5"))
        val plain = shotWith("launcher", "strength=2")
        assertEquals(2, plain.size, "the direct hit and the splash on the one behind")
        assertEquals(30f, plain.first())
        shotWith("launcher", "attackDamage=1.5").zip(plain).forEach { (boosted, was) ->
            assertEquals(was * 1.5f, boosted, 1e-2f)
        }
    }
}
