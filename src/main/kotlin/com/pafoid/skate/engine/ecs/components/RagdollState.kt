package com.pafoid.skate.engine.ecs.components

/**
 * How a ragdoll's bones move. [ANIMATED]: bodies follow the animation (kinematic). [RAGDOLL]: limp, bodies simulated.
 * [POWERED] (PHY-19b): bodies simulated, joint motors pull them toward the animation pose; limp on a backend without
 * joint motors (Simple). [BLENDING]: not implemented yet, falls back to [ANIMATED].
 */
enum class RagdollState { ANIMATED, RAGDOLL, BLENDING, POWERED }