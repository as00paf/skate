package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.weapons.AmmoChanged
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDryFire
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadFinished
import com.pafoid.skate.engine.gameplay.weapons.WeaponReloadStarted
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponAudioTest {
    private val events = EventSystem()
    private val audio = WeaponAudio { null }.also { it.listen(events) }
    private val config = WeaponAudioConfig()
    private val holder = GameObject("Shooter").addComponent(Transform(Vector3f(2f, 0f, 0f)))
        .addComponent(WeaponHolderComponent(eyeHeight = 1.5f))

    private fun setOf(clips: List<String>) =
        clips.map { it.substringAfterLast('/').substringBeforeLast('_') }.distinct().single()

    private fun drained() = audio.drain(config, Vector3f())

    private fun shot(by: GameObject = holder) = WeaponCue(WeaponSoundKind.SHOT, "rifle", Vector3f(), holder = by)

    @Test
    fun BuiltInShot_FollowsTheKindOfWeapon() {
        fun set(weapon: WeaponDefinition?) = setOf(WeaponSounds.clips(weapon, WeaponSoundKind.SHOT))
        assertEquals("shot", set(null))
        assertEquals("shot", set(WeaponDefinition("pistol")))
        assertEquals("shotgun", set(WeaponDefinition("shotgun", pellets = 8)))
        assertEquals("launcher", set(WeaponDefinition("launcher", kind = WeaponKind.PROJECTILE)))
    }

    @Test
    fun BuiltInImpact_FollowsTheSurface() {
        val expected = mapOf(
            "wood" to "impact_wood", "plywood" to "impact_wood", "metal" to "impact_metal", "coping" to "impact_metal",
            "concrete" to "impact_stone", "marshmallow" to "impact_stone", "ice" to "impact_glass",
            "grass" to "impact_soft", "Snow" to "impact_soft", "" to "impact_body",
        )
        val heard = expected.keys.associateWith { setOf(WeaponSounds.clips(null, WeaponSoundKind.IMPACT, it)) }
        assertEquals(expected, heard)
    }

    @Test
    fun OwnSounds_ReplaceTheBuiltIn_TheClosestSurfaceFirst_AndNoneMutes() {
        val weapon = WeaponDefinition(
            "pistol",
            sounds = mapOf(
                "shot" to "bang.wav", "dryFire" to "none", "reload" to " ", "impact" to "any.wav",
                "impact.metal" to "metal.wav", "impact.coping" to "coping.wav",
            ),
        )
        fun clips(kind: WeaponSoundKind, surface: String = "") = WeaponSounds.clips(weapon, kind, surface)
        assertEquals(listOf("bang.wav"), clips(WeaponSoundKind.SHOT))
        assertEquals(emptyList<String>(), clips(WeaponSoundKind.DRY_FIRE))
        assertEquals("reload", setOf(clips(WeaponSoundKind.RELOAD)))
        assertEquals(listOf("coping.wav"), clips(WeaponSoundKind.IMPACT, "coping"))
        assertEquals(listOf("metal.wav"), clips(WeaponSoundKind.IMPACT, "steel"))
        assertEquals(listOf("any.wav"), clips(WeaponSoundKind.IMPACT, "wood"))
        assertEquals("explosion", setOf(clips(WeaponSoundKind.EXPLOSION)))
    }

    @Test
    fun Reload_ARoundByRoundOneIsHeardPerRound_AndShotsAreNot() {
        events.publish(AmmoChanged(holder, "shotgun", 5, 10))
        events.publish(WeaponReloadStarted(holder, "shotgun", 0.5f))
        events.publish(AmmoChanged(holder, "shotgun", 1, 9))
        events.publish(WeaponReloadFinished(holder, "shotgun", 2))
        events.publish(AmmoChanged(holder, "shotgun", 2, 8))
        val expected = listOf(WeaponSoundKind.RELOAD, WeaponSoundKind.RELOAD, WeaponSoundKind.RELOAD_END)
        assertEquals(expected, drained().map { it.kind })
    }

    @Test
    fun Handling_IsHeardAtTheEye_AndMovesWithTheHolder() {
        events.publish(WeaponDryFire(holder, "pistol"))
        val cue = drained().single()
        assertEquals(Vector3f(2f, 1.5f, 0f), cue.position)
        holder.addComponent(Transform(Vector3f(5f, 0f, 1f)))
        cue.follow()
        assertEquals(Vector3f(5f, 1.5f, 1f), cue.position)
    }

    @Test
    fun Impact_OnABreakablePropUsesItsSurface_AndACharacterHasNone() {
        val crate = GameObject("Crate").addComponent(DestructibleComponent(surface = "wood"))
        events.publish(WeaponImpact(holder, "pistol", crate, Vector3f(), Vector3f(), "concrete"))
        events.publish(WeaponImpact(holder, "pistol", holder, Vector3f(), Vector3f(), ""))
        assertEquals(listOf("wood", ""), drained().map { it.surface })
    }

    private fun attack(kind: AttackKind, own: String = "", hit: String = "") =
        AttackRequest(holder, kind, Vector3f(2f, 1.2f, 0f), Vector3f(0f, 0f, 1f), 10f, attackClip = own, hitClip = hit)

    @Test
    fun Attack_IsHeardWhereItStarts_ItsHitWhereItLands_AndOtherHitsAreNot() {
        val crate = GameObject("Crate").addComponent(DestructibleComponent(surface = "wood"))
        val landed = Vector3f(2f, 1f, 1f)
        val expected = mapOf(
            AttackKind.MELEE to listOf("swing", "punch", "impact_wood"),
            AttackKind.RANGED to listOf("shot", "impact_body", "impact_wood"),
            AttackKind.AREA to listOf("slam", "impact_body", "impact_wood"),
        )
        val heard = AttackKind.entries.associateWith { kind ->
            val attack = attack(kind)
            events.publish(attack)
            listOf(GameObject("Player"), crate).forEach {
                events.publish(HitEvent(holder, it, 10f, point = landed, attack = attack))
            }
            events.publish(HitEvent(holder, crate, 10f, point = landed))
            val cues = drained()
            assertEquals(listOf(attack.origin, landed, landed), cues.map { it.position })
            cues.map { audio.clip(it) }.map { setOf(listOf(it)) }
        }
        assertEquals(expected, heard)
    }

    @Test
    fun Attack_OwnClipsReplaceTheBuiltIn_AndNoneMutes() {
        fun clips(attack: AttackRequest, kind: WeaponSoundKind) = WeaponSounds.clips(attack, kind)
        val own = attack(AttackKind.MELEE, own = "claw.wav", hit = "None")
        assertEquals(listOf("claw.wav"), clips(own, WeaponSoundKind.SWING))
        assertEquals(emptyList<String>(), clips(own, WeaponSoundKind.IMPACT))
        assertEquals(emptyList<String>(), clips(attack(AttackKind.RANGED, own = "none"), WeaponSoundKind.SHOT))
    }

    @Test
    fun Drain_DropsWhatIsOutOfReachAndTheRestOfABurst() {
        val far = Vector3f(config.impact.maxDistance + 1f, 0f, 0f)
        events.publish(WeaponImpact(holder, "shotgun", null, far, Vector3f(), "metal"))
        assertTrue(drained().isEmpty())
        repeat(8) { events.publish(WeaponImpact(holder, "shotgun", null, Vector3f(), Vector3f(), "metal")) }
        assertEquals(config.impact.maxPerFrame, drained().size)
        assertTrue(drained().isEmpty(), "the rest is dropped, not delayed")
    }

    @Test
    fun Room_AHoldersNextShotCutsItsOldest() {
        repeat(config.maxShotsPerHolder) { audio.started(it, shot()) }
        assertEquals(WeaponAudio.Room(true, 0), audio.room(shot(), config, 0f) { 1f })
        assertEquals(WeaponAudio.Room(true), audio.room(shot(GameObject("Other")), config, 1f) { 1f })
        audio.ended(0)
        assertEquals(WeaponAudio.Room(true), audio.room(shot(), config, 1f) { 1f })
    }

    @Test
    fun Room_AtTheLimitTheQuietestGivesWay_OrTheNewOneIsDropped() {
        repeat(config.shot.maxVoices) { audio.started(it, shot(GameObject("Shooter $it"))) }
        val gainOf = { key: Int -> if (key == 4) 0.2f else 0.8f }
        assertEquals(WeaponAudio.Room(true, 4), audio.room(shot(), config, 0.5f, gainOf))
        assertFalse(audio.room(shot(), config, 0.1f, gainOf).granted)
    }
}
