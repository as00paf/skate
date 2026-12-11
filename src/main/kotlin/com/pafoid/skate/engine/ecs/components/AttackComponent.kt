package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.input.InputActionRef
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * An attack an object can make (GPL-28, GPL-24 §4.3); `CombatSystem` turns it into an `AttackRequest`. It fires when
 * its [actionId] is pressed on the character's Input State (Local source only, so a character attacks while you
 * control it) and, when [interval] is above 0, by itself every [interval] seconds (a turret, a trap). The attack starts
 * [height] above the object's origin, aimed along its forward (+Z).
 *
 * An object has one; a character with several attacks has one per child object. The character (the nearest object up
 * the hierarchy with an Input State or a physics body) is then the attacker: its input fires them, and they never
 * hurt it.
 */
@Serializable
class AttackComponent(
    var kind: AttackKind = AttackKind.MELEE,
    @InputActionRef var actionId: String = "",
    /** Seconds between attacks made by itself; 0: only on the action. */
    @Range(min = 0.0, max = 60.0) var interval: Float = 0f,
    /** Seconds after an attack before the next one. */
    @Range(min = 0.0, max = 10.0) var cooldown: Float = 0.4f,
    @Range(min = 0.0, max = 10000.0) var damage: Float = 10f,
    var damageType: String = DamageTypes.PHYSICAL,
    /** Reach of a melee swing or a shot (m). */
    @Range(min = 0.0, max = 500.0) var range: Float = 1.5f,
    /** Radius of a melee swing's capsule or of an area attack (m). */
    @Range(min = 0.01, max = 50.0) var radius: Float = 0.4f,
    /** Height of the attack's start above the object's origin (m). */
    @Range(min = -10.0, max = 10.0) var height: Float = 1.2f,
    /** How far its noise carries for AIs' hearing (m); negative: the kind's (`Combat.loudness`). */
    @Range(min = -1.0, max = 200.0) var loudness: Float = -1f,
) : Component() {
    /** Seconds until the next attack may start. */
    @Transient @kotlin.jvm.Transient var cooldownLeft = 0f

    /** Seconds until the next attack made by itself. */
    @Transient @kotlin.jvm.Transient var intervalLeft = 0f
}
