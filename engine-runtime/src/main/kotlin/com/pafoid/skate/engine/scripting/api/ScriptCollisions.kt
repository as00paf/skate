package com.pafoid.skate.engine.scripting.api

import org.joml.Vector3f

/**
 * Physics events scripts receive through [ScriptEvents.on] (and project scripts through [ScriptHooks.on]), sent before
 * the scripts' next update. A collision is sent once per entity, so a handler sees it twice, once from each side; a
 * trigger event is sent once, for the trigger. The entities' own scripts also get contacts and triggers through
 * `onCollisionEnter`, `onCollisionExit`, `onTriggerEnter` and `onTriggerExit`.
 */
object ScriptPhysicsEvents {
    /** [ScriptCollision.self] started touching [ScriptCollision.other]; the payload is a [ScriptCollision]. */
    const val COLLISION = "physics.collision"

    /** [ScriptContact.self] stopped touching [ScriptContact.other]; not sent when either is destroyed. */
    const val COLLISION_ENDED = "physics.collision_ended"

    /** [ScriptContact.other] entered the trigger [ScriptContact.self]. */
    const val TRIGGER_ENTERED = "physics.trigger_entered"

    /** [ScriptContact.other] left the trigger [ScriptContact.self]. */
    const val TRIGGER_EXITED = "physics.trigger_exited"

    /**
     * A prop with a Destructible component broke; the payload is a [ScriptBreak]. Sent once per prop: not for its
     * debris breaking further, nor for a prop shown already broken by a loaded save.
     */
    const val BROKEN = "physics.fractured"
}

/** Two entities that started touching. Vectors are copies. */
interface ScriptCollision {
    /** The entity this report is for. */
    val self: ScriptEntity

    /** The entity [self] hit. */
    val other: ScriptEntity

    /** World-space contact point. */
    val point: Vector3f

    /** World-space contact normal, pointing away from [other] towards [self]. */
    val normal: Vector3f

    /** Strength of the hit in newton-seconds: 0 for a resting touch, larger the harder the hit. */
    val impulse: Float
}

/** Two entities whose contact or trigger overlap began or ended. */
interface ScriptContact {
    /** The entity this report is for: for trigger events, the trigger. */
    val self: ScriptEntity

    val other: ScriptEntity
}

/** A prop that broke. Vectors are copies. */
interface ScriptBreak {
    /**
     * The prop. It may have left the scene already, with its name, transform and components still readable; one that
     * keeps remains stays in the scene, hidden, until it is destroyed.
     */
    val target: ScriptEntity

    /** Who fired the shot or set off the blast, or the object [target] hit; null when nobody is known. */
    val attacker: ScriptEntity?

    /** World-space point of the hit that broke it. */
    val point: Vector3f

    /** Strength of the impact that broke it, in newton-seconds; 0 for damage. */
    val impulse: Float

    /** Its Destructible's `surface` (`wood`, `glass`, ...). */
    val surface: String
}
