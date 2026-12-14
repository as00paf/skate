package com.pafoid.skate.engine.ecs.components

/**
 * [POWERED] is limp on a backend without joint motors (Simple). [BLENDING] is not implemented and falls back to
 * [ANIMATED].
 */
enum class RagdollState { ANIMATED, RAGDOLL, BLENDING, POWERED }