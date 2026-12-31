package com.pafoid.skate.templates

import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin

internal object ParkourLabWalls {
    private const val BOX = 1f
    private const val BOX_DEPTH = 0.4f
    private const val WALL = 2f
    private const val WALL_DEPTH = 2f
    private const val FACE = 0.02f

    val vaults: List<LabStation> = listOf(
        vault("vault_height", 0.5f, height = 0.5f),
        vault("vault_height", 0.8f, height = 0.8f),
        vault("vault_height", 1.15f, LabLimit.AT, height = 1.15f),
        vault("vault_height", 1.3f, LabLimit.PAST, height = 1.3f, expect = "stops_high"),
        vault("vault_depth", 0.1f, depth = 0.1f),
        vault("vault_depth", 1f, LabLimit.AT, depth = 1f),
        vault("vault_depth", 1.2f, LabLimit.PAST, depth = 1.2f, expect = "stops_deep"),
        turnedVault(30f, LabLimit.WITHIN),
        turnedVault(45f, LabLimit.AT),
        turnedVault(55f, LabLimit.PAST),
        vault("vault_beam", 0.8f, LabLimit.PAST, expect = "stops_low",
            more = listOf(labBox(-0.3f, 0.7f, BOX + 0.8f, BOX + 1.1f, LabLimit.PLAIN))),
        vault("vault_pit", 3f, LabLimit.PAST, expect = "stops_pit",
            pits = listOf(labBox(BOX_DEPTH, 5f, -ParkourLab.PIT, 0f, LabLimit.PLAIN))),
        vault("vault_down", 1f, pits = listOf(labBox(BOX_DEPTH, 8f, -1f, 0f, LabLimit.PLAIN)),
            goal = labGoal(BOX_DEPTH + 0.5f, 8f, -1.1f)),
        twoBoxes(1.5f, LabLimit.PAST),
        twoBoxes(2f, LabLimit.AT),
        twoBoxes(3f, LabLimit.WITHIN),
    )

    val walls: List<LabStation> = listOf(
        wall(1.3f, LabLimit.WITHIN, listOf(CLIMB)),
        wall(1.4f, LabLimit.WITHIN, listOf(CLIMB, RUN_UP)),
        wall(2.2f, LabLimit.AT, listOf(CLIMB, RUN_UP)),
        wall(2.3f, LabLimit.WITHIN, listOf(CLIMB)),
        wall(3.1f, LabLimit.AT, listOf(CLIMB)),
        wall(3.3f, LabLimit.PAST, listOf(REFUSED), "stops_high"),
        turnedWall(30f, LabLimit.WITHIN),
        turnedWall(45f, LabLimit.AT),
        turnedWall(55f, LabLimit.PAST),
        LabStation(
            "wall_thin", listOf(metres(0.1f)), "climbs_over", listOf(labBox(0f, 0.1f, 0f, WALL, LabLimit.WITHIN)),
            labGoal(0.3f, 8f, -0.1f), listOf(CLIMB),
        ),
        slopedTop(-20f, "climbs"),
        slopedTop(10f, "hangs_sloped"),
        slopedTop(40f, "stops_sloped"),
        roofed(1.8f, LabLimit.WITHIN),
        roofed(1.6f, LabLimit.PAST),
    )

    @Suppress("LongParameterList")
    private fun vault(
        title: String, size: Float, limit: LabLimit = LabLimit.WITHIN, height: Float = BOX, depth: Float = BOX_DEPTH,
        expect: String = "vaults", more: List<LabBlock> = emptyList(), pits: List<LabBlock> = emptyList(),
        goal: LabBlock = labGoal(depth + 0.3f, 10f, -0.1f),
    ) = LabStation(
        title, listOf(metres(size)), expect, listOf(labBox(0f, depth, 0f, height, limit)) + more,
        if (expect == "vaults") goal else STOPPED,
        if (expect == "vaults") listOf(VAULT_RUNNING, VAULT_WALKING) else listOf(VAULT_REFUSED), pits,
    )

