package com.pafoid.skate.templates

import org.joml.Vector3f

internal object ParkourLabLow {
    private const val LINTEL = 3f
    private const val LOW = 1.25f
    private const val DECK = 1.3f

    val low: List<LabStation> = listOf(
        opening(1.05f, LabLimit.PAST, "stops_under", listOf(STOOP)),
        opening(1.15f, LabLimit.AT, "slides_crawls", listOf(SLIDE, CROUCH)),
        opening(1.25f, LabLimit.WITHIN, "slides_crawls", listOf(SLIDE)),
        opening(1.35f, LabLimit.WITHIN, "slides_crouches", listOf(SLIDE, CROUCH)),
        opening(1.75f, LabLimit.WITHIN, "slides_crouches", listOf(SLIDE)),
        opening(1.85f, LabLimit.AT, "walks_under", listOf(LabDrive(130) { run(85) })),
        tunnel(4f, LabLimit.WITHIN, "slides_through", LabDrive(180) { run(80); crouch(55, 160) }),
        tunnel(7f, LabLimit.AT, "slides_through", LabDrive(200) { run(165); crouch(74, 180) }),
        tunnel(9f, LabLimit.PAST, "slides_then_crawls", LabDrive(330) { run(80); crouch(74, 310); walk(310, 80) }),
        LabStation(
            "low_turned", listOf(degrees(30f)), "slides_through",
            listOf(labBox(0f, 1f, LOW, LINTEL, LabLimit.WITHIN).turned(30f)), labGoal(1.5f, 10f, -0.1f), listOf(SLIDE),
        ),
        downhill(),
        LabStation(
            "low_edge", listOf(metres(1f)), "slides_edge",
            listOf(
                labBox(-ParkourLab.RUN_UP - 1f, 0f, 0f, 1f, LabLimit.WITHIN),
                labBox(-1f, -0.5f, 1f + LOW, 1f + LINTEL, LabLimit.WITHIN),
            ),
            labGoal(0.3f, 10f, -0.1f), listOf(LabDrive(190) { run(80); crouch(46, 120) }),
            pad = Vector3f(0f, 1f, ParkourLab.RUN_UP),
        ),
        LabStation(
            "low_bend", emptyList(), "crawls_bend",
            listOf(
                labBox(0f, 2.3f, LOW, LOW + 0.4f, LabLimit.WITHIN, right = 2f),
                labBox(0f, 2.3f, 0f, LOW, LabLimit.WITHIN, right = -0.5f),
                labBox(0f, 1.2f, 0f, LOW, LabLimit.WITHIN, 0.5f, 2f),
                labBox(2.2f, 2.5f, 0f, LOW, LabLimit.WITHIN, right = 2f),
            ),
            labBox(1f, 2.5f, -0.1f, 0.5f, LabLimit.PLAIN, 2f, 3.4f),
            listOf(LabDrive(480) { near(); crouch(90, 470); walk(265, from = 110); right(267, 460) }), width = 6f,
        ),
        LabStation(
            "low_stand", listOf(metres(LOW)), "stays_down", listOf(labBox(0f, 2.5f, LOW, LINTEL, LabLimit.WITHIN)),
            labGoal(0.5f, 2.6f, -0.1f), listOf(LabDrive(260) { near(); crouch(90, 180); walk(210, from = 110) }),
        ),
    )

    private val STOOP get() = LabDrive(220) { near(150); crouch(80, 160); back(165, 205) }
    private val SLIDE get() = LabDrive(170) { run(80); crouch(55, 150) }
    private val CROUCH get() = LabDrive(310) { near(); crouch(90, 290); walk(290, from = 110) }

    private fun opening(height: Float, limit: LabLimit, expect: String, drives: List<LabDrive>) = LabStation(
        "low_height", listOf(metres(height)), expect, listOf(labBox(0f, 1f, height, LINTEL, limit)),
        if (limit == LabLimit.PAST) STOPPED else labGoal(1.2f, 11f, -0.1f), drives,
    )

    private fun tunnel(length: Float, limit: LabLimit, expect: String, drive: LabDrive) = LabStation(
        "low_tunnel", listOf(metres(length)), expect, listOf(labBox(0f, length, LOW, LOW + 0.4f, limit)),
        labGoal(length, 14f, -0.1f), listOf(drive),
    )

    private fun downhill(): LabStation {
        val slope = -15f
        return LabStation(
            "low_slope", listOf(degrees(-slope)), "slides_through",
            listOf(
                labBox(-ParkourLab.RUN_UP - 1f, 0f, 0f, DECK, LabLimit.WITHIN),
                labBox(0f, 5.3f, -0.5f, 0f, LabLimit.WITHIN).pitched(slope).raised(DECK),
                labBox(1.5f, 2f, LOW, LOW + 1f, LabLimit.WITHIN).pitched(slope).raised(DECK),
            ),
            labGoal(3f, 13f, -0.1f, 0.6f), listOf(LabDrive(200) { run(80); crouch(58, 180) }),
            pad = Vector3f(0f, DECK, ParkourLab.RUN_UP),
        )
    }
}
