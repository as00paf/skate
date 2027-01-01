package com.pafoid.skate.templates

internal object ParkourLabWater {
    private const val HALF = 2f
    private const val DEEP = 3.5f
    private const val CLIMB_DEEP = 2.2f
    private const val LIP = 0.01f

    val water: List<LabStation> = listOf(
        depth(0.8f, LabLimit.WITHIN, "wades"),
        depth(1.1f, LabLimit.AT, "swims"),
        depth(1.9f, LabLimit.WITHIN, "swims"),
        depth(2.1f, LabLimit.AT, "dives"),
        depth(DEEP, LabLimit.WITHIN, "dives"),
        edge(0.3f, LabLimit.WITHIN),
        edge(0.9f, LabLimit.AT),
        edge(1.1f, LabLimit.PAST),
        LabStation(
            "water_beach", listOf(degrees(15f)), "swims_out",
            listOf(labBox(0f, 7.5f, -0.5f, 0f, LabLimit.WITHIN, -HALF, HALF).pitched(15f).raised(-1.9f, ahead = 2.5f)),
            labGoal(9.5f, 14f, -0.2f), listOf(LabDrive(530) { near(510) }),
            pools = listOf(pool(9.6f, 0.2f, 1.9f)),
        ),
        tunnel(4f, 420),
        tunnel(8f, 540),
        LabStation(
            "water_roof", listOf(metres(0.3f)), "swims_under",
            listOf(labBox(2f, 5f, -0.3f, 1.5f, LabLimit.AT, -HALF, HALF)), labGoal(5f, 8f, -2.6f, 0f),
            listOf(LabDrive(330) { near(320) }), pools = listOf(pool(8f, 0.6f, CLIMB_DEEP)),
        ),
        current(1f, LabLimit.WITHIN),
        current(3f, LabLimit.PAST),
    )

    private fun pool(length: Float, edge: Float, depth: Float, current: Float = 0f) =
        LabPool(labBox(0f, length, -edge - depth, 0f, LabLimit.PLAIN, -HALF, HALF), -edge, current)

    private fun depth(depth: Float, limit: LabLimit, expect: String) = LabStation(
        "water_depth", listOf(metres(depth)), expect, listOf(curb(limit)), labGoal(0f, 8f, -0.3f - depth, 0f),
        listOf(LabDrive(190) { run(120); if (expect == "dives") jump(62) }), pools = listOf(pool(8f, 0.1f, depth)),
    )

    private fun curb(limit: LabLimit) = labBox(-0.4f, LIP, -0.4f, 0.01f, limit, -HALF, HALF)

    private fun edge(edge: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        val length = 4f
        return LabStation(
            "climb_out", listOf(metres(edge)), if (past) "stays_in" else "climbs_out",
            listOf(labBox(length - LIP, length + 0.4f, -0.4f, 0.01f, limit, -HALF, HALF)),
            if (past) labGoal(0f, length, -edge - CLIMB_DEEP, 0f) else labGoal(length, length + 4f, -0.1f),
            listOf(LabDrive(400) { near(320); jump(300, 310) }), pools = listOf(pool(length, edge, CLIMB_DEEP)),
        )
    }

    private fun tunnel(length: Float, frames: Int): LabStation {
        val near = 4f
        val far = near + length
        return LabStation(
            "water_tunnel", listOf(metres(length)), "swims_through",
            listOf(labBox(near, far, -1.6f, 0.5f, LabLimit.WITHIN, -HALF, HALF)),
            labGoal(far, far + 4f, -DEEP - 0.4f, 0f),
            listOf(LabDrive(frames + 10) { near(frames); crouch(150, 200) }),
            pools = listOf(pool(far + 3f, 0.3f, DEEP)),
        )
    }

    private fun current(speed: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "water_current", listOf(metres(speed)), if (past) "held_back" else "swims_against", listOf(curb(limit)),
            if (past) labGoal(0f, 5.8f, -2.6f, 0f) else labGoal(6f, 8f, -2.6f, 0f),
            listOf(LabDrive(360) { run(350) }), pools = listOf(pool(8f, 0.3f, CLIMB_DEEP, speed)),
        )
    }
}
