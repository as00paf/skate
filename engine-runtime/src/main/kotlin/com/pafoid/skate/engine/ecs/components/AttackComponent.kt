package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.DamageTypes
import com.pafoid.skate.engine.input.InputActionRef
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.jvm.Transient as JvmTransient

/**
 * A character with several attacks has one per child object. The character (the nearest object up the hierarchy with
 * an Input State or a physics body) is then the attacker: its input fires them, and they never hurt it.
 */
@Serializable
@Suppress("LongParameterList")
class AttackComponent(
    var kind: AttackKind = AttackKind.MELEE,
    @InputActionRef var actionId: String = "",
    /** Seconds; 0: only on the action. */
    @Range(min = 0.0, max = 60.0) var interval: Float = 0f,
    /** Seconds. */
    @Range(min = 0.0, max = 10.0) var cooldown: Float = 0.4f,
    @Range(min = 0.0, max = 10000.0) var damage: Float = 10f,
    var damageType: String = DamageTypes.PHYSICAL,
    /** Metres. */
    @Range(min = 0.0, max = 500.0) var range: Float = 1.5f,
    /** Metres. */
    @Range(min = 0.01, max = 50.0) var radius: Float = 0.4f,
    /** Metres above the object's origin. */
    @Range(min = -10.0, max = 10.0) var height: Float = 1.2f,
    /** Metres; negative: the kind's (`Combat.loudness`). */
    @Range(min = -1.0, max = 200.0) var loudness: Float = -1f,
    /** Sound of each attack; empty: the built-in one of its [kind], `none`: silent. */
    @field:AssetRef(AssetFolder.SOUNDS) var attackClip: String = "",
    /** Sound where it hits something it damages; empty: built-in, by what it hits, `none`: silent. */
    @field:AssetRef(AssetFolder.SOUNDS) var hitClip: String = "",
) : Component() {
    @Transient @JvmTransient var cooldownLeft = 0f

    @Transient @JvmTransient var intervalLeft = 0f
}
