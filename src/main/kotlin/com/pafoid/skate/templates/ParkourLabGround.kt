package com.pafoid.skate.templates

import org.joml.Vector3f
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Suppress("LongParameterList")
internal fun labBox(
    near: Float, far: Float, bottom: Float, top: Float, limit: LabLimit,
    left: Float = -LAB_HALF, right: Float = LAB_HALF, rotation: Vector3f = Vector3f(),
) = LabBlock(Vector3f(left, bottom, -far), Vector3f(right, top, -near), limit, rotation)

internal const val LAB_HALF = 1.5f

internal fun metres(value: Float): String = "%.2f".format(Locale.ROOT, value).removeSuffix("0")

internal fun degrees(value: Float): String = "${value.toInt()}"

internal fun labGoal(near: Float, far: Float, bottom: Float, top: Float = bottom + 0.6f, side: Float = 2.4f) =
    labBox(near, far, bottom, top, LabLimit.PLAIN, -side, side)

internal val STOPPED = labGoal(-ParkourLab.RUN_UP - 1f, -0.6f, -0.1f)

internal object ParkourLabGround {
    private const val STEP_DEPTH = 3f
    private const val STAIRS = 5
    private const val TREAD = 0.3f
    private const val RAMP_TOP = 2f
    private const val RAMP_THICKNESS = 0.3f
    private const val KERB_LENGTH = 6f

    val steps: List<LabStation> = listOf(
        step(0.1f, LabLimit.WITHIN),
        step(0.25f, LabLimit.WITHIN),
        step(0.3f, LabLimit.AT),
        step(0.35f, LabLimit.WITHIN),
        step(0.44f, LabLimit.AT),
        step(0.5f, LabLimit.PAST),
        stairs(0.15f, LabLimit.WITHIN),
        stairs(0.25f, LabLimit.AT),
        stairs(0.3f, LabLimit.AT, walks = false),
        angledStairs(),
        turningStairs(),
    )

    val slopes: List<LabStation> = listOf(
        ramp(15f, LabLimit.WITHIN),
        ramp(35f, LabLimit.WITHIN),
        ramp(50f, LabLimit.AT),
        ramp(55f, LabLimit.PAST),
        across(20f, LabLimit.WITHIN),
        across(35f, LabLimit.AT),
        kerb(0.1f, LabLimit.WITHIN),
        kerb(0.2f, LabLimit.WITHIN),
        kerb(0.4f, LabLimit.AT),
        kerb(0.5f, LabLimit.PAST),
        rubble(),
    )

    private val REFUSED_STEP
        get() = listOf(LabDrive(260) { walk(210); back(215, 250) }, LabDrive(180) { run(110); back(120, 160) })

    private fun walked(frames: Int) = listOf(LabDrive(frames + 30) { walk(frames) })

    private fun step(height: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        val drives = if (past) {
            REFUSED_STEP
        } else {
            listOf(LabDrive(300) { walk(240) }, LabDrive(150) { run(78) })
        }
        return LabStation(
            "step", listOf(metres(height)), if (past) "stops_high" else "walks_up",
            listOf(labBox(0f, STEP_DEPTH, 0f, height, limit)),
            if (past) STOPPED else labGoal(0f, STEP_DEPTH, height - 0.05f), drives,
        )
    }

    private fun flight(
        riser: Float, limit: LabLimit, landing: Float = STEP_DEPTH, left: Float = -LAB_HALF, right: Float = LAB_HALF,
    ): List<LabBlock> = (0 until STAIRS).map { i ->
        val far = if (i == STAIRS - 1) (i + 1) * TREAD + landing else (i + 1) * TREAD
        labBox(i * TREAD, far, 0f, (i + 1) * riser, limit, left, right)
    }

    private fun stairs(riser: Float, limit: LabLimit, walks: Boolean = true): LabStation {
        val running = LabDrive(150) { run(88) }
        return LabStation(
            "stairs", listOf(metres(riser)), if (walks) "walks_up" else "runs_up", flight(riser, limit),
            labGoal(STAIRS * TREAD, STAIRS * TREAD + STEP_DEPTH, STAIRS * riser - 0.05f),
            if (walks) listOf(LabDrive(340) { walk(284) }, running) else listOf(running),
        )
    }

    private fun angledStairs(): LabStation {
        val turn = Math.toRadians(ANGLE.toDouble()).toFloat()
        val blocks = flight(0.15f, LabLimit.WITHIN, landing = 1.2f, left = -1f, right = 3f).map { b ->
            val center = b.center.rotateY(turn).sub(0f, 0f, ANGLED_BACK)
            LabBlock(Vector3f(center).sub(b.half), Vector3f(center).add(b.half), b.limit, Vector3f(0f, ANGLE, 0f))
        }
        return LabStation(
            "stairs_angled", listOf(degrees(ANGLE)), "walks_up", blocks, labGoal(2.4f, 5f, 0.7f),
            listOf(LabDrive(330) { walk(276) }, LabDrive(150) { run(94) }),
        )
    }

