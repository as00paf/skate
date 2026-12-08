package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.components.CurvePoint
import com.pafoid.skate.engine.ecs.components.VehicleAntiRollBar
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDifferential
import com.pafoid.skate.engine.ecs.components.WheelConfig
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * EDT-152 (PHY-19d): the vehicle inspector's drivetrain sections. Each edit is checked as the inspector makes it,
 * then undone and redone through [EditComponentFieldsCommand]: the engine, differential and anti-roll bar edits are
 * written in place and recorded by [InspectorEditTracker]; wheel edits are commands of their own.
 */
class VehicleDrivetrainInspectorTest {
    private var clock = 0L
    private val tracker = InspectorEditTracker { clock }

    /** Runs [edit] as an inspector frame and returns the undo step the tracker makes of it. */
    private fun tracked(vehicle: VehicleComponent, edit: () -> Unit): EditComponentFieldsCommand {
        tracker.track(vehicle, edit)
        return EditComponentFieldsCommand(vehicle, tracker.settle(anyItemActive = false).single().changes)
    }

    private fun bars(v: VehicleComponent) = v.antiRollBars.map { it.leftWheel to it.rightWheel }
    private fun diffs(v: VehicleComponent) = v.differentials.map { Triple(it.leftWheel, it.rightWheel, it.engineTorqueRatio) }

    // --- Curves ---

