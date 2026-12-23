package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import com.pafoid.skate.engine.gameplay.weapons.WeaponSwitched
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import java.util.concurrent.ConcurrentLinkedQueue

/** [key] names the clip in [WeaponDefinition.sounds]. */
enum class WeaponSoundKind(val key: String) {
    SHOT("shot"),
    DRY_FIRE("dryFire"),

    /** When a reload starts, and for each round of a weapon loaded round by round. */
    RELOAD("reload"),
    RELOAD_END("reloadEnd"),

    /** `impact.<surface>` names the clip of one surface. */
    IMPACT("impact"),
    EXPLOSION("explosion"),
    ;

    /** Dry fire and reloads share one level and its limits. */
    internal val group: WeaponSoundKind get() = if (this == DRY_FIRE || this == RELOAD_END) RELOAD else this
}

/** [maxVoices] sound at once; one more replaces the quietest. Nothing starts beyond [maxDistance]. */
data class WeaponSoundLevel(
    val volume: Float,
    val minDistance: Float,
    val maxDistance: Float,
    val priority: Int,
    val maxPerFrame: Int,
    val maxVoices: Int,
)

/** All on the SFX bus, in 3D. The limits leave a third of [DEFAULT_MAX_VOICES] to everything else in a firefight. */
data class WeaponAudioConfig(
    val enabled: Boolean = true,
    val shot: WeaponSoundLevel = WeaponSoundLevel(1f, 8f, 150f, 95, maxPerFrame = 4, maxVoices = 8),
    /** Dry fire and reloads. */
    val handling: WeaponSoundLevel = WeaponSoundLevel(0.5f, 1.5f, 25f, 75, maxPerFrame = 3, maxVoices = 4),
    val impact: WeaponSoundLevel = WeaponSoundLevel(0.6f, 3f, 50f, 65, maxPerFrame = 3, maxVoices = 6),
    val explosion: WeaponSoundLevel = WeaponSoundLevel(1f, 12f, 250f, 110, maxPerFrame = 2, maxVoices = 3),
    /** Shots of one holder that ring at once; the next one cuts the oldest. */
    val maxShotsPerHolder: Int = 3,
    /** Each sound's pitch is off by up to this share, so automatic fire does not sound like a loop. */
    val pitchVariation: Float = 0.05f,
) {
    fun level(kind: WeaponSoundKind): WeaponSoundLevel = when (kind) {
        WeaponSoundKind.SHOT -> shot
        WeaponSoundKind.DRY_FIRE, WeaponSoundKind.RELOAD, WeaponSoundKind.RELOAD_END -> handling
        WeaponSoundKind.IMPACT -> impact
        WeaponSoundKind.EXPLOSION -> explosion
    }
}

/** The built-in sets, and which clips a weapon plays. */
object WeaponSounds {
    const val ROOT = "engine:Sounds/Weapons"

    /** In [WeaponDefinition.sounds]: silent, instead of the built-in set. */
    const val MUTED = "none"

    /** The impact set of a character, which has no surface. */
    const val BODY = "body"
    private const val SOFT = "soft"
    private const val STONE = "stone"

    private val SOFT_SURFACES = setOf("grass", "dirt", "sand", "snow", "mud", "carpet", "water")

    private val COUNTS = mapOf(
        "shot" to 3, "shotgun" to 2, "launcher" to 2, "dry_fire" to 1, "reload" to 2, "reload_end" to 1,
        "impact_wood" to 3, "impact_metal" to 3, "impact_stone" to 3, "impact_glass" to 3, "impact_soft" to 3,
        "impact_body" to 3, "explosion" to 3,
    )

    val EXPLOSIONS: List<String> = builtIn("explosion")

    /** Every built-in file, for packing exports. */
    val ALL: List<String> = COUNTS.keys.flatMap(::builtIn)

    private fun builtIn(set: String): List<String> =
        List(COUNTS.getValue(set)) { i -> "$ROOT/${set}_${(i + 1).toString().padStart(2, '0')}.wav" }

    /** The material [surface] sounds like: blank is a [BODY], an unknown one is stone. */
    fun material(surface: String): String {
        val key = surface.trim().lowercase()
        return when (key) {
            "" -> BODY
            in SOFT_SURFACES -> SOFT
            else -> DestructionSounds.find(key) ?: STONE
        }
    }

    /**
     * [weapon]'s own clip, else the built-in set; empty when it is [MUTED]. An impact looks for its surface, then the
     * material it sounds like, then any impact.
     */
    fun clips(weapon: WeaponDefinition?, kind: WeaponSoundKind, surface: String = ""): List<String> {
        val keys = when (kind) {
            WeaponSoundKind.IMPACT ->
                listOf(surface.trim().lowercase(), material(surface)).map { "${kind.key}.$it" } + kind.key
            else -> listOf(kind.key)
        }
        val own = keys.firstNotNullOfOrNull { weapon?.sounds?.get(it)?.trim()?.ifEmpty { null } }
        return when {
            own == null -> builtIn(builtInSet(weapon, kind, surface))
            own.equals(MUTED, ignoreCase = true) -> emptyList()
            else -> listOf(own)
        }
    }

