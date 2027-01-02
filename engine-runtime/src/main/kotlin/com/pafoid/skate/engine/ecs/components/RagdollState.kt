package com.pafoid.skate.engine.ecs.components

/**
 * [POWERED] is limp on a backend without joint motors (Simple). [BLENDING] goes from where the
 * bones lie to the animation within [RagdollComponent.blendSeconds], then it is [ANIMATED].
 */
enum class RagdollState { ANIMATED, RAGDOLL, BLENDING, POWERED }