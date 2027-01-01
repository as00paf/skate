package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind

internal object ParkourLabBacks {
    private const val LEDGE = 2.2f
    private const val CLIMB = 5f
    private const val DEPTH = 2f
    private const val THIN = 0.08f
    private const val LADDER = 0.3f
    private const val DECK = 0.4f
    private const val SLAB = 0.3f

    private val ledge = listOf(labBox(0f, DEPTH, 0f, LEDGE, LabLimit.WITHIN))
    private val wall = listOf(labBox(0f, DEPTH, 0f, CLIMB, LabLimit.WITHIN).climbs(ClimbKind.WALL))
    private val ladder = listOf(
        labBox(0f, DEPTH, 0f, CLIMB, LabLimit.WITHIN),
        labBox(-THIN, 0f, 0f, CLIMB, LabLimit.WITHIN, -LADDER, LADDER).climbs(ClimbKind.LADDER),
    )

    val backs: List<LabStation> = listOf(
        toLedge("back_ledge", 2f, 2.4f, ledge, LabDrive(360) { near(); jump(100); back(180, 262); jump(186) }),
        toDeck("back_ledge", 3f, ledge, LabDrive(320) { near(130); jump(130); back(200, 236); jump(206) }),
        toLedge("back_wall", 2f, 3.2f, wall, LabDrive(430) {
            near(112); jump(112); walk(256, from = 112); jump(220); back(276, 330)
        }),
        toDeck("back_wall", 3f, wall, LabDrive(330) { near(136); jump(136); walk(234, from = 136); jump(230) }),
        toDeck("back_ladder", 3f, ladder, LabDrive(330) { near(136); walk(234, from = 136); jump(230) }),
    )

    private fun toLedge(title: String, away: Float, top: Float, face: List<LabBlock>, drive: LabDrive) = LabStation(
        title, listOf(metres(away)), "back_catches",
        face + labBox(-away - 2.5f, -away, top - SLAB, top, LabLimit.WITHIN),
        labGoal(-away - 2.5f, -away, top - 0.05f), listOf(drive),
    )

    private fun toDeck(title: String, away: Float, face: List<LabBlock>, drive: LabDrive) = LabStation(
        title, listOf(metres(away)), "back_lands", face + labBox(-away - 3f, -away, 0f, DECK, LabLimit.WITHIN),
        labGoal(-away - 3f, -away, DECK - 0.05f), listOf(drive),
    )
}
