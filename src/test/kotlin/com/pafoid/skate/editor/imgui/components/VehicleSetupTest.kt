package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** When the Vehicle inspector leads with the preset card. */
class VehicleSetupTest {

    @Test
    fun AVehicleAsAdded_OrWithNoWheels_GetsThePresetCard() {
        assertTrue(VehicleSetup.needsSetup(VehicleComponent()))
        assertTrue(VehicleSetup.needsSetup(VehicleComponent().apply { wheels.clear() }))
    }

    @Test
    fun AVehicleSetUpOrEdited_GetsTheCompactRow() {
        assertFalse(VehicleSetup.needsSetup(VehiclePresets.create(VehiclePreset.KART)))
        assertFalse(VehicleSetup.needsSetup(VehicleComponent().apply { maxSteerAngle = 0.3f }))
    }

    @Test
    fun TheNoColliderHint_FollowsTheEntitysColliders() {
        val vehicle = VehicleComponent()
        val go = GameObject("Car").apply { addComponent(vehicle) }
        assertFalse(VehicleSetup.hasChassis(vehicle))
        go.addComponent(BoxCollider3D())
        assertTrue(VehicleSetup.hasChassis(vehicle))
    }

    @Test
    fun EveryPreset_HasItsOwnKey() {
        assertEquals(
            listOf("vehicle.setup.preset.car", "vehicle.setup.preset.kart", "vehicle.setup.preset.sled"),
            VehiclePreset.entries.map(VehicleSetup::presetKey),
        )
    }

    @Test
    fun TheSummary_CountsSteeringAndDrivenWheels() {
        val strings = mockk<StringManager> {
            every { getString("vehicle.setup.summary", *anyVararg()) } answers {
                @Suppress("UNCHECKED_CAST")
                (args[1] as Array<Any?>).joinToString(",")
            }
        }
        assertEquals("4,2,2", VehicleSetup.summary(strings, VehicleComponent()))
    }

    @Test
    fun TheRuntimeInputs_AreAmongTheFieldsTheInspectorSkips() {
        // reflectedOnly draws only the fields it names; the rest of this set is skipped
        listOf("throttle", "steering", "brake", "handBrake", "engineRpm", "currentGear", "maxSteerAngle").forEach {
            assertTrue(it in vehicleFieldNames, it)
        }
    }

    @Test
    fun TheRunnerCheckbox_ReplacesOnlyThatWheel_AsARunner() {
        val wheels = VehicleComponent().wheels
        val next = VehicleWheels.replaced(wheels, 1, wheels[1].copy(runner = true))
        assertEquals(listOf(false, true, false, false), next.map { it.runner })
        assertFalse(wheels[1].runner, "the vehicle's own list is untouched until the command runs")
    }
}
