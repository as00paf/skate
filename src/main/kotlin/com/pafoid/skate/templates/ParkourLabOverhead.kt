package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind

internal object ParkourLabOverhead {
    private const val THIN = 0.08f
    private const val HALF = 0.4f
    private const val HEIGHT = 2.4f
    private const val SWING_HEIGHT = 2.6f
    private const val PIT = 4f
    private const val BEND_PIT = 4.5f
    private const val FIRST_BAR = 1.5f
    private const val STOPS = 1f
    private const val SWING_FAR = FIRST_BAR + 10f + STOPS

    val overhead: List<LabStation> = listOf(
        bars("bars_height", metres(2.2f), LabLimit.WITHIN, 2.2f),
        bars("bars_height", metres(2.7f), LabLimit.WITHIN, 2.7f),
        bars("bars_height", metres(3.6f), LabLimit.AT, 3.6f),
        LabStation(
            "bars_height", listOf(metres(3.8f)), "stops_bars", listOf(run(-1f, 5f, 3.8f, LabLimit.PAST)),
            labGoal(-6f, 6f, -0.1f), listOf(LabDrive(170) { run(60); jump(42) }),
        ),
        LabStation(
            "bars_bend", listOf(degrees(90f)), "crosses_hanging",
            listOf(
                run(-1f, 3f, HEIGHT, LabLimit.WITHIN),
                labBox(3f - 2f * HALF, 3f, HEIGHT, HEIGHT + THIN, LabLimit.WITHIN, HALF, 2.4f).climbs(ClimbKind.BARS),
            ),
            labBox(-1f, 5f, -0.1f, 0.5f, LabLimit.PLAIN, 1.2f, 4.2f),
            listOf(LabDrive(300) { run(60); jump(42); walk(195, from = 60); right(197, 260) }),
            pits = listOf(labBox(0f, BEND_PIT, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -1.5f, 1.2f)),
        ),
        LabStation(
            "bars_slope", listOf(degrees(10f)), "crosses_hanging",
            listOf(run(-1f, 5f, HEIGHT + 0.2f, LabLimit.WITHIN).pitched(10f)), labGoal(PIT, 7f, -0.1f),
            listOf(across(250)), pits = pit(PIT),
        ),
        broken(0.2f),
        broken(0.5f),
        swing(5f, LabLimit.WITHIN, 88, 94, 100),
        swing(7f, LabLimit.WITHIN, 88, 94),
        swing(9f, LabLimit.AT, 93),
        LabStation(
            "swing_two", listOf(metres(4f)), "swings_twice", listOf(bar(FIRST_BAR), bar(FIRST_BAR + 4f)),
            labGoal(5f, 8f, -0.1f), listOf(LabDrive(235) { run(130); jump(53, 60); jump(90, 96); crouch(185, 190) }),
            pits = pit(5f),
        ),
        LabStation(
            "swing_two", listOf(metres(6f)), "swings_twice", listOf(bar(FIRST_BAR), bar(FIRST_BAR + 6f)),
            labGoal(10f, 20.5f, -0.1f), listOf(LabDrive(270) { run(180); jump(53, 60); jump(92, 96); jump(156, 162) }),
            pits = pit(10f),
        ),
        LabStation(
            "swing_ledge", listOf(metres(2f)), "swings_ledge",
            listOf(bar(FIRST_BAR), labBox(5f, 11f, 0f, 2f, LabLimit.WITHIN)), labGoal(5f, 11f, 1.95f),
            listOf(LabDrive(230) { run(125); jump(53, 60); jump(119, 125) }), pits = pit(5f),
        ),
    )

    private fun pit(length: Float) = listOf(labBox(0f, length, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -2f, 2f))

    private fun run(near: Float, far: Float, height: Float, limit: LabLimit) =
        labBox(near, far, height, height + THIN, limit, -HALF, HALF).climbs(ClimbKind.BARS)

    private fun bar(ahead: Float) =
        labBox(ahead, ahead + THIN, SWING_HEIGHT, SWING_HEIGHT + THIN, LabLimit.WITHIN).climbs(ClimbKind.SWING)

    private fun across(frames: Int) = LabDrive(frames + 40) {
        run(60); jump(42); walk(frames - 10, from = 60); jump(frames, frames + 4)
    }

    private fun bars(title: String, size: String, limit: LabLimit, height: Float) = LabStation(
        title, listOf(size), "crosses_hanging", listOf(run(-1f, 5f, height, limit)), labGoal(PIT, 7f, -0.1f),
        listOf(across(250)), pits = pit(PIT),
    )

    private fun broken(gap: Float) = LabStation(
        "bars_break", listOf(metres(gap)), "crosses_hanging",
        listOf(run(-1f, 2f, HEIGHT, LabLimit.WITHIN), run(2f + gap, 5f, HEIGHT, LabLimit.WITHIN)),
        labGoal(PIT, 8f, -0.1f), listOf(LabDrive(290) { run(60); jump(42); walk(260, from = 60) }), pits = pit(PIT),
    )

    private fun swing(gap: Float, limit: LabLimit, vararg letGo: Int) = LabStation(
        "swing", listOf(metres(gap)), "swings", listOf(bar(FIRST_BAR)), labGoal(gap, SWING_FAR, -0.1f),
        letGo.map { off ->
            LabDrive(240) {
                val far = limit == LabLimit.AT
                run(if (far) 150 else 112); jump(53, 60); jump(off, off + 6)
                if (far) back(160, 185)
            }
        }, pits = pit(gap),
    )
}
