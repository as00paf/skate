package com.pafoid.skate.engine.physics3d.cloth

import com.pafoid.skate.engine.ecs.components.Range
import kotlinx.serialization.Serializable

@Serializable
enum class ClothShape { CYLINDER, PLANE }

@Serializable
enum class ClothWeightSource { HEIGHT_CUT, VERTEX_COLOR_R }

/**
 * Inline on equipment items and cloth components. Compliances are XPBD compliances (inverse stiffness, 0 = rigid);
 * distances are in metres. Iterations and sub-steps are halved by [ClothSolver.lowQuality].
 */
@Serializable
data class ClothProfile(
    @field:Range(min = 2.0, max = 32.0) var rows: Int = 3,
    @field:Range(min = 1.0, max = 32.0) var columns: Int = 8,
    var shape: ClothShape = ClothShape.CYLINDER,
    var freeBelowBone: String = "Hips",
    @field:Range(step = 0.005) var freeBelowOffset: Float = 0.05f,
    @field:Range(min = 0.0, step = 0.005) var blendBand: Float = 0.08f,
    var weightSource: ClothWeightSource = ClothWeightSource.HEIGHT_CUT,
    var pinBones: List<String> = emptyList(),
    var colliderBones: List<String> = listOf("Hips", "Spine", "LeftUpLeg", "RightUpLeg"),
    @field:Range(min = 0.0, step = 0.005) var maxDistanceTop: Float = 0.02f,
    @field:Range(min = 0.0, step = 0.005) var maxDistanceBottom: Float = 0.25f,
    /** How far a [ClothShape.CYLINDER] particle may sink toward the body from its animated position; 0 = not at all. */
    @field:Range(min = 0.0, step = 0.005) var maxInset: Float = 0.25f,
    @field:Range(min = 0.0, step = 0.005) var stretchCompliance: Float = 0f,
    @field:Range(min = 0.0, step = 0.01) var shearCompliance: Float = 0.2f,
    @field:Range(min = 0.0, step = 0.01) var bendCompliance: Float = 0.1f,
    /** Share of the velocity relative to the wearer lost per 1/60 s. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01) var damping: Float = 0.05f,
    @field:Range(min = 0.0, step = 0.05) var drag: Float = 1f,
    @field:Range(min = 0.0, step = 0.05) var lift: Float = 0.3f,
    @field:Range(min = 0.0, step = 0.05) var windScale: Float = 1f,
    /** Share of the wearer's motion the free particles feel: 1 is physical, 0 moves them rigidly with the wearer. */
    @field:Range(min = 0.0, max = 1.0, step = 0.01) var inertiaScale: Float = 0.6f,
    /** A target that moves farther than this in one frame snaps the cloth to the animated pose. */
    @field:Range(min = 0.0, step = 0.1) var resetDistance: Float = 2f,
    @field:Range(min = 0.0, step = 1.0) var simulateDistance: Float = 25f,
    /** Kilograms, spread evenly over the particles. */
    @field:Range(min = 0.001, step = 0.05) var mass: Float = 0.6f,
    @field:Range(min = 1.0, max = 32.0) var iterations: Int = 4,
    @field:Range(min = 1.0, max = 16.0) var subSteps: Int = 2,
    /** m/s, relative to the wearer; stops one bad frame from exploding the cloth. */
    @field:Range(min = 0.0, step = 0.5) var maxParticleSpeed: Float = 20f,
    /** Coulomb coefficient on body capsules: a sub-step cancels at most this times the penetration of sliding. */
    @field:Range(min = 0.0, step = 0.05) var friction: Float = 0.3f,
    @field:Range(min = 0.0, step = 0.005) var collisionMargin: Float = 0.01f,
)
