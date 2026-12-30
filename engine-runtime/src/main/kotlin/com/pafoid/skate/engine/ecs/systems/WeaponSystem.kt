package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.save.SaveGame
import com.pafoid.skate.engine.assets.save.SaveParticipant
import com.pafoid.skate.engine.assets.save.SaveSections
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.events.ItemRemoved
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.gameplay.combat.isCorpse
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.stats.BuiltInStats
import com.pafoid.skate.engine.gameplay.weapons.AimDownSights
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.ImpactSurface
import com.pafoid.skate.engine.gameplay.weapons.ProjectileMotion
import com.pafoid.skate.engine.gameplay.weapons.Trigger
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDrops
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponHit
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponPhase
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSlot
import com.pafoid.skate.engine.gameplay.weapons.WeaponState
import com.pafoid.skate.engine.gameplay.weapons.WeaponSwitched
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.ALL_LAYERS
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.joml.Vector3f
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.reflect.KClass

/**
 * Fires what a [WeaponHolderComponent] carries. A hitscan pellet is a ray from the eye along the aim: it publishes a
 * [WeaponImpact] at the first thing it meets and damages that, when it can be damaged, with the weapon's falloff. A
 * projectile pellet spawns a [ProjectileComponent] that [ProjectileSystem] flies. Every shot spends one loaded round;
 * reloads move rounds from the holder's inventory into the magazine. The holder's input fires it (local input only, as
 * attacks do), or code through [WeaponHolderComponent.requestFire]. Its aim action brings the weapon up
 * ([AimDownSights] on the character's `PlayerController`), except during a reload or a switch; with a remote charge in
 * hand it sets off the charges it has out. A [WeaponSlot]'s action brings out the next carried weapon of that slot. A
 * paused Play keeps everything as it is. The character's [BuiltInStats.ATTACK_DAMAGE] stat multiplies the damage of a
 * shot when it is fired. A dead character fires nothing, and the weapon in its hand falls to the ground
 * as a pickup.
 *
 * It saves each holder's weapons, the one in hand and the loaded rounds by object GUID; the reserve is saved with the
 * inventory.
 */
