package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.ClimbKind
import org.joml.Vector3f

internal object ParkourLabMoving {
    private const val THICK = 0.4f
    private const val WAIT = 2.5f
    private const val DECK = 2f

    val moving: List<LabStation> = listOf(
        platform(1f, travel = 4f, frames = 520),
        platform(3f, travel = 9f, frames = 460),
        LabStation(
            "move_lift", listOf(metres(1f)), "carried_up",
            listOf(
                labBox(0f, 2f, -THICK, 0.02f, LabLimit.WITHIN, -1f, 1f)
                    .moves(LabMotion(Vector3f(0f, DECK, 0f), 1f, wait = WAIT)),
                labBox(2.05f, 5f, 0f, DECK, LabLimit.PLAIN),
            ),
            labGoal(2f, 5f, DECK - 0.05f), listOf(LabDrive(380) { near(142); walk(355, from = 290) }),
            pits = listOf(labBox(0f, 2.05f, -1f, 0f, LabLimit.PLAIN, -1.05f, 1.05f)),
        ),
        LabStation(
            "move_turning", listOf(degrees(45f)), "carried_round",
            listOf(labBox(0f, 3f, 0.05f, 0.2f, LabLimit.WITHIN).moves(LabMotion(turn = 45f, wait = 0f))),
            labBox(0.5f, 2.5f, 0.1f, 0.6f, LabLimit.PLAIN, 0.2f, 1.6f), listOf(LabDrive(260) { near(142) }),
        ),
        LabStation(
            "move_vault", listOf(metres(0.5f)), "vaults",
            listOf(labBox(0f, 0.4f, 0.01f, 1f, LabLimit.WITHIN).moves(LabMotion(Vector3f(1f, 0f, 0f), 0.5f))),
            labGoal(0.5f, 10f, -0.1f), listOf(LabDrive(160) { run(90) }),
        ),
        LabStation(
            "move_ledge", listOf(metres(0.5f)), "rides_ledge",
            listOf(
                labBox(0f, 1f, 0.01f, DECK, LabLimit.WITHIN)
                    .moves(LabMotion(Vector3f(1.5f, 0f, 0f), 0.5f, wait = WAIT)),
            ),
            ParkourLabEdges.hanging(1.2f, 1.8f), listOf(LabDrive(400) { near(); jump(100) }),
        ),
        LabStation(
            "move_slide", listOf(metres(0.5f)), "slides_through",
            listOf(labBox(0f, 0.4f, 1.2f, 2f, LabLimit.WITHIN).moves(LabMotion(Vector3f(0f, 0.8f, 0f), 0.5f))),
            labGoal(0.6f, 11f, -0.1f), listOf(LabDrive(170) { run(80); crouch(55, 150) }),
        ),
        LabStation(
            "move_bars", listOf(metres(0.5f)), "rides_bars",
            listOf(
                labBox(-1f, 3f, 2.4f, 2.48f, LabLimit.WITHIN, -0.4f, 0.4f).climbs(ClimbKind.BARS)
                    .moves(LabMotion(Vector3f(0f, 0f, -3f), 0.5f, wait = WAIT)),
            ),
            labBox(1.5f, 3.5f, 0.05f, 0.9f, LabLimit.PLAIN), listOf(LabDrive(570) { run(46); jump(42) }),
        ),
        LabStation(
            "move_crate", listOf(metres(0.9f)), "pushes",
            listOf(labBox(0f, 0.9f, 0f, 0.9f, LabLimit.WITHIN, -0.45f, 0.45f).moves(LabMotion(pushed = true))),
            labGoal(0.5f, 7f, -0.1f), listOf(LabDrive(260) { near(240) }),
        ),
    )

    private fun platform(speed: Float, travel: Float, frames: Int): LabStation {
        val size = 2f
        val length = size + travel
        val there = LabDrive.NEAR + 32
        val arrived = ((WAIT + travel / speed) * 60f).toInt() + LabDrive.START
        return LabStation(
            "move_platform", listOf(metres(speed)), "carried",
            listOf(
                labBox(0f, size, -THICK, 0.02f, LabLimit.WITHIN)
                    .moves(LabMotion(Vector3f(0f, 0f, -travel), speed, wait = WAIT)),
            ),
            labGoal(length, length + 4f, -0.1f),
            listOf(LabDrive(frames) { near(there); walk(arrived + 85, from = arrived) }),
            pits = listOf(labBox(0f, length, -ParkourLab.PIT, 0f, LabLimit.PLAIN, -1.6f, 1.6f)),
        )
    }
}
