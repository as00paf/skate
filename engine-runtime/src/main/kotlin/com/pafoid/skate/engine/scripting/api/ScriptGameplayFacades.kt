package com.pafoid.skate.engine.scripting.api

import org.joml.Vector3f
import org.joml.Vector4f

/**
 * Facade of an entity's ragdoll (name "Ragdoll"): crash a character, then stand it back up. Its bones are built on the
 * first physics step of Play; switching before that applies once they exist.
 */
interface ScriptRagdoll {
    /**
     * `ANIMATED` (animation drives the bones), `RAGDOLL` (limp: physics drives them) or `POWERED` (limp, with joint
     * motors pulling toward the animation pose; plain limp on a physics backend without motors).
     */
    val state: String

    /** True in `RAGDOLL` and `POWERED`. */
    val limp: Boolean

    /** True once the physics system built the bones (first physics step of Play). */
    val bonesBuilt: Boolean

    /** Goes limp (`RAGDOLL`): the bones fall with their current motion. False when already limp. */
    fun goLimp(): Boolean

    /**
     * Goes limp with motors (`POWERED`): the body keeps reaching for its animation pose. False when already powered.
     */
    fun power(): Boolean

    /**
     * Back to `ANIMATED`: the animation drives the bones again, at the entity's own position (teleport its body first
     * to stand up where it fell). False when already animated.
     */
    fun recover(): Boolean
}

/**
 * Facade of a character that walks, traverses or swims (name "Character"): what it is doing now. Each value has an
 * event that tells when it changes, and `character.move_refused` tells why a move did not start.
 */
interface ScriptCharacter {
    /**
     * The traversal move: `NONE`, `VAULT`, `GRAB`, `HANG`, `SHIMMY`, `CLIMB_UP`, `DROP`, `STEP_UP`, `WALL_CLIMB`,
     * `LADDER`, `WALL_RUN`, `POLE`, `BARS`, `SWING`, `WALL_RUN_SIDE`, `JUMP_BACK`, `HOP` or
     * `GET_DOWN`.
     * Event `character.traversal`.
     */
    val traversal: String

    /**
     * `STAND`, `CROUCH`, `CRAWL`, `SLIDE` or `BALANCE` on foot; `STAND` in the air, in a traversal move, swimming and
     * riding. Event `character.posture`.
     */
    val posture: String

    /**
     * `NONE` out of the water, else `TREAD`, `SURFACE_SWIM`, `DIVE`, `UNDER_IDLE`, `UNDER_SWIM`, `SURFACING` or
     * `DIVE_IN`. Event `character.swim`.
     */
    val swim: String

    /**
     * True on the ground, on foot or riding; false in the air, on a slope too steep to stand on, in a traversal move
     * and while swimming. Event `character.grounded`.
     */
    val grounded: Boolean
}

/** Facade of an entity's Destructible (name "Destructible"). */
interface ScriptDestructible {
    /**
     * True once the prop broke, in this run or in the save it was loaded from; the event `physics.fractured`
     * ([ScriptPhysicsEvents.BROKEN]) follows a few steps later at most, when its pieces appear.
     */
    val broken: Boolean
}

/**
 * Facade of a particle emitter (name "ParticleEmitter"). Particles are simulated only while the scene runs (Play, an
 * exported game); they live in world space.
 *
 * The settings below keep the inspector's limits: any finite number, and 0 to 1 for a color. A number that is not
 * finite changes nothing. A color, a size, [gravity], [endSpeedScale], [lit] and [litBrightness] show on the live
 * particles too; speeds and lifetimes only on those spawned afterwards.
 */
interface ScriptParticleEmitter {
    /** True while the emitter emits (its burst and its rate); live particles may outlast it. */
    val isPlaying: Boolean

    /** Particles alive now. */
    val particleCount: Int

    /** Particles emitted per second while playing; negative, NaN or infinite values are ignored. */
    var emissionRate: Float

    /** RGBA at spawn, each 0 to 1. */
    var startColor: Vector4f

    /** RGBA at the end of a particle's life, each 0 to 1; it blends there from [startColor]. */
    var endColor: Vector4f

    /** Size at spawn (m). */
    var startSize: Float

    /** Size at the end of a particle's life (m). */
    var endSize: Float

    /** Lowest launch speed (m/s); each particle draws one between it and [speedMax]. */
    var speedMin: Float

    /** Highest launch speed (m/s). */
    var speedMax: Float

    /** Launch speed left at the end of a particle's life: 1 keeps it, 0 slows to a stop. */
    var endSpeedScale: Float

    /** Shortest life (s); each particle draws one between it and [lifetimeMax]. */
    var lifetimeMin: Float

    /** Longest life (s). */
    var lifetimeMax: Float

    /** World-space acceleration (m/s2); -y falls, +y rises. */
    var gravity: Vector3f

    /**
     * True lights the particles with the sun, sky and nearby lights, so dust and smoke darken at night. False (the
     * default) keeps their own colors, right for what glows.
     */
    var lit: Boolean

