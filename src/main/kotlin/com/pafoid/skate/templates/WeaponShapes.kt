package com.pafoid.skate.templates

import org.joml.Vector3f

internal object WeaponShapes {
    private const val SIDES = 14

    private val STEEL = Vector3f(0.16f, 0.17f, 0.19f)
    private val DARK = Vector3f(0.07f, 0.07f, 0.08f)
    private val WALNUT = Vector3f(0.33f, 0.18f, 0.09f)
    private val OLIVE = Vector3f(0.2f, 0.27f, 0.14f)
    private val WARNING = Vector3f(0.95f, 0.72f, 0.1f)
    private val PALE = Vector3f(0.75f, 0.76f, 0.8f)
    private val GREY = Vector3f(0.42f, 0.46f, 0.5f)
    private val GLASS = Vector3f(0.12f, 0.3f, 0.14f)
    private val RAG = Vector3f(0.8f, 0.72f, 0.55f)
    private val CLAY = Vector3f(0.75f, 0.68f, 0.5f)
    private val RED = Vector3f(0.72f, 0.09f, 0.06f)

    val ALL: Map<String, () -> ObjMesh> = mapOf(
        WeaponSamples.SHOTGUN to ::shotgun,
        WeaponSamples.LAUNCHER to ::launcher,
        WeaponSamples.SMG to ::smg,
        WeaponSamples.ROCKET to ::rocketLauncher,
        WeaponSamples.FRAG to ::frag,
        WeaponSamples.FLASH to { canister(PALE, DARK) },
        WeaponSamples.SMOKE to { canister(GREY, WARNING) },
        WeaponSamples.MOLOTOV to ::molotov,
        WeaponSamples.C4 to ::charge,
    )

    private fun ObjMesh.part(
        x: Float, y: ClosedFloatingPointRange<Float>, z: ClosedFloatingPointRange<Float>, color: Vector3f,
    ) = box(Vector3f(-x, y.start, z.start), Vector3f(x, y.endInclusive, z.endInclusive), color)

    private fun shotgun() = ObjMesh().apply {
        part(0.014f, 0.03f..0.058f, 0.05f..0.55f, STEEL)
        part(0.012f, 0f..0.026f, 0.05f..0.47f, DARK)
        part(0.022f, -0.012f..0.03f, 0.1f..0.28f, WALNUT)
        part(0.02f, -0.02f..0.06f, -0.16f..0.05f, STEEL)
        part(0.017f, -0.1f..-0.02f, -0.16f..-0.11f, WALNUT)
        part(0.018f, -0.07f..0.03f, -0.42f..-0.16f, WALNUT)
        part(0.003f, 0.058f..0.068f, 0.53f..0.542f, WARNING)
    }

    private fun launcher() = ObjMesh().apply {
        part(0.04f, -0.01f..0.07f, 0.02f..0.4f, OLIVE)
        part(0.03f, 0f..0.06f, 0.4f..0.41f, DARK)
        part(0.055f, -0.035f..0.085f, -0.12f..0.02f, STEEL)
        part(0.018f, -0.12f..-0.035f, -0.1f..-0.05f, DARK)
        part(0.018f, -0.11f..-0.01f, 0.2f..0.24f, DARK)
        part(0.022f, -0.04f..0.05f, -0.4f..-0.12f, DARK)
        part(0.004f, 0.07f..0.1f, 0.34f..0.35f, WARNING)
    }

    private fun smg() = ObjMesh().apply {
        part(0.018f, -0.01f..0.055f, -0.12f..0.14f, STEEL)
        part(0.02f, -0.01f..0.045f, 0.08f..0.2f, DARK)
        part(0.009f, 0.015f..0.033f, 0.2f..0.3f, STEEL)
        part(0.016f, -0.1f..-0.01f, -0.09f..-0.045f, DARK)
        part(0.012f, -0.17f..-0.01f, 0.015f..0.055f, DARK)
        part(0.008f, 0.02f..0.04f, -0.32f..-0.12f, STEEL)
        part(0.012f, -0.06f..0.045f, -0.33f..-0.315f, DARK)
        part(0.004f, 0.055f..0.076f, 0.01f..0.02f, DARK)
        part(0.003f, 0.045f..0.076f, 0.19f..0.196f, WARNING)
    }

    private fun rocketLauncher() = ObjMesh().apply {
        part(0.042f, -0.03f..0.054f, -0.38f..0.5f, OLIVE)
        part(0.05f, -0.038f..0.062f, 0.46f..0.52f, DARK)
        part(0.052f, -0.04f..0.064f, -0.42f..-0.36f, DARK)
        part(0.018f, -0.14f..-0.03f, -0.1f..-0.05f, DARK)
        part(0.018f, -0.14f..-0.03f, 0.125f..0.165f, DARK)
        part(0.006f, 0.054f..0.105f, 0.06f..0.075f, WARNING)
    }

    private fun frag() = ObjMesh().apply {
        val rings = listOf(
            LatheRing(0f, -0.038f, OLIVE), LatheRing(0.018f, -0.035f, OLIVE), LatheRing(0.03f, -0.015f, OLIVE),
            LatheRing(0.03f, 0.01f, OLIVE), LatheRing(0.018f, 0.03f, OLIVE), LatheRing(0.01f, 0.034f, STEEL),
            LatheRing(0.01f, 0.052f, STEEL),
        )
        lathe(rings, SIDES)
        box(Vector3f(0.01f, -0.01f, -0.005f), Vector3f(0.036f, 0.056f, 0.005f), STEEL)
    }

    private fun canister(body: Vector3f, band: Vector3f) = ObjMesh().apply {
        val rings = listOf(
            LatheRing(0f, -0.06f, body), LatheRing(0.027f, -0.06f, body), LatheRing(0.027f, -0.015f, body),
            LatheRing(0.028f, -0.014f, band), LatheRing(0.028f, 0.014f, band), LatheRing(0.027f, 0.015f, body),
            LatheRing(0.027f, 0.05f, body), LatheRing(0.012f, 0.054f, STEEL), LatheRing(0.012f, 0.075f, STEEL),
        )
        lathe(rings, SIDES)
        box(Vector3f(0.012f, 0f, -0.006f), Vector3f(0.034f, 0.078f, 0.006f), STEEL)
    }

    private fun molotov() = ObjMesh().apply {
        val rings = listOf(
            LatheRing(0f, -0.1f, GLASS), LatheRing(0.032f, -0.1f, GLASS), LatheRing(0.032f, 0.03f, GLASS),
            LatheRing(0.012f, 0.075f, GLASS), LatheRing(0.012f, 0.13f, GLASS), LatheRing(0.016f, 0.131f, RAG),
            LatheRing(0.02f, 0.16f, RAG), LatheRing(0.006f, 0.19f, RAG),
        )
        lathe(rings, SIDES)
    }

    private fun charge() = ObjMesh().apply {
        part(0.034f, -0.06f..0.06f, -0.018f..0.018f, CLAY)
        part(0.036f, -0.012f..0.012f, -0.02f..0.02f, DARK)
        part(0.018f, 0.018f..0.046f, 0.018f..0.026f, STEEL)
        part(0.004f, 0.028f..0.036f, 0.026f..0.03f, RED)
    }
}
