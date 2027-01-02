package com.pafoid.skate.templates

import org.joml.Vector3f

internal object ParkourLabEdges {
    private const val TOP = 2f
    private const val DEPTH = 2f
    private const val OPEN = -0.3f
    private const val BLOCK = 1.2f
    private const val SIDE_WALL = 1.3f
    private const val SIDE_FACE = 1f

    val edges: List<LabStation> = listOf(
        width(0.4f, LabLimit.PAST),
        width(0.5f, LabLimit.AT),
        width(1f, LabLimit.WITHIN),
        LabStation(
            "edge_roof_left", emptyList(), "climbs_left",
            listOf(
                labBox(0f, DEPTH, 0f, TOP, LabLimit.WITHIN, left = -2f),
                labBox(0f, DEPTH, TOP + 1.2f, TOP + 1.4f, LabLimit.PLAIN, OPEN),
            ),
            labBox(0f, DEPTH, TOP - 0.05f, TOP + 0.5f, LabLimit.PLAIN, -2f, OPEN),
            listOf(LabDrive(390) { near(); jump(100); left(170, 285); walk(355, from = 290) }),
        ),
        LabStation(
            "edge_corner_out", emptyList(), "rounds_block",
            listOf(labBox(0f, BLOCK, 0f, TOP, LabLimit.WITHIN, -BLOCK / 2f, BLOCK / 2f)),
            labBox(BLOCK, BLOCK + 0.6f, 0.05f, 0.9f, LabLimit.PLAIN, -BLOCK / 2f, BLOCK / 2f),
            listOf(
                LabDrive(400) { near(); jump(100); right(170, 365) },
                LabDrive(400) { near(); jump(100); left(170, 365) },
            ),
        ),
        LabStation(
            "edge_corner_in", emptyList(), "rounds_wall",
            listOf(
                labBox(0f, DEPTH, 0f, TOP, LabLimit.WITHIN),
                labBox(-SIDE_WALL, 0f, 0f, TOP, LabLimit.WITHIN, -LAB_HALF, -SIDE_FACE),
                labBox(-SIDE_WALL, 0f, 0f, TOP, LabLimit.WITHIN, SIDE_FACE, LAB_HALF),
            ),
            labBox(-SIDE_WALL, -0.35f, 0.05f, 0.9f, LabLimit.PLAIN, -SIDE_FACE, SIDE_FACE),
            listOf(
                LabDrive(350) { near(); jump(100); right(170, 325) },
                LabDrive(350) { near(); jump(100); left(170, 325) },
            ),
        ),
        level(0.04f, LabLimit.AT),
        level(0.1f, LabLimit.PAST),
        LabStation(
            "edge_break", listOf(metres(0.5f)), "hops_break",
            listOf(
                labBox(0f, DEPTH, 0f, TOP, LabLimit.WITHIN, right = 0.5f),
                labBox(0f, DEPTH, 0f, TOP, LabLimit.WITHIN, 1f, 2f),
            ),
            labBox(0f, DEPTH, TOP - 0.05f, TOP + 0.5f, LabLimit.PLAIN, 1f, 2f), listOf(HOP_RIGHT),
        ),
        LabStation(
            "edge_falls", listOf(degrees(10f)), "climbs",
            listOf(labBox(0f, DEPTH, -0.8f, TOP, LabLimit.WITHIN).rolled(-10f)),
            labGoal(0f, DEPTH, TOP - 0.4f, TOP + 0.4f), listOf(CLIMB),
        ),
        LabStation(
            "edge_above", listOf(metres(1.8f)), "hops_up",
            listOf(
                labBox(0f, 0.25f, 0f, TOP, LabLimit.WITHIN), labBox(0.25f, DEPTH, 0f, TOP + 1.8f, LabLimit.AT),
            ),
            labGoal(0.25f, DEPTH, TOP + 1.75f),
            listOf(LabDrive(330) { near(); jump(100); jump(180); walk(300, from = 240) }),
        ),
    ) + ParkourLabBacks.backs + getDown(2.2f) + getDown(3f)

    fun hanging(left: Float, right: Float) = labBox(-0.8f, 0.05f, 0.05f, 0.9f, LabLimit.PLAIN, left, right)

    private fun width(width: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "edge_width", listOf(metres(width)), if (past) "stops_narrow" else "climbs",
            listOf(labBox(0f, DEPTH, 0f, TOP, limit, -width / 2f, width / 2f)),
            if (past) STOPPED else labGoal(0f, DEPTH, TOP - 0.05f), listOf(if (past) REFUSED else CLIMB),
        )
    }

    private fun level(change: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "edge_level", listOf(metres(change)), if (past) "hops_step" else "climbs_right",
            listOf(
                labBox(0f, DEPTH, 0f, TOP, LabLimit.WITHIN, right = 0.4f),
                labBox(0f, DEPTH, 0f, TOP + change, limit, 0.4f, 2f),
            ),
            labBox(0f, DEPTH, TOP - 0.05f, TOP + 0.5f, LabLimit.PLAIN, 0.4f, 2f),
            listOf(
                if (past) HOP_RIGHT else LabDrive(420) { near(); jump(100); right(170, 270); walk(385, from = 320) },
            ),
        )
    }

    private fun getDown(height: Float) = LabStation(
        "edge_down", listOf(metres(height)), "gets_down",
        listOf(labBox(-ParkourLab.RUN_UP - 1f, 0f, 0f, height, LabLimit.WITHIN)),
        labBox(0f, 0.8f, height - 2.15f, height - 1.8f, LabLimit.PLAIN),
        listOf(LabDrive(290) { walk(AT_EDGE); crouch(AT_EDGE + 20, AT_EDGE + 50) }),
        pad = Vector3f(0f, height, ParkourLab.RUN_UP),
    )

    const val AT_EDGE = 184

    private val CLIMB get() = LabDrive(270) { near(); jump(100); walk(235, from = 170) }
    private val HOP_RIGHT get() = LabDrive(350) { near(); jump(100); right(170, 235); jump(210); walk(315, from = 255) }
    private val REFUSED get() = LabDrive(230) { near(); jump(100); back(170, 215) }
}