    /**
     * Multiplies the light of [lit] particles: 1 (the default) is as bright as white ground, above 1 stands out on
     * sunlit snow. No effect while [lit] is false; negative, NaN or infinite values are ignored.
     */
    var litBrightness: Float

    /** Starts emitting from the beginning (its own burst, then its rate), clearing live particles. */
    fun play()

    /** Stops emitting; live particles finish their lives. */
    fun stop()

    /** Removes every live particle at once. */
    fun clear()

    /**
     * Spawns [count] particles at once on the next particle update (a snow puff, sparks), without starting or
     * restarting emission. Capped by the emitter's max particles. False for a count under 1.
     */
    fun burst(count: Int): Boolean
}

/**
 * The scene's Cloud Layer (`ctx.scene.clouds`). A preset is `CLEAR_DAY`, `CLOUDY`, `FOGGY`, `SUNSET` or `NO_FOG`, in
 * any case; `NO_FOG` leaves the clouds as they are. The sky and the fog do not change with it. An unknown preset or a
 * NaN or infinite number changes nothing: false, with a warning in the console.
 */
interface ScriptClouds {
    /** How much of the sky is covered, 0 to 1; the value on the way during a transition. */
    val coverage: Float

    /** How thick the clouds are, 0 to 2; the value on the way during a transition. */
    val density: Float

    /** True while a [transitionTo] is under way. */
    val transitioning: Boolean

    /** The clouds of [preset], at once. */
    fun applyPreset(preset: String): Boolean

    /**
     * Eases the clouds to those of [preset] over [seconds] of game time, from what they are now; 0 or less is at once.
     * The last call wins.
     */
    fun transitionTo(preset: String, seconds: Float): Boolean

    /** Eases only [coverage] and [density], kept within 0 to 1 and 0 to 2, over [seconds] of game time. */
    fun transitionTo(coverage: Float, density: Float, seconds: Float): Boolean
}

/** Facade of a follow camera (name "FollowCamera"): the third-person camera orbiting a target. */
interface ScriptFollowCamera {
    /**
     * The entity it follows (looked up by name, so give it a unique name); null when none is found. Setting it eases
     * the camera over to the new target; setting null keeps the camera where it is.
     */
    var target: ScriptEntity?

    /** Orbit distance from the target (m); negative, NaN or infinite values are ignored. */
    var distance: Float

    /**
     * Vertical field of view in degrees, before [speedFov] and the player's own setting: the scene's until a script
     * sets it, kept within 1 to 170. A field of view the player picked in the options still counts: it widens or
     * narrows by as much as this does the scene's. NaN for a camera object without a camera.
     */
    var fov: Float

    /**
     * Vertical field of view in degrees the camera has now: [fov] with the [speedFov] reached so far and the player's
     * own setting. The camera moves after the scripts, so it is the last frame's. NaN for a camera object without a
     * camera.
     */
    val currentFov: Float

    /**
     * Degrees the camera is turned round its target, + to the right: 0 is its usual place, 180 looks back at the
     * target from the front. It turns at once; change it a little per frame to swing the camera round.
     */
    var yawOffset: Float

    /**
     * Degrees [fov] widens by when the target moves at [speedFovAt]; 0 turns it off. The speed is the horizontal
     * velocity of the target's physics body: a target moved by its position, or without a dynamic body, widens nothing.
     */
    var speedFov: Float

    /** Target speed (m/s) at which the whole [speedFov] is reached. */
    var speedFovAt: Float

    /** The view turns into a corner, to where the target will be heading in this many seconds; 0 turns it off. */
    var lookAhead: Float

    /** Most degrees the view turns for [lookAhead], 0 to 45. */
    var lookAheadMax: Float

    /** Farthest the camera falls behind a fast target, beyond [distance] (m); 0 for no limit. */
    var maxTrail: Float

    /** Shake left to play, 0 (none) to 1; it decays over time. */
    val trauma: Float

    /**
     * Adds [amount] (0 to 1) of shake trauma: 0.2 a bump, 0.5 a crash, 1 an explosion. Trauma is capped at 1. False
     * for a NaN, infinite or non-positive amount.
     */
    fun shake(amount: Float): Boolean
}

/** Facade of a mount rider (name "MountRider"): a character that gets on and off a mount (a board, a sled). */
interface ScriptMountRider {
    /** True while riding. A [mount] or [dismount] shows here after the next gameplay update. */
    val mounted: Boolean

    /** True while the mount is recalled and carried in hand. */
    val carried: Boolean

    /** The mount (the board, the sled) in the scene; null when the scene has none by that name. */
    val mountObject: ScriptEntity?

    /** Distance to the mount (m) as of the last gameplay update; NaN without a mount. */
    val distance: Float

    /**
     * Gets on at the next gameplay update, snapped onto the mount whatever the distance (a carried mount is thrown
     * down under the feet). False when already riding, the scene has no mount or the rider component is disabled.
     */
    fun mount(): Boolean

    /**
     * Gets off at the next gameplay update; the mount is left where it is. False when not riding or the rider component
     * is disabled.
     */
    fun dismount(): Boolean
}