    private fun turnedVault(angle: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "vault_turned", listOf(degrees(angle)), if (past) "slides_past" else "vaults",
            listOf(turned(angle, BOX_DEPTH, BOX, limit)),
            if (past) labBox(-2f, 6f, -0.1f, 0.5f, LabLimit.PLAIN, 0.5f, 4f) else labGoal(0.8f, 11f, -0.1f, side = 6f),
            if (past) listOf(VAULT_REFUSED) else listOf(VAULT_RUNNING),
        )
    }

    private fun turned(angle: Float, depth: Float, height: Float, limit: LabLimit): LabBlock {
        val center = Vector3f(0f, 0f, -depth / 2f).rotateY(Math.toRadians(angle.toDouble()).toFloat())
            .add(0f, height / 2f, 0f)
        val half = Vector3f(LAB_HALF, height / 2f, depth / 2f)
        return LabBlock(Vector3f(center).sub(half), Vector3f(center).add(half), limit, Vector3f(0f, angle, 0f))
    }

    private fun twoBoxes(gap: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        val second = BOX_DEPTH + gap
        return LabStation(
            "vault_two", listOf(metres(gap)), if (past) "stops_pit" else "vaults",
            listOf(
                labBox(0f, BOX_DEPTH, 0f, BOX, limit),
                labBox(second, second + BOX_DEPTH, 0f, BOX, limit),
            ),
            if (past) STOPPED else labGoal(second + BOX_DEPTH + 0.3f, 11f, -0.1f),
            listOf(if (past) VAULT_REFUSED else VAULT_TWICE),
        )
    }

    private fun wall(
        height: Float, limit: LabLimit, drives: List<LabDrive>, expect: String = "climbs",
    ) = LabStation(
        "wall_height", listOf(metres(height)), expect, listOf(labBox(0f, WALL_DEPTH, 0f, height, limit)),
        if (expect == "climbs") labGoal(0f, WALL_DEPTH, height - 0.05f) else STOPPED, drives,
    )

    private fun turnedWall(angle: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "wall_turned", listOf(degrees(angle)), if (past) "stops_angle" else "climbs",
            listOf(turned(angle, WALL_DEPTH, WALL, limit)),
            if (past) STOPPED else labGoal(-1f, 3f, WALL - 0.05f), listOf(if (past) REFUSED else CLIMB),
        )
    }

    private fun slopedTop(angle: Float, expect: String): LabStation {
        val limit = if (expect == "climbs") LabLimit.WITHIN else LabLimit.PAST
        val a = Math.toRadians(angle.toDouble()).toFloat()
        val length = 2f
        val thickness = 0.3f
        val base = WALL - 0.4f + minOf(0f, length * sin(a))
        val along = Vector3f(0f, sin(a), -cos(a))
        val up = Vector3f(0f, cos(a), sin(a))
        val center = Vector3f(0f, WALL, 0f).fma(length / 2f, along).fma(-thickness / 2f, up)
        val half = Vector3f(LAB_HALF, thickness / 2f, length / 2f)
        return LabStation(
            "wall_sloped", listOf(degrees(angle)), expect,
            listOf(
                labBox(0f, WALL_DEPTH, 0f, base, limit),
                labBox(0f, FACE, 0f, WALL, limit),
                LabBlock(Vector3f(center).sub(half), Vector3f(center).add(half), limit, Vector3f(angle, 0f, 0f)),
            ),
            when (expect) {
                "climbs" -> labGoal(0f, WALL_DEPTH + 0.5f, WALL - 0.8f, WALL)
                "hangs_sloped" -> HANGING
                else -> STOPPED
            },
            listOf(if (expect == "stops_sloped") REFUSED else CLIMB),
        )
    }

    private fun roofed(room: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        return LabStation(
            "wall_roof", listOf(metres(room)), if (past) "hangs_roof" else "climbs",
            listOf(
                labBox(0f, WALL_DEPTH, 0f, WALL, limit),
                labBox(0f, WALL_DEPTH, WALL + room, WALL + room + 0.2f, LabLimit.PLAIN),
            ),
            if (past) HANGING else labGoal(0f, WALL_DEPTH, WALL - 0.05f),
            listOf(CLIMB),
        )
    }

    private val HANGING get() = labGoal(-0.6f, 0f, 0.05f, 0.6f)
    private val VAULT_RUNNING get() = LabDrive(160) { run(90) }
    private val VAULT_WALKING get() = LabDrive(300) { walk(250); jump(176) }
    private val VAULT_REFUSED get() = LabDrive(190) { run(110); back(120, 170) }
    private val VAULT_TWICE get() = LabDrive(180) { run(115) }
    private val CLIMB get() = LabDrive(420) { walk(210); jump(215); walk(340, from = 270) }
    private val RUN_UP get() = LabDrive(260) { run(80); jump(58) }
    private val REFUSED get() = LabDrive(360) { walk(210); jump(215); back(290, 340) }
}
