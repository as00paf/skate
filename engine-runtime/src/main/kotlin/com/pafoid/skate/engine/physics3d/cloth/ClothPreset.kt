package com.pafoid.skate.engine.physics3d.cloth

/**
 * Starting points for a [ClothProfile]. Garment presets name the bones of a humanoid rig (Mixamo names, with or without
 * their prefix); [FLAG] needs no rig.
 */
enum class ClothPreset(private val build: () -> ClothProfile) {
    /** Heavy cloth that opens from the chest down and stays close to the body. */
    JACKET({
        ClothProfile(
            rows = 4,
            freeBelowBone = "Spine1",
            freeBelowOffset = 0f,
            maxDistanceBottom = 0.12f,
            maxInset = 0f,
            stretchCompliance = 0.03f,
            shearCompliance = 1f,
            bendCompliance = 1f,
            drag = 4f,
            mass = 0.3f,
        )
    }),

    /** Light cloth of which only the hem moves. */
    SHIRT({
        ClothProfile(
            freeBelowOffset = 0.08f,
            maxDistanceBottom = 0.08f,
            maxInset = 0f,
            stretchCompliance = 0.01f,
            shearCompliance = 1f,
            bendCompliance = 2f,
            drag = 3f,
            mass = 0.15f,
        )
    }),

    /** A sheet hanging from the upper back, kept out of the legs. */
    CAPE({
        ClothProfile(
            rows = 7,
            columns = 5,
            shape = ClothShape.PLANE,
            freeBelowBone = "Spine2",
            colliderBones = listOf(
                "Hips", "Spine", "Spine1", "Spine2", "LeftUpLeg", "RightUpLeg", "LeftLeg", "RightLeg",
            ),
            maxDistanceBottom = 2f,
        )
    }),

    /** A wide tube from the hips down that swings around the legs. */
    SKIRT({
        ClothProfile(
            rows = 5,
            columns = 12,
            freeBelowOffset = 0f,
            colliderBones = listOf("Hips", "LeftUpLeg", "RightUpLeg", "LeftLeg", "RightLeg"),
            maxDistanceBottom = 0.4f,
            maxInset = 0.05f,
            stretchCompliance = 0.01f,
            shearCompliance = 0.5f,
            bendCompliance = 0.5f,
            drag = 2f,
            mass = 0.35f,
        )
    }),

    /** A sheet pinned along one edge that flies far from its rest pose. */
    FLAG({
        ClothProfile(
            rows = 5,
            shape = ClothShape.PLANE,
            colliderBones = emptyList(),
            maxDistanceTop = 0f,
            maxDistanceBottom = 10f,
            inertiaScale = 1f,
            mass = 0.4f,
        )
    }),
    ;

    /** A new profile, free to edit. */
    fun profile(): ClothProfile = build()
}
