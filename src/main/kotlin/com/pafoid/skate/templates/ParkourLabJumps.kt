package com.pafoid.skate.templates

import org.joml.Vector3f

internal object ParkourLabJumps {
    private const val DECK = ParkourLab.RUN_UP + 1f
    private const val LIP = 0.01f

    val jumps: List<LabStation> = listOf(
        gap("jump_walk", 2f, LabLimit.WITHIN, WALK),
        gap("jump_walk", 2.5f, LabLimit.AT, WALK_CATCH, "catches"),
        gap("jump_run", 5f, LabLimit.WITHIN, RUN),
        gap("jump_run", 7f, LabLimit.WITHIN, RUN),
        gap("jump_run", 7.5f, LabLimit.AT, RUN),
        gap("jump_run", 9f, LabLimit.AT, RUN_CATCH, "catches"),
        gap("jump_run", 11f, LabLimit.PAST, RUN_IN, "falls_in"),
        onto(0.5f),
        onto(1f),
        fall(2.3f, LabLimit.WITHIN, "lands"),
        fall(2.6f, LabLimit.AT, "rolls"),
        fall(5f, LabLimit.WITHIN, "rolls"),
        LabStation(
            "fall_slope", listOf(degrees(20f)), "lands_slope",
            listOf(
                labBox(-DECK, 0f, 0f, 3f, LabLimit.WITHIN),
                labBox(0f, 6.5f, -0.5f, 0f, LabLimit.WITHIN).pitched(-20f).raised(2f, ahead = 0.4f),
            ),
            labGoal(1f, 16f, -0.1f, 2f), listOf(LabDrive(200) { run(70) }), pad = Vector3f(0f, 3f, ParkourLab.RUN_UP),
        ),
    )

    private val WALK get() = LabDrive(250) { near(195); jump(120) }
    private val WALK_CATCH get() = LabDrive(330) { near(180); jump(120); walk(310, from = 210) }
    private val RUN get() = LabDrive(170) { run(110); jump(76) }
    private val RUN_IN get() = LabDrive(200) { run(88); jump(76) }
    private val RUN_CATCH get() = LabDrive(300) { run(110); jump(76); walk(280, from = 170) }

    private fun pit(length: Float) = listOf(labBox(0f, length, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -2f, 2f))

    private fun gap(title: String, size: Float, limit: LabLimit, drive: LabDrive, expect: String = "jumps") =
        LabStation(
            title, listOf(metres(size)), expect, listOf(edge(-0.4f, limit), edge(size - LIP, limit)),
            if (limit == LabLimit.PAST) {
                labGoal(0f, size, -ParkourLab.PIT - 0.1f, -1f)
            } else {
                labGoal(size, size + 6f, -0.1f)
            },
            listOf(drive), pit(size),
        )

    private fun edge(ahead: Float, limit: LabLimit) = labBox(ahead, ahead + 0.4f + LIP, -0.4f, 0.01f, limit, -2f, 2f)

    private fun onto(higher: Float) = LabStation(
        "jump_onto", listOf(metres(higher)), "jumps", listOf(labBox(4f, 8f, 0f, higher, LabLimit.WITHIN)),
        labGoal(4f, 8f, higher - 0.05f), listOf(LabDrive(180) { run(96); jump(73) }), pit(4f),
    )

    private fun fall(height: Float, limit: LabLimit, expect: String) = LabStation(
        "fall", listOf(metres(height)), expect, listOf(labBox(-DECK, 0f, 0f, height, limit)),
        labGoal(0.1f, 10f, -0.1f), listOf(LabDrive(200) { run(70) }, LabDrive(270) { near(145) }),
        pad = Vector3f(0f, height, ParkourLab.RUN_UP),
    )
}
