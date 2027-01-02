package com.pafoid.skate.engine.scripting.completion

/** The part of [Docs] for the types of `ScriptGameplayFacades.kt`. */
internal val GAMEPLAY_FACADE_DOCS = mapOf(
    "ScriptRagdoll.state" to
        "ANIMATED (animation drives the bones), RAGDOLL (limp) or POWERED (limp, motors pull toward the " +
        "animation pose).",
    "ScriptRagdoll.limp" to "True in RAGDOLL and POWERED.",
    "ScriptRagdoll.bonesBuilt" to "True once the physics system built the bones (first physics step of Play).",
    "ScriptRagdoll.goLimp" to
        "Goes limp (RAGDOLL): the bones fall with their current motion; false when already limp.",
    "ScriptRagdoll.power" to
        "Goes limp with motors (POWERED) reaching for the animation pose; false when already powered.",
    "ScriptRagdoll.recover" to
        "Back to ANIMATED at the entity's own position (teleport its body first); false when already " +
        "animated.",
    "ScriptCharacter.traversal" to
        "The traversal move: NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP, DROP, STEP_UP, WALL_CLIMB, LADDER, WALL_RUN, " +
        "POLE, BARS, SWING, WALL_RUN_SIDE, JUMP_BACK, HOP or GET_DOWN. The event character.traversal tells when it " +
        "changes.",
    "ScriptCharacter.posture" to
        "STAND, CROUCH, CRAWL, SLIDE or BALANCE on foot, else STAND. The event character.posture tells when it " +
        "changes.",
    "ScriptCharacter.swim" to
        "NONE out of the water, else TREAD, SURFACE_SWIM, DIVE, UNDER_IDLE, UNDER_SWIM, SURFACING or DIVE_IN. The " +
        "event character.swim tells when it changes.",
    "ScriptCharacter.grounded" to
        "True on the ground, on foot or riding; false in the air, in a traversal move and while swimming. The event " +
        "character.grounded tells when it changes.",
    "ScriptDestructible.broken" to
        "True once the prop broke, in this run or in the save it was loaded from. The event physics.fractured " +
        "tells when.",
    "ScriptBreak.target" to
        "The prop that broke (event physics.fractured); it may have left the scene, or stay hidden with its remains.",
    "ScriptBreak.attacker" to
        "Who fired the shot or set off the blast, or the object the prop hit; null when nobody is known.",
    "ScriptBreak.point" to "World-space point of the hit that broke it.",
    "ScriptBreak.impulse" to "Strength of the impact that broke it, in newton-seconds; 0 for damage.",
    "ScriptBreak.surface" to "The surface of its Destructible (wood, glass, ...).",
    "ScriptParticleEmitter.isPlaying" to "True while the emitter emits; live particles may outlast it.",
    "ScriptParticleEmitter.particleCount" to "Particles alive now.",
    "ScriptParticleEmitter.emissionRate" to
        "Particles per second while playing; negative, NaN or infinite values are ignored.",
    "ScriptParticleEmitter.startColor" to "RGBA at spawn, each 0 to 1; live particles change too.",
    "ScriptParticleEmitter.endColor" to
        "RGBA at the end of a life, each 0 to 1, blended from startColor; live particles change too.",
    "ScriptParticleEmitter.startSize" to "Size at spawn (m); live particles change too.",
    "ScriptParticleEmitter.endSize" to "Size at the end of a life (m); live particles change too.",
    "ScriptParticleEmitter.speedMin" to "Lowest launch speed (m/s) of new particles.",
    "ScriptParticleEmitter.speedMax" to "Highest launch speed (m/s) of new particles.",
    "ScriptParticleEmitter.endSpeedScale" to "Launch speed left at the end of a life: 1 keeps it, 0 slows to a stop.",
    "ScriptParticleEmitter.lifetimeMin" to "Shortest life (s) of new particles.",
    "ScriptParticleEmitter.lifetimeMax" to "Longest life (s) of new particles.",
    "ScriptParticleEmitter.gravity" to
        "World-space acceleration (m/s2); -y falls, +y rises; live particles change too.",
    "ScriptParticleEmitter.lit" to
        "Lights the particles with the scene's sun, sky and nearby lights; false keeps their own colors. " +
        "Live particles change too.",
    "ScriptParticleEmitter.litBrightness" to
        "Multiplies the light of lit particles: 1 is as bright as white ground, 2 stands out on sunlit snow; no " +
        "effect while lit is false. Negative, NaN or infinite values are ignored. Live particles change too.",
    "ScriptParticleEmitter.play" to
        "Starts emitting from the beginning (its burst, then its rate), clearing live particles.",
    "ScriptParticleEmitter.stop" to "Stops emitting; live particles finish their lives.",
    "ScriptParticleEmitter.clear" to "Removes every live particle at once.",
    "ScriptParticleEmitter.burst" to
        "Spawns count particles at once on the next particle update, without (re)starting emission; false " +
        "under 1.",
    "ScriptClouds.coverage" to "How much of the sky is covered, 0 to 1; the value on the way during a transition.",
    "ScriptClouds.density" to "How thick the clouds are, 0 to 2; the value on the way during a transition.",
    "ScriptClouds.transitioning" to "True while a transitionTo is under way.",
    "ScriptClouds.applyPreset" to
        "The clouds of CLEAR_DAY, CLOUDY, FOGGY, SUNSET or NO_FOG (no change), at once; false (warned) if " +
        "unknown.",
    "ScriptClouds.transitionTo" to
        "Eases the clouds to a preset, or to a coverage and density, over seconds of game time; false (warned) " +
        "for bad input.",
    "ScriptFollowCamera.target" to
        "Entity it follows (by name; give it a unique one), or null; setting it eases over to the new target.",
    "ScriptFollowCamera.distance" to
        "Orbit distance from the target (m); negative, NaN or infinite values are ignored.",
    "ScriptFollowCamera.fov" to
        "Vertical field of view (degrees, 1 to 170) before speedFov; one the player picked in the options widens " +
        "or narrows by as much.",
    "ScriptFollowCamera.currentFov" to
        "Vertical field of view (degrees) the camera has now: fov with speedFov's widening and the player's " +
        "choice; read-only.",
    "ScriptFollowCamera.yawOffset" to
        "Degrees the camera is turned round its target, + to the right: 180 looks back, 0 is its usual place.",
    "ScriptFollowCamera.speedFov" to
        "Degrees the view widens by when the target's body moves at speedFovAt; 0 = off. A target moved by " +
        "position widens nothing.",
    "ScriptFollowCamera.speedFovAt" to "Target speed (m/s) at which the whole speedFov is reached.",
    "ScriptFollowCamera.lookAhead" to
        "The view turns into a corner, to where the target heads in this many seconds; 0 = off.",
    "ScriptFollowCamera.lookAheadMax" to "Most degrees the view turns for lookAhead, 0 to 45.",
    "ScriptFollowCamera.maxTrail" to
        "Farthest the camera falls behind a fast target, beyond distance (m); 0 = no limit.",
    "ScriptFollowCamera.trauma" to "Shake left to play, 0 to 1; decays over time.",
    "ScriptFollowCamera.shake" to
        "Adds 0..1 shake trauma (0.2 a bump, 0.5 a crash, 1 an explosion), capped at 1; false for a " +
        "non-positive amount.",
    "ScriptMountRider.mounted" to
        "True while riding; mount() and dismount() show here after the next gameplay update.",
    "ScriptMountRider.carried" to "True while the mount is recalled and carried in hand.",
    "ScriptMountRider.mountObject" to
        "The mount (board, sled) in the scene, or null when the scene has none by that name.",
    "ScriptMountRider.distance" to "Distance to the mount (m) as of the last gameplay update; NaN without a mount.",
    "ScriptMountRider.mount" to
        "Gets on at the next gameplay update, snapped onto the mount whatever the distance; false when riding, " +
        "no mount or MountRider disabled.",
    "ScriptMountRider.dismount" to
        "Gets off at the next gameplay update, leaving the mount where it is; false when not " +
        "riding or MountRider disabled.",
    "ScriptVehicleDriver.skill" to "0 to 1: how much of the tyres' grip it uses, and how much throttle.",
    "ScriptVehicleDriver.driving" to "False: brakes and stands still, for a start grid or after the finish.",
    "ScriptVehicleDriver.path" to
        "The entity with the DrivingPath, found by its name; null: the path nearest to the vehicle. Reads the one it " +
        "follows.",
    "ScriptVehicleDriver.lap" to
        "Times it has crossed the path's first point; set it to 0 to start the race again, after moving the vehicle " +
        "back to the grid.",
    "ScriptVehicleDriver.distance" to "Metres along the path from its first point, after the last physics step.",
    "ScriptVehicleDriver.putBack" to
        "Puts the vehicle back on the path where it last drove on it, at rest, once no other vehicle is within 6 m; " +
        "false without a path or when disabled.",
    "ScriptDrivingPath.length" to
        "Metres from the first point to the last, or once round a loop; 0 with too few points.",
    "ScriptDrivingPath.distanceAt" to
        "Metres along the path of the place nearest to position; null with too few points.",
    "ScriptDrivingPath.pointAt" to
        "The point at distance, offset (default 0) metres to the right of the line. A loop comes round again: -8 is " +
        "8 m before its first point. Null with too few points.",
    "ScriptDrivingPath.directionAt" to
        "The way the path goes at distance, level and one metre long; null with too few points.",
)
