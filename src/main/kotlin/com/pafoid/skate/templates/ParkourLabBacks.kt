package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind

internal object ParkourLabBacks {
    private const val JUMPS_BACK = false

    private const val LEDGE = 2.2f
    private const val CLIMB = 5f
    private const val DEPTH = 2f
    private const val THIN = 0.08f
    private const val LADDER = 0.3f
    private const val DECK = 0.4f
    private const val SLAB = 0.3f

    private class Face(val blocks: List<LabBlock>, val today: String, val ends: LabBlock)

    private val climbing = labBox(-0.8f, 0f, 0.5f, CLIMB - 0.5f, LabLimit.PLAIN)
    private val ledge = Face(
        listOf(labBox(0f, DEPTH, 0f, LEDGE, LabLimit.WITHIN)), "back_drops", labGoal(-4.5f, 0f, -0.1f, 0.3f),
    )
    private val wall = Face(
        listOf(labBox(0f, DEPTH, 0f, CLIMB, LabLimit.WITHIN).climbs(ClimbKind.WALL)), "back_stays", climbing,
    )
    private val ladder = Face(
        listOf(
            labBox(0f, DEPTH, 0f, CLIMB, LabLimit.WITHIN),
            labBox(-THIN, 0f, 0f, CLIMB, LabLimit.WITHIN, -LADDER, LADDER).climbs(ClimbKind.LADDER),
        ),
        "back_stays", climbing,
    )

    val backs: List<LabStation> = listOf(
        toLedge("back_ledge", 2.4f, ledge, LabDrive(360) { near(); jump(100); back(180, 262); jump(186) }),
        toDeck("back_ledge", ledge, LabDrive(320) { near(130); jump(130); back(200, 236); jump(206) }),
        toLedge("back_wall", 3.2f, wall, LabDrive(430) {
            near(112); jump(112); walk(256, from = 112); jump(220); back(276, 330)
        }),
        toDeck("back_wall", wall, LabDrive(330) { near(136); jump(136); walk(234, from = 136); jump(230) }),
        toDeck("back_ladder", ladder, LabDrive(330) { near(136); walk(234, from = 136); jump(230) }),
    )

    private fun toLedge(title: String, top: Float, face: Face, drive: LabDrive) = back(
        title, 2f, face, labBox(-4.5f, -2f, top - SLAB, top, LabLimit.WITHIN), "back_catches", drive,
    )

    private fun toDeck(title: String, face: Face, drive: LabDrive) = back(
        title, 3f, face, labBox(-6f, -3f, 0f, DECK, LabLimit.WITHIN), "back_lands", drive, textHeight = DECK,
    )

    @Suppress("LongParameterList")
    private fun back(
        title: String, away: Float, face: Face, behind: LabBlock, lands: String, drive: LabDrive,
        textHeight: Float = 0f,
    ) = LabStation(
        title, listOf(metres(away)), if (JUMPS_BACK) lands else face.today,
        face.blocks + if (JUMPS_BACK) behind else behind.copy(limit = LabLimit.PAST),
        if (JUMPS_BACK) labGoal(-behind.max.z, -behind.min.z, behind.max.y - 0.05f) else face.ends, listOf(drive),
        textHeight = textHeight,
    )
}