    private fun builtInSet(weapon: WeaponDefinition?, kind: WeaponSoundKind, surface: String) = when (kind) {
        WeaponSoundKind.SHOT -> when {
            weapon?.kind == WeaponKind.PROJECTILE -> "launcher"
            weapon != null && weapon.pellets > 1 -> "shotgun"
            else -> "shot"
        }
        WeaponSoundKind.DRY_FIRE -> "dry_fire"
        WeaponSoundKind.RELOAD -> "reload"
        WeaponSoundKind.RELOAD_END -> "reload_end"
        WeaponSoundKind.IMPACT -> "impact_${material(surface)}"
        WeaponSoundKind.EXPLOSION -> "explosion"
    }
}

/** One sound to start at [position]; with a [holder] it moves along, so a runner does not leave his shots behind. */
class WeaponCue(
    val kind: WeaponSoundKind,
    val weaponId: String,
    val position: Vector3f,
    val surface: String = "",
    val holder: GameObject? = null,
) {
    private val offset: Vector3f? = holder?.let { Vector3f(position).sub(it.worldPosition) }

    fun follow() {
        if (holder == null || offset == null || holder.isDead) return
        position.set(holder.worldPosition).add(offset)
    }
}

/**
 * Turns weapon events into [WeaponCue]s and keeps their voices within the [WeaponAudioConfig] limits. It holds no
 * audio device: `AudioSystem` starts what [drain] returns and reports it with [started] and [ended].
 */
class WeaponAudio(private val weapons: (String) -> WeaponDefinition?) {
    /** [victim] is the voice to stop first. */
    data class Room(val granted: Boolean, val victim: Int? = null)

    private val pending = ConcurrentLinkedQueue<WeaponCue>()
    private val reloading = HashSet<GameObject>()
    private val playing = LinkedHashMap<Int, WeaponCue>()
    private val picker = ClipPicker()

    val isIdle: Boolean get() = pending.isEmpty() && playing.isEmpty()
    val voices: Set<Int> get() = playing.keys

    fun listen(events: EventSystem) {
        events.subscribe<WeaponFired> {
            pending += WeaponCue(WeaponSoundKind.SHOT, it.weaponId, Vector3f(it.origin), holder = it.holder)
        }
        events.subscribe<WeaponDryFire> { handling(WeaponSoundKind.DRY_FIRE, it.weaponId, it.holder) }
        events.subscribe<WeaponReloadStarted> {
            reloading += it.holder
            handling(WeaponSoundKind.RELOAD, it.weaponId, it.holder)
        }
        events.subscribe<AmmoChanged> {
            if (it.holder in reloading) handling(WeaponSoundKind.RELOAD, it.weaponId, it.holder)
        }
        events.subscribe<WeaponReloadFinished> {
            reloading -= it.holder
            handling(WeaponSoundKind.RELOAD_END, it.weaponId, it.holder)
        }
        events.subscribe<WeaponSwitched> { reloading -= it.holder }
        events.subscribe<WeaponImpact> {
            val prop = it.target?.getComponent<DestructibleComponent>()?.surface.orEmpty()
            val surface = if (it.surface.isBlank()) "" else prop.ifBlank { it.surface }
            pending += WeaponCue(WeaponSoundKind.IMPACT, it.weaponId, Vector3f(it.point), surface)
        }
        events.subscribe<Exploded> {
            pending += WeaponCue(WeaponSoundKind.EXPLOSION, it.weaponId, Vector3f(it.point), it.surface)
        }
    }

    private fun handling(kind: WeaponSoundKind, weaponId: String, holder: GameObject) {
        val height = holder.getComponent<WeaponHolderComponent>()?.eyeHeight ?: 0f
        pending += WeaponCue(kind, weaponId, holder.worldPosition.add(0f, height, 0f), holder = holder)
    }

    /** What to start this frame: within reach of [listener] and at most `maxPerFrame` of each level. */
    fun drain(config: WeaponAudioConfig, listener: Vector3f): List<WeaponCue> {
        val cues = generateSequence { pending.poll() }
            .filter { it.position.distance(listener) <= config.level(it.kind).maxDistance }.toList()
        return cues.groupBy { it.kind.group }.flatMap { (kind, group) -> group.take(config.level(kind).maxPerFrame) }
    }

    fun clip(cue: WeaponCue): String {
        val clips = WeaponSounds.clips(weapons(cue.weaponId), cue.kind, cue.surface)
        return picker.pick(clips.hashCode(), "", clips)
    }

    /** Whether [cue] may play at [gain]; [gainOf] is a playing voice's current gain. */
    fun room(cue: WeaponCue, config: WeaponAudioConfig, gain: Float, gainOf: (Int) -> Float): Room {
        val level = config.level(cue.kind)
        val same = playing.filterValues { it.kind.group == cue.kind.group }.keys
        val own = same.filter { cue.kind == WeaponSoundKind.SHOT && playing[it]?.holder === cue.holder }
        val quietest = same.minByOrNull(gainOf)
        return when {
            own.isNotEmpty() && own.size >= config.maxShotsPerHolder -> Room(true, own.first())
            same.size < level.maxVoices -> Room(true)
            quietest == null || gainOf(quietest) > gain -> Room(false)
            else -> Room(true, quietest)
        }
    }

    fun started(key: Int, cue: WeaponCue) {
        playing[key] = cue
    }

    fun ended(key: Int) {
        playing.remove(key)
    }

    fun followHolders() = playing.values.forEach(WeaponCue::follow)

    /** Drops what waits and forgets every voice; the caller stops them. */
    fun clear() {
        pending.clear()
        reloading.clear()
        playing.clear()
    }
}