    private fun turningStairs(): LabStation {
        val riser = 0.15f
        val far = STAIRS * TREAD
        val first = (0 until STAIRS).map { i ->
            labBox(i * TREAD, far + TURN_WIDTH, 0f, (i + 1) * riser, LabLimit.WITHIN, -LAB_HALF, -LAB_HALF + TURN_WIDTH)
        }
        val second = (1..STAIRS).map { i ->
            val left = -LAB_HALF + TURN_WIDTH + (i - 1) * TREAD
            labBox(far, far + TURN_WIDTH, 0f, (STAIRS + i) * riser, LabLimit.WITHIN, left, LAB_HALF + 0.5f)
        }
        return LabStation(
            "stairs_turning", emptyList(), "walks_up", first + second,
            labBox(far, far + TURN_WIDTH, 1.4f, 2f, LabLimit.PLAIN, 0.8f, 2.2f),
            listOf(LabDrive(420) { walk(250); right(262, 322) }),
            pad = Vector3f(-LAB_HALF + TURN_WIDTH / 2f, 0f, ParkourLab.RUN_UP),
        )
    }

    private fun ramp(angle: Float, limit: LabLimit): LabStation {
        val past = limit == LabLimit.PAST
        val a = Math.toRadians(angle.toDouble()).toFloat()
        val length = RAMP_TOP / sin(a)
        val run = length * cos(a)
        val middle = Vector3f(0f, RAMP_TOP / 2f, -run / 2f)
        val center = middle.sub(Vector3f(0f, cos(a), sin(a)).mul(RAMP_THICKNESS / 2f))
        val half = Vector3f(LAB_HALF, RAMP_THICKNESS / 2f, length / 2f)
        val plank = LabBlock(Vector3f(center).sub(half), Vector3f(center).add(half), limit, Vector3f(angle, 0f, 0f))
        val top = labBox(run, run + 2f, 0f, RAMP_TOP, limit)
        val drives = if (past) {
            listOf(LabDrive(300) { walk(230); back(235, 280) })
        } else {
            val metres = ParkourLab.RUN_UP + length + 1f
            val walking = LabDrive.START + (metres / 2.5f * 60f).toInt()
            listOf(LabDrive(walking + 60) { walk(walking) })
        }
        return LabStation(
            "slope", listOf(degrees(angle)), if (past) "slides_off" else "walks_up", listOf(plank, top),
            if (past) STOPPED else labGoal(run - 0.5f, run + 2.5f, RAMP_TOP - 0.3f), drives,
        )
    }

    private fun across(angle: Float, limit: LabLimit): LabStation {
        val a = Math.toRadians(angle.toDouble()).toFloat()
        val center = Vector3f(sin(a), -cos(a), 0f).mul(RAMP_THICKNESS / 2f).sub(0f, 0f, KERB_LENGTH / 2f)
        val half = Vector3f(LAB_HALF, RAMP_THICKNESS / 2f, KERB_LENGTH / 2f)
        val plank = LabBlock(Vector3f(center).sub(half), Vector3f(center).add(half), limit, Vector3f(0f, 0f, angle))
        return LabStation(
            "slope_across", listOf(degrees(angle)), "crosses", listOf(plank),
            labGoal(KERB_LENGTH, 9f, -0.1f), walked(355),
            pits = listOf(labBox(0f, KERB_LENGTH, -ParkourLab.PIT, 0f, LabLimit.PLAIN)),
        )
    }

    private fun kerb(height: Float, limit: LabLimit) = LabStation(
        "kerb", listOf(metres(height)), if (limit == LabLimit.PAST) "foot_hangs" else "foot_reaches",
        listOf(labBox(-ParkourLab.RUN_UP - 1f, KERB_LENGTH, 0f, height, limit, left = -0.06f)),
        labGoal(-3f, KERB_LENGTH, height - 0.05f), walked(230),
        pad = Vector3f(0f, height, ParkourLab.RUN_UP),
    )

    private fun rubble(): LabStation {
        val random = Random(94)
        val stones = List(60) {
            val x = random.nextFloat() * 2.8f - 1.4f
            val d = random.nextFloat() * KERB_LENGTH
            val size = 0.12f + random.nextFloat() * 0.25f
            val height = 0.03f + random.nextFloat() * 0.12f
            labBox(d - size, d + size, -0.05f, height, LabLimit.PLAIN, x - size, x + size,
                Vector3f(random.nextFloat() * 14f - 7f, random.nextFloat() * 90f, random.nextFloat() * 14f - 7f))
        }
        return LabStation("rubble", emptyList(), "crosses", stones, labGoal(KERB_LENGTH, 9f, -0.1f), walked(355))
    }

    private const val ANGLE = 45f
    private const val ANGLED_BACK = 0.75f
    private const val TURN_WIDTH = 1.4f
}