@Suppress("TooManyFunctions")
class WeaponSystem(
    private val events: EventSystem,
    private val queries: () -> ScenePhysicsQueries?,
    private val weapons: WeaponLibrary,
    private val combat: CombatSystem,
    private val surfaces: ImpactSurface = ImpactSurface(),
    private val spawn: (String) -> GameObject? = { null },
) : System(), SaveParticipant {

    override val runsAfter: List<KClass<out System>> get() = listOf(InputSampleSystem::class)

    private val holders = query(WeaponHolderComponent::class, Transform::class)
    private val charges = query(ProjectileComponent::class)
    private var pendingSave: SaveGame? = null
    private var attached = false
    private val drops = WeaponDrops(queries, spawn)

    init {
        events.subscribe<DiedEvent> { if (attached) dropWeapons(it.target) }
    }

    override fun init(scene: Scene) {
        super.init(scene)
        attached = true
    }

    override fun update(dt: Float) {
        if (scene.isPaused) return
        pendingSave?.let {
            pendingSave = null
            applySave(it)
        }
        holders.forEach { go ->
            val holder = go.getComponent<WeaponHolderComponent>() ?: return@forEach
            if (holder.enabled) step(go, holder, dt) else sightsOf(combat.characterOf(go))?.clear()
        }
    }

    @Suppress("CyclomaticComplexMethod", "ReturnCount")
    private fun step(go: GameObject, holder: WeaponHolderComponent, dt: Float) {
        val character = combat.characterOf(go)
        val sights = sightsOf(character)
        if (isCorpse(character)) {
            sights?.clear()
            return holder.consumeRequests()
        }
        val input = localInputOf(character)
        val fire = input?.action(holder.fireAction)
        val trigger = Trigger(
            pressed = holder.firePressed || fire?.pressed == true,
            held = holder.fireHeld || fire?.down == true,
        )
        var reload = holder.reloadRequested || reloadPressed(holder, input)
        val inHand = holder.activeId?.let { weapons[it] }
        val aim = input?.action(holder.aimAction)
        if (holder.detonateRequested || (inHand?.isRemote == true && aim?.pressed == true)) setOff(character)
        var switchTo = holder.switchTo
        WeaponSlot.entries.firstOrNull { input?.action(it.action)?.pressed == true }?.let {
            switchTo = nextIn(holder, it)
        }
        if (input?.action(holder.nextAction)?.pressed == true) switchTo = cycle(holder, 1)
        if (input?.action(holder.previousAction)?.pressed == true) switchTo = cycle(holder, -1)
        holder.consumeRequests()
        if (switchTo != WeaponHolderComponent.NO_SWITCH) {
            switchWeapon(go, holder, switchTo)
            reload = false
        }
        val state = stateOf(holder)
        if (state == null) {
            sights?.clear()
            return
        }
        val inventory = go.getComponent<InventoryComponent>()?.inventory
        val def = state.definition
        val reserve = Ammo.reserve(inventory, def.ammoType)
        val tick = state.tick(dt, trigger, reload, reserve)
        val aiming = aim?.down == true && !def.isRemote && state.phase == WeaponPhase.READY
        sights?.update(def.aim, aiming, dt)
        if (tick.idle) return
        if (tick.reloadStarted) events.publish(WeaponReloadStarted(go, def.id, def.reloadSeconds))
        if (tick.loaded > 0 && def.ammoType.isNotBlank() && inventory != null) {
            val taken = Ammo.take(inventory, def.ammoType, tick.loaded)
            if (taken > 0) events.publish(ItemRemoved(go, ItemStack(def.ammoType, taken)))
        }
        if (tick.reloadFinished) events.publish(WeaponReloadFinished(go, def.id, state.magazine))
        if (tick.dryFire) events.publish(WeaponDryFire(go, def.id))
        if (tick.shots > 0) {
            shoot(go, holder, def, def.spreadAt(sights?.raised ?: 0f))
            sights?.shot(def.recoil)
        }
        holder.magazines[def.id] = state.magazine
        if (tick.shots > 0 || tick.loaded > 0) {
            val reserve = Ammo.reserve(inventory, def.ammoType).coerceAtMost(RESERVE_CAP)
            events.publish(AmmoChanged(go, def.id, state.magazine, reserve))
        }
    }

    /**
     * True while the reload of a weapon in [character]'s hand is pressed, also when its magazine is full: another
     * action on the same key gives way to it.
     */
    fun takesReloadPress(character: GameObject): Boolean {
        val input = localInputOf(character)?.takeIf { attached } ?: return false
        return holders.entities.any { go ->
            val holder = go.getComponent<WeaponHolderComponent>()?.takeIf { it.enabled }
            holder != null && reloadPressed(holder, input) && combat.characterOf(go) === character &&
                stateOf(holder) != null
        }
    }

    private fun localInputOf(character: GameObject): InputStateComponent? =
        character.getComponent<InputStateComponent>()?.takeIf { it.source == InputSource.LOCAL }

    private fun reloadPressed(holder: WeaponHolderComponent, input: InputStateComponent?): Boolean =
        input?.action(holder.reloadAction)?.pressed == true

    private fun sightsOf(character: GameObject): AimDownSights? = character.getComponent<PlayerController>()?.sights

    private fun dropWeapons(character: GameObject) {
        val dropped = holders.entities.filter { combat.characterOf(it) === character }.mapNotNull { go ->
            val holder = go.getComponent<WeaponHolderComponent>()?.takeIf { it.enabled && it.dropOnDeath }
            holder?.let(::stateOf)?.let { drops.drop(character, holder, it) }
        }
        dropped.forEach(scene::addChild)
    }

    private fun cycle(holder: WeaponHolderComponent, step: Int): Int {
        val count = holder.weapons.size
        return if (count < 2) WeaponHolderComponent.NO_SWITCH else Math.floorMod(holder.active + step, count)
    }

    /** The next carried weapon of [slot] after the one in hand. */
    private fun nextIn(holder: WeaponHolderComponent, slot: WeaponSlot): Int {
        val count = holder.weapons.size
        return (1 until count).map { Math.floorMod(holder.active + it, count) }
            .firstOrNull { weapons[holder.weapons[it]]?.weaponClass?.slot == slot } ?: WeaponHolderComponent.NO_SWITCH
    }

    private fun setOff(character: GameObject) = charges.forEach { go ->
        go.getComponent<ProjectileComponent>()?.takeIf { it.owner === character && it.spec.remote }?.triggered = true
    }

    private fun switchWeapon(go: GameObject, holder: WeaponHolderComponent, index: Int) {
        if (index !in holder.weapons.indices || index == holder.active) return
        stateOf(holder)?.cancel()
        holder.active = index
        val next = stateOf(holder) ?: return
        next.equip()
        events.publish(WeaponSwitched(go, next.definition.id, index))
    }

    /** The state of the weapon in hand, created from the saved magazine on first use; null when none or unknown. */
    @Suppress("ReturnCount")
    fun stateOf(holder: WeaponHolderComponent): WeaponState? {
        val id = holder.activeId ?: return null
        holder.states[id]?.let { return it }
        val def = weapons[id] ?: return null
        return WeaponState(def, holder.magazines[id] ?: def.magazineSize).also { holder.states[id] = it }
    }

    private fun shoot(go: GameObject, holder: WeaponHolderComponent, def: WeaponDefinition, spreadDeg: Float) {
        val character = combat.characterOf(go)
        val world = go.getComponent<Transform>()?.worldMatrix ?: return
        val origin = world.getTranslation(Vector3f()).add(0f, holder.eyeHeight, 0f)
        val aim = aimOf(character, go)
        repeat(def.pellets.coerceAtLeast(1)) {
            val direction = spread(aim, spreadDeg)
            if (def.kind == WeaponKind.HITSCAN) {
                hitscan(character, def, origin, direction)
            } else {
                launch(character, def, origin, direction)
            }
        }
        events.publish(WeaponFired(go, def.id, Vector3f(origin), Vector3f(aim)))
        val loudness = if (def.loudness >= 0f) def.loudness else Combat.loudness(AttackKind.RANGED)
        if (loudness > 0f) events.publish(NoiseEvent(Vector3f(origin), loudness, character))
    }

    private fun aimOf(character: GameObject, go: GameObject): Vector3f {
        val world = go.requireComponent<Transform>().worldMatrix
        val forward = world.transformDirection(Vector3f(0f, 0f, 1f))
        forward.y = 0f
        if (forward.lengthSquared() < EPSILON) forward.set(0f, 0f, 1f)
        forward.normalize()
        val controller = character.getComponent<PlayerController>()
        controller?.aimYaw?.takeUnless { it.isNaN() }?.let { yaw -> forward.set(sin(yaw), 0f, cos(yaw)) }
        controller?.aimPitch?.takeUnless { it.isNaN() }?.let { pitch -> combat.tilt(forward, pitch) }
        return forward.normalize()
    }

    /** A direction at most [degrees] off [aim], uniform over the cone's disc. */
    internal fun spread(aim: Vector3f, degrees: Float): Vector3f {
        if (degrees <= 0f) return Vector3f(aim)
        val angle = Math.toRadians(degrees.toDouble()).toFloat() * sqrt(random.nextFloat())
        val turn = TWO_PI * random.nextFloat()
        val helper = if (abs(aim.y) > UP_LIMIT) Vector3f(1f, 0f, 0f) else Vector3f(0f, 1f, 0f)
        val right = Vector3f(aim).cross(helper).normalize()
        val up = Vector3f(right).cross(aim).normalize()
        val sideways = sin(angle)
        return Vector3f(aim).mul(cos(angle))
            .add(right.mul(sideways * cos(turn)))
            .add(up.mul(sideways * sin(turn)))
            .normalize()
    }

    @Suppress("ReturnCount")
    private fun hitscan(character: GameObject, def: WeaponDefinition, origin: Vector3f, direction: Vector3f) {
        val q = queries() ?: return
        val end = Vector3f(direction).mul(def.range).add(origin)
        val hit = q.raycast(origin, end, ALL_LAYERS, bodyOf(character)) ?: return
        val impact = Vector3f(hit.point)
        events.publish(
            WeaponImpact(character, def.id, hit.gameObject, impact, Vector3f(hit.normal), surfaces.of(hit)),
        )
        val target = Combat.damageable(hit.gameObject, character) ?: return
        if (character.getComponent<AiComponent>() != null && Factions.allied(character, target)) return
        val amount = def.damageAt(hit.fraction * def.range) * damageFactor(character)
        events.publish(HitEvent(character, target, amount, def.damageType, Vector3f(hit.point), Vector3f(hit.normal)))
        events.publish(WeaponHit(character, def.id, target, Vector3f(hit.point), amount))
    }

    private fun damageFactor(character: GameObject): Float =
        BuiltInStats.factor(character, BuiltInStats.ATTACK_DAMAGE)

    private fun launch(character: GameObject, def: WeaponDefinition, origin: Vector3f, direction: Vector3f) {
        val factor = damageFactor(character)
        val spec = def.projectile.scaledBy(factor)
        val go = spawn(spec.prefab)?.takeIf { spec.prefab.isNotBlank() } ?: GameObject("Projectile")
        if (go.getComponent<Transform>() == null) go.addComponent(Transform())
        val projectile = go.getComponent<ProjectileComponent>() ?: ProjectileComponent().also { go.addComponent(it) }
        projectile.damage = def.damageAt(0f) * factor
        projectile.damageType = def.damageType
        projectile.speed = spec.speed
        projectile.gravityScale = spec.gravityScale
        projectile.lifetime = spec.lifetime
        projectile.splashRadius = spec.splashRadius
        projectile.splashDamage = if (spec.splashDamage > 0f) spec.splashDamage else def.damage * factor
        projectile.splashImpulse = spec.splashImpulse
        projectile.owner = character
        projectile.weaponId = def.id
        projectile.age = 0f
        projectile.spec = spec
        projectile.position.set(muzzleOf(character, def, origin, direction))
        projectile.velocity.set(ProjectileMotion.lifted(direction, spec.liftDeg)).mul(spec.speed)
        ProjectileSystem.turnAhead(go, projectile.velocity)
        go.requireComponent<Transform>().translation.set(projectile.position)
        scene.addChild(go)
    }

    /** In front of the eye, or at it when something is that close: a grenade must not start behind the wall. */
    private fun muzzleOf(
        character: GameObject,
        def: WeaponDefinition,
        origin: Vector3f,
        direction: Vector3f,
    ): Vector3f {
        val muzzle = Vector3f(direction).mul(def.muzzleOffset).add(origin)
        val blocked = def.muzzleOffset > 0f && queries()?.raycast(origin, muzzle, ALL_LAYERS, bodyOf(character)) != null
        return if (blocked) Vector3f(origin) else muzzle
    }

    private fun bodyOf(go: GameObject): IPhysicsBody3D? =
        go.components.firstOrNull { it is IPhysicsBody3D } as? IPhysicsBody3D

    override fun write(save: SaveGame) {
        if (!attached) return
        val entries = ArrayList<SavedHolder>()
        holders.forEach { go ->
            val h = go.getComponent<WeaponHolderComponent>() ?: return@forEach
            val magazines = LinkedHashMap(h.magazines)
            h.states.forEach { (id, state) -> magazines[id] = state.magazine }
            entries += SavedHolder(go.guid, h.weapons.toList(), h.active, magazines)
        }
        save.put(SECTION, JSON.encodeToString(SavedWeapons.serializer(), SavedWeapons(entries)).toByteArray())
    }

    override fun read(save: SaveGame) {
        pendingSave = save
    }

    /** Weapons no longer defined are dropped; an unreadable section leaves the holders as they are. */
    private fun applySave(save: SaveGame) {
        val bytes = save[SECTION] ?: return
        val saved = runCatching {
            JSON.decodeFromString(SavedWeapons.serializer(), bytes.decodeToString())
        }.getOrNull() ?: return
        val byGuid = saved.holders.associateBy { it.guid }
        holders.forEach { go ->
            val h = go.getComponent<WeaponHolderComponent>() ?: return@forEach
            val entry = byGuid[go.guid] ?: return@forEach
            val owned = entry.weapons.filter { weapons[it] != null }
            val inHand = entry.weapons.getOrNull(entry.active)?.takeIf { weapons[it] != null }
            h.weapons.clear()
            h.weapons += owned
            h.active = inHand?.let { owned.indexOf(it) } ?: 0
            h.magazines.clear()
            entry.magazines.filterKeys { it in owned }.forEach { (id, rounds) ->
                val weapon = checkNotNull(weapons[id]) { "weapon '$id' is not defined" }
                h.magazines[id] = rounds.coerceIn(0, weapon.magazineSize)
            }
            h.states.clear()
        }
    }

    companion object {
        val SECTION = SaveSections.game("weapons")
        private const val EPSILON = 1e-8f
        private const val UP_LIMIT = 0.99f
        private const val TWO_PI = (2.0 * Math.PI).toFloat()
        private const val RESERVE_CAP = 1_000_000
        private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}

@Serializable
internal data class SavedHolder(
    val guid: String,
    val weapons: List<String>,
    val active: Int,
    val magazines: Map<String, Int>,
)

@Serializable
internal data class SavedWeapons(val holders: List<SavedHolder> = emptyList())