    @Test
    fun curvePoints_StayBetweenTheirNeighbours_AndACurveKeepsTwoPoints() {
        val spec = VehicleEdits.LATERAL
        val points = listOf(CurvePoint(0f, 0f), CurvePoint(3f, 1.2f), CurvePoint(20f, 1f))
        assertEquals(CurvePoint(20f, 1.5f), VehicleEdits.movePoint(points, 1, 40f, 1.5f, spec)[1], "not past the next point")
        assertEquals(CurvePoint(0f, 5f), VehicleEdits.movePoint(points, 1, -4f, 9f, spec)[1], "not before the previous; grip capped")
        assertEquals(CurvePoint(90f, 1f), VehicleEdits.movePoint(points, 2, 200f, 1f, spec)[2], "the last point stops at the range")
        assertEquals(CurvePoint(3f, 1.2f), points[1], "the original list is untouched")

        val added = VehicleEdits.addPoint(points, spec)
        assertEquals(listOf(0f, 3f, 11.5f, 20f), added.map { it.x })
        assertTrue(VehicleEdits.canRemovePoint(points))
        val two = VehicleEdits.removePoint(points, 1)
        assertEquals(listOf(0f, 20f), two.map { it.x })
        assertFalse(VehicleEdits.canRemovePoint(two))
        assertEquals(two, VehicleEdits.removePoint(two, 0), "two points stay")

        val samples = VehicleEdits.samples(listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)), 3)
        assertArrayEquals(floatArrayOf(0f, 0.5f, 1f), samples, 1e-6f)
    }

    @Test
    fun torqueCurveAndGearRatios_EditedInPlace_AreOneUndoStep() {
        val vehicle = VehicleComponent()
        val before = vehicle.engine.torqueCurve.toList()
        val command = tracked(vehicle) {
            val next = VehicleEdits.addPoint(vehicle.engine.torqueCurve, VehicleEdits.TORQUE)
            vehicle.engine.torqueCurve.clear(); vehicle.engine.torqueCurve.addAll(next)
            vehicle.engine.maxTorque = 900f
            // The generic Transmission section edits its ratio list in place too
            vehicle.transmission.gearRatios[0] = 3f
        }
        val after = vehicle.engine.torqueCurve.toList()
        assertEquals(before.size + 1, after.size)
        command.undo()
        assertEquals(before, vehicle.engine.torqueCurve)
        assertEquals(500f, vehicle.engine.maxTorque)
        assertEquals(2.66f, vehicle.transmission.gearRatios[0], "a val list in a nested object undoes too")
        command.execute()
        assertEquals(after, vehicle.engine.torqueCurve)
        assertEquals(900f, vehicle.engine.maxTorque)
        assertEquals(3f, vehicle.transmission.gearRatios[0])
    }

    // --- Differentials and anti-roll bars ---

    @Test
    fun addDifferential_StartsFromTheDerivedOnes_AndSharesTorqueEvenly() {
        val vehicle = VehicleComponent()
        assertTrue(vehicle.differentials.isEmpty())
        fun add() = VehicleEdits.addDifferential(vehicle).let { vehicle.differentials.clear(); vehicle.differentials.addAll(it) }
        val command = tracked(vehicle) { add() }
        assertEquals(listOf(Triple(2, 3, 1f)), diffs(vehicle), "first the one derived from the driven rear pair")
        add()
        assertEquals(listOf(Triple(2, 3, 0.5f), Triple(0, 1, 0.5f)), diffs(vehicle), "then one on the free front pair")
        assertFalse(VehicleEdits.sharesOff(vehicle.differentials))

        val removed = VehicleEdits.removeDifferential(vehicle.differentials, 0)
        assertEquals(listOf(Triple(0, 1, 1f)), removed.map { Triple(it.leftWheel, it.rightWheel, it.engineTorqueRatio) })
        assertTrue(VehicleEdits.sharesOff(listOf(VehicleDifferential(0, 1, engineTorqueRatio = 0.4f))))

        // Back to the state the first Add left, then its undo step
        vehicle.differentials.removeAt(1)
        vehicle.differentials[0].engineTorqueRatio = 1f
        command.undo()
        assertTrue(vehicle.differentials.isEmpty())
        command.execute()
        assertEquals(listOf(Triple(2, 3, 1f)), diffs(vehicle))
    }

    @Test
    fun differentialAndBarFields_EditedInPlace_AreUndoable() {
        val vehicle = VehicleComponent(differentials = mutableListOf(VehicleDifferential(2, 3)))
        val command = tracked(vehicle) {
            vehicle.differentials[0].leftWheel = 0
            vehicle.differentials[0].differentialRatio = 4f
            vehicle.antiRollBars[1].stiffness = 5000f
        }
        command.undo()
        assertEquals(2, vehicle.differentials[0].leftWheel)
        assertEquals(3.42f, vehicle.differentials[0].differentialRatio)
        assertEquals(1000f, vehicle.antiRollBars[1].stiffness)
        command.execute()
        assertEquals(0, vehicle.differentials[0].leftWheel)
        assertEquals(5000f, vehicle.antiRollBars[1].stiffness)
    }

    @Test
    fun addAntiRollBar_TakesTheNextFreePair() {
        val vehicle = VehicleComponent(antiRollBars = mutableListOf())
        vehicle.antiRollBars += VehicleEdits.addAntiRollBar(vehicle).last()
        vehicle.antiRollBars += VehicleEdits.addAntiRollBar(vehicle).last()
        assertEquals(listOf(0 to 1, 2 to 3), bars(vehicle))
        assertEquals(0 to 1, VehicleEdits.addAntiRollBar(vehicle).last().let { it.leftWheel to it.rightWheel }, "all pairs taken: the first")
        assertEquals(listOf(-1, 0, 1, 2), VehicleEdits.wheelChoices(3, allowNone = true))
        assertEquals(listOf(0, 1, 2), VehicleEdits.wheelChoices(3, allowNone = false))
    }

    // --- Wheels ---

    @Test
    fun removingAWheel_RenumbersBarsAndDifferentials_InOneUndoStep() {
        val vehicle = VehicleComponent(differentials = mutableListOf(VehicleDifferential(0, 1, engineTorqueRatio = 0.5f), VehicleDifferential(2, 3, engineTorqueRatio = 0.5f)))
        val command = EditComponentFieldsCommand(vehicle, VehicleEdits.removeWheel(vehicle, 1))
        command.execute()
        assertEquals(3, vehicle.wheels.size)
        assertEquals(listOf(1 to 2), bars(vehicle), "the front bar was on the removed wheel; the rear one moves down")
        assertEquals(listOf(Triple(0, -1, 0.5f), Triple(1, 2, 0.5f)), diffs(vehicle))

        // The inspector edits these lists in place; the undo step keeps its own saved copy
        vehicle.antiRollBars[0].stiffness = 1f
        command.undo()
        assertEquals(4, vehicle.wheels.size)
        assertEquals(listOf(0 to 1, 2 to 3), bars(vehicle))
        assertEquals(listOf(Triple(0, 1, 0.5f), Triple(2, 3, 0.5f)), diffs(vehicle))
        command.execute()
        assertEquals(listOf(1 to 2), bars(vehicle))
        assertEquals(1000f, vehicle.antiRollBars[0].stiffness, "redo restores the removal, not a later in-place edit")
    }

    @Test
    fun removingAWheel_DropsADifferentialLeftWithNoWheel_AndKeepsTheTorqueShared() {
        val vehicle = VehicleComponent(differentials = mutableListOf(VehicleDifferential(0, -1, engineTorqueRatio = 0.5f), VehicleDifferential(2, 3, engineTorqueRatio = 0.5f)))
        EditComponentFieldsCommand(vehicle, VehicleEdits.removeWheel(vehicle, 0)).execute()
        assertEquals(listOf(Triple(1, 2, 1f)), diffs(vehicle))
        assertEquals(listOf(1 to 2), bars(vehicle))
    }

    @Test
    fun removingAWheel_WithNothingOnLaterWheels_ChangesOnlyTheWheels() {
        val vehicle = VehicleComponent(antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1)))
        vehicle.wheels += WheelConfig(Vector3f(0f, 0f, -3f))
        assertEquals(setOf("wheels"), VehicleEdits.removeWheel(vehicle, 4).keys.map { it.name }.toSet())
    }

    @Test
    fun wheelNumbers_StayInRange_AndTheSuspensionMinNeverPassesItsMax() {
        val wheel = WheelConfig()
        val longer = VehicleEdits.withWheelValue(wheel, "suspensionMaxLength", 0.8f)
        assertEquals(0.8f, longer.suspensionMaxLength)
        assertEquals(0.5f, wheel.suspensionMaxLength, "a copy")
        assertNotSame(wheel.offset, longer.offset)
        assertEquals(0.5f, VehicleEdits.withWheelValue(wheel, "suspensionMinLength", 2f).suspensionMinLength, "stops at max")
        assertEquals(0.3f, VehicleEdits.withWheelValue(wheel, "suspensionMaxLength", 0.1f).suspensionMaxLength, "stops at min")
        assertEquals(0f, VehicleEdits.withWheelValue(wheel, "maxBrakeTorque", -5f).maxBrakeTorque)
        for (name in VehicleEdits.SUSPENSION + VehicleEdits.BRAKES + VehicleEdits.TYRE) assertTrue(VehicleEdits.wheelRange(name).bounded, name)

        val grip = listOf(CurvePoint(0f, 0f), CurvePoint(5f, 2f))
        val edited = VehicleEdits.withCurve(wheel, lateral = true, grip)
        assertEquals(grip, edited.lateralFriction)
        assertEquals(wheel.longitudinalFriction, edited.longitudinalFriction)
        assertNotSame(wheel.longitudinalFriction, edited.longitudinalFriction, "undo states share no curve")
    }

    @Test
    fun aWheelGroupEdit_IsOneUndoableCommand() {
        val vehicle = VehicleComponent()
        val before = VehicleWheels.copyOf(vehicle.wheels)
        val after = VehicleWheels.replaced(vehicle.wheels, 2, VehicleEdits.withWheelValue(vehicle.wheels[2], "suspensionFrequency", 3f))
        val command = EditComponentFieldsCommand(vehicle, VehicleWheels.changes(vehicle, after))
        command.execute()
        assertEquals(3f, vehicle.wheels[2].suspensionFrequency)
        command.undo()
        assertEquals(before, vehicle.wheels)
    }

    // --- Text ---

    @Test
    fun everySectionLabel_HasEnglishAndFrenchText() {
        val source = File("src/main/kotlin/com/pafoid/skate/editor/imgui/components/VehicleInspector.kt").readText()
        val used = Regex("""key\("([^"]+)"\)""").findAll(source).map { it.groupValues[1] }
            .filter { '$' !in it }.map { "component.VehicleComponent.$it" }.toSet()
        val keys = used + listOf("suspension", "brakes", "tyre").flatMap { listOf("wheel.group.$it", "wheel.group.$it.tooltip").map { k -> "component.VehicleComponent.$k" } } +
            listOf(VehicleEdits.TORQUE, VehicleEdits.LONGITUDINAL, VehicleEdits.LATERAL).flatMap { s -> listOf(".x", ".x.tooltip", ".y", ".y.tooltip").map { s.key + it } } +
            (VehicleEdits.SUSPENSION + VehicleEdits.BRAKES + VehicleEdits.TYRE).flatMap { listOf("component.WheelConfig.$it", "component.WheelConfig.$it.tooltip") } +
            listOf("leftWheel", "rightWheel", "differentialRatio", "leftRightSplit", "limitedSlipRatio", "engineTorqueRatio").map { "component.VehicleDifferential.$it" } +
            listOf("leftWheel", "rightWheel", "stiffness").map { "component.VehicleAntiRollBar.$it" }
        assertTrue(used.size > 20, "the inspector's keys were found: $used")
        for (locale in listOf("en", "fr")) {
            val strings = StringManager(mockk(relaxed = true), "en").apply {
                loadStrings(Assets.Strings.EDITOR_STRINGS)
                if (locale != "en") setLocale(locale)
            }
            val missing = keys.filter { strings.getString(it).startsWith("!!") }
            assertEquals(emptyList<String>(), missing, locale)
        }
    }
}
