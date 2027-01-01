package com.pafoid.skate.templates

internal object ParkourLabBeside {
    private const val BESIDE = 0.6f
    private const val THICK = 0.5f
    private const val HIGH = 4f
    private const val BEAM = 4f

    val beside: List<LabStation> = listOf(
        along("side_right", 6f, LabLimit.WITHIN, right = true),
        along("side_left", 6f, LabLimit.WITHIN, right = false),
        along("side_right", 8.4f, LabLimit.AT, right = true),
        along("side_left", 10f, LabLimit.PAST, right = false),
        met(15f, LabLimit.WITHIN, width = 5f),
        met(30f, LabLimit.AT, width = 7f),
        met(40f, LabLimit.PAST, width = 9f),
        LabStation(
            "side_two", listOf(metres(3f)), "kicks",
            listOf(
                labBox(-1f, 5f, -1f, HIGH, LabLimit.WITHIN, -BESIDE - THICK, -BESIDE),
                labBox(3f, 13f, -1f, HIGH, LabLimit.WITHIN, 3f - BESIDE, 3f - BESIDE + THICK),
            ),
            labBox(11f, 18f, -0.1f, 0.5f, LabLimit.PLAIN, -2f, 4f),
            listOf(LabDrive(260) { run(160); jump(57, 64); jump(90, 96) }),
            pits = listOf(labBox(0f, 11f, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -2f, 2.4f)), width = 6f,
        ),
        beam(0.1f, LabLimit.WITHIN),
        beam(0.3f, LabLimit.WITHIN),
        beam(0.45f, LabLimit.AT),
        beam(0.55f, LabLimit.PAST),
        LabStation(
            "beam_bend", listOf(degrees(90f)), "balances",
            listOf(
                labBox(0f, 2.5f, -0.3f, 0.01f, LabLimit.WITHIN, -0.15f, 0.15f),
                labBox(2.2f, 2.5f, -0.3f, 0.01f, LabLimit.WITHIN, 0.15f, 1.3f),
            ),
            labBox(0f, 4f, -0.1f, 0.5f, LabLimit.PLAIN, 1.2f, 3f),
            listOf(LabDrive(330) { near(201); right(208, 262) }),
            pits = listOf(labBox(0f, BEAM, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -2f, 1.2f)),
        ),
        LabStation(
            "beam_slope", listOf(degrees(10f)), "balances",
            listOf(
                labBox(0f, 4.1f, -0.3f, 0.01f, LabLimit.WITHIN, -0.15f, 0.15f).pitched(10f),
                labBox(BEAM, BEAM + 3f, 0f, 0.72f, LabLimit.WITHIN),
            ),
            labGoal(BEAM, BEAM + 3f, 0.6f, 1f), listOf(BALANCE), pits = pit(BEAM),
        ),
    )

    private val CAUGHT get() = LabDrive(320) { run(130); jump(56, 66); walk(305, from = 200) }
    private val BALANCE get() = LabDrive(300) { near(285) }

    private fun pit(length: Float, left: Float = -2f, right: Float = 2f) =
        listOf(labBox(0f, length, -ParkourLab.PIT, 0f, LabLimit.PLAIN, left, right))

    private fun along(title: String, length: Float, limit: LabLimit, right: Boolean): LabStation {
        val left = if (right) BESIDE else -BESIDE - THICK
        val past = limit == LabLimit.PAST
        return LabStation(
            title, listOf(metres(length)), if (past) "catches" else "runs_wall",
            listOf(labBox(-1f, length + 1f, -1f, HIGH, limit, left, left + THICK)),
            labGoal(length, length + 7f, -0.1f),
            listOf(if (past) CAUGHT else LabDrive(200) { run(130); jump(56, 66) }), pits = pit(length),
        )
    }

    private fun met(angle: Float, limit: LabLimit, width: Float): LabStation {
        val past = limit == LabLimit.PAST
        val length = 5f
        val wall = labBox(-1.5f, 7f, -1f, HIGH, limit, BESIDE, BESIDE + THICK).turned(angle)
        return LabStation(
            "side_met", listOf(degrees(angle)), if (past) "falls_in" else "runs_wall", listOf(wall),
            if (past) {
                labGoal(0f, length, -ParkourLab.PIT - 0.1f, -1f, 5f)
            } else {
                labGoal(length, length + 6f, -0.1f, side = 7f)
            },
            listOf(LabDrive(190) { run(if (past) 80 else 120); jump(56, 66) }),
            pits = pit(length, left = 0.6f - width / 2f, right = width / 2f - 0.6f), width = width,
        )
    }

    private fun beam(width: Float, limit: LabLimit) = LabStation(
        "beam", listOf(metres(width)), if (limit == LabLimit.PAST) "crosses" else "balances",
        listOf(labBox(0f, BEAM, -0.3f, 0.01f, limit, -width / 2f, width / 2f)), labGoal(BEAM, BEAM + 4f, -0.1f),
        listOf(BALANCE), pits = pit(BEAM),
    )
}
