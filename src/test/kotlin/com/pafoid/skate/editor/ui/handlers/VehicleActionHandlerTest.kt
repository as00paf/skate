package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.VehicleAction
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Vehicle inspector's preset row and "Fit wheels to chassis": one undo step each. */
class VehicleActionHandlerTest {
    private val events = EventSystem(mockk(relaxed = true))
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))

    init {
        VehicleActionHandler(events, EditorSession(mockk(relaxed = true), mockk(relaxed = true), undo))
    }

    private val body = RigidBody3D(mass = 1f)
    private val vehicle = VehicleComponent()

    /** A 1.2 x 0.4 x 3 m chassis box (half extents 0.6, 0.2, 1.5). */
    private val chassis = GameObject("Chassis").apply {
        addComponent(body)
        addComponent(BoxCollider3D(Vector3f(0.6f, 0.2f, 1.5f)))
        addComponent(vehicle)
    }

    private fun insideChassis(offset: Vector3f) = offset.x in -0.6f..0.6f && offset.z in -1.5f..1.5f

    @Test
    fun ApplyingThe_Kart_Preset_SetsItsWheelsOnTheChassis_ItsEngineAndMass_AsOneUndoStep() {
        assertTrue(vehicle.gameObject === chassis)
        events.publish(VehicleAction.ApplyPreset(vehicle, VehiclePreset.KART))

        val kart = VehiclePresets.spec(VehiclePreset.KART)
        assertEquals(4, vehicle.wheels.size)
        vehicle.wheels.forEach { wheel ->
            assertTrue(insideChassis(wheel.offset), "wheel ${wheel.offset} on the chassis")
            assertEquals(-0.2f, wheel.offset.y, 1e-5f, "mounted at the chassis bottom")
            assertEquals(kart.wheelRadius, wheel.radius, 1e-5f)
        }
        assertTrue(vehicle.wheels[0].offset.z > 0f && vehicle.wheels[0].steerable, "the front axle (+Z) steers")
        assertEquals(kart.engine.maxTorque, vehicle.engine.maxTorque, 1e-5f)
        assertEquals(listOf(1f), vehicle.transmission.gearRatios)
        assertEquals(kart.mass, body.mass, 1e-5f)
        assertEquals(1, undo.getUndoCount(), "one click, one undo step")

        undo.undo()
        assertEquals(VehicleComponent(), vehicle, "undo puts the vehicle back")
        assertEquals(1f, body.mass, 1e-5f, "and the mass")
    }

    @Test
    fun TheSledPreset_RidesOnRunners_AndIsNeverDriven() {
        events.publish(VehicleAction.ApplyPreset(vehicle, VehiclePreset.SLED))
        assertTrue(vehicle.wheels.all { it.runner && !it.driven })
    }

    @Test
    fun FitWheels_MovesTheWheelsOntoTheChassis_KeepsTheirSettings_AndUndoes() {
        val before = vehicle.wheels.map { it.deepCopy() }

        events.publish(VehicleAction.FitWheels(vehicle))

        assertEquals(1, undo.getUndoCount())
        vehicle.wheels.forEachIndexed { i, wheel ->
            assertTrue(insideChassis(wheel.offset), "wheel $i at ${wheel.offset}")
            assertEquals(-0.2f, wheel.offset.y, 1e-5f)
            assertEquals(before[i].radius, wheel.radius, "the radius is kept")
            assertEquals(before[i].steerable, wheel.steerable)
            assertEquals(before[i].driven, wheel.driven)
        }
        // Axles of two, front first, the -X wheel first: 0.65 of the 3 m length between the axles
        assertEquals(0.975f, vehicle.wheels[0].offset.z, 1e-4f)
        assertEquals(-0.975f, vehicle.wheels[3].offset.z, 1e-4f)
        assertTrue(vehicle.wheels[0].offset.x < 0f && vehicle.wheels[1].offset.x > 0f)

        undo.undo()
        assertEquals(before.map { it.offset }, vehicle.wheels.map { it.offset })
    }

    @Test
    fun FitWheels_OnWheelsAlreadyInPlace_AddsNoUndoStep() {
        events.publish(VehicleAction.FitWheels(vehicle))
        events.publish(VehicleAction.FitWheels(vehicle))
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun APresetOnAVehicleWithNoCollider_FitsACarSizedChassis() {
        val bare = VehicleComponent()
        GameObject("Bare").apply { addComponent(bare) }

        events.publish(VehicleAction.ApplyPreset(bare, VehiclePreset.CAR))

        val half = VehiclePresets.spec(VehiclePreset.CAR).chassisHalfExtents
        assertEquals(4, bare.wheels.size)
        bare.wheels.forEach { assertEquals(-half.y, it.offset.y, 1e-5f) }
    }
}
