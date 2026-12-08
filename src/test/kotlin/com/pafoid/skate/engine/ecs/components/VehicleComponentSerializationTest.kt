package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test

/** PHY-19c: the drivetrain fields save and load; scenes saved with the old fields still load, with the new defaults. */
class VehicleComponentSerializationTest {

    private val serializer = Serializer()

    @Test
    fun vehicle_RoundTripsEveryDrivetrainField() {
        val car = VehicleComponent(
            engine = VehicleEngine(maxTorque = 300f, torqueCurve = mutableListOf(CurvePoint(0f, 1f))),
            transmission = VehicleTransmission(mode = TransmissionMode.MANUAL, gearRatios = mutableListOf(3f, 1.5f)),
            differentials = mutableListOf(VehicleDifferential(0, 1, limitedSlipRatio = 2f)),
            antiRollBars = mutableListOf(VehicleAntiRollBar(0, 1, 5000f)),
            maxPitchRollAngle = 0.8f,
        ).apply { wheels[0].lateralFriction.add(CurvePoint(40f, 0.8f)) }

        val loaded = serializer.decode<Component>(serializer.encode<Component>(car)) as VehicleComponent

        assertEquals(car, loaded)
    }

    @Test
    fun oldScene_WithRemovedVehicleFields_LoadsWithTheNewDefaults() {
        val current = serializer.json.parseToJsonElement(serializer.encode<Component>(VehicleComponent())).jsonObject
        // A PHY-39 vehicle: the flat spring / engine / tyre fields, and wheels with only offset, radius and flags
        val oldWheel = JsonObject(
            mapOf(
                "offset" to current.getValue("wheels").jsonArray[0].jsonObject.getValue("offset"),
                "radius" to JsonPrimitive(0.4f),
                "steerable" to JsonPrimitive(true),
                "driven" to JsonPrimitive(false),
            ),
        )
        val old = JsonObject(
            mapOf(
                "type" to current.getValue("type"),
                "wheels" to kotlinx.serialization.json.JsonArray(listOf(oldWheel)),
                "suspensionRestLength" to JsonPrimitive(0.25f),
                "springStiffness" to JsonPrimitive(6000f),
                "springDamping" to JsonPrimitive(700f),
                "maxSuspensionForce" to JsonPrimitive(5000f),
                "maxEngineForce" to JsonPrimitive(900f),
                "maxBrakeForce" to JsonPrimitive(1500f),
                "maxSteerAngle" to JsonPrimitive(0.6f),
                "tyreFriction" to JsonPrimitive(1.2f),
            ),
        )

        val loaded = serializer.decode<Component>(old.toString()) as VehicleComponent

        val defaults = VehicleComponent()
        assertEquals(0.6f, loaded.maxSteerAngle, "fields that still exist keep their value")
        assertEquals(1, loaded.wheels.size)
        val wheel = loaded.wheels.single()
        assertEquals(Vector3f(-0.8f, -0.3f, 1.2f), wheel.offset)
        assertEquals(0.4f, wheel.radius)
        assertEquals(true, wheel.steerable)
        assertEquals(WheelConfig(Vector3f(wheel.offset), radius = 0.4f, steerable = true), wheel, "new wheel fields take their defaults")
        assertEquals(defaults.engine, loaded.engine)
        assertEquals(defaults.transmission, loaded.transmission)
        assertEquals(defaults.antiRollBars, loaded.antiRollBars)
        assertEquals(emptyList<VehicleDifferential>(), loaded.differentials)
    }

    @Test
    fun deepCopyAndSnapshot_ShareNoMutableState() {
        val car = VehicleComponent()
        val wheel = car.wheels[0].deepCopy()
        assertNotSame(car.wheels[0].offset, wheel.offset)
        assertNotSame(car.wheels[0].longitudinalFriction, wheel.longitudinalFriction)

        val snapshot = car.settingsSnapshot()
        assertEquals(car, snapshot)
        car.engine.torqueCurve[0].y = 0.1f
        car.transmission.gearRatios[0] = 9f
        car.wheels[1].lateralFriction[1].y = 0.2f
        car.antiRollBars[0].stiffness = 1f
        assertEquals(VehicleComponent(), snapshot, "the snapshot keeps the old settings")
    }
}
