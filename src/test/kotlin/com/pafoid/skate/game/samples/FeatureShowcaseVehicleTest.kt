package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** SCR-12: the showcase's vehicle script drives `[Vehicle] Car` from project actions and brakes on an overlap hit. */
class FeatureShowcaseVehicleTest {

    private val source = FeatureShowcase::class.java.getResourceAsStream("/samples/showcase/${FeatureShowcase.VEHICLE_SCRIPT}")!!
        .bufferedReader().use { it.readText() }

    private class Rig(properties: Map<String, String>, val drive: Float, barrierAhead: Boolean) {
        val vehicle = VehicleComponent()
        val front = Material(baseColor = Vector4f(1f))
        val errors = mutableListOf<ScriptError>()
        var boxCenter: Vector3f? = null
        private val root = Scene().apply {
            addChild(GameObject(FeatureShowcase.VEHICLE_BARRIER_FRONT).addComponent(Transform())
                .addComponent(RenderComponent(material = front)))
        }
        private val car = GameObject(FeatureShowcase.VEHICLE_CAR).addComponent(Transform()).addComponent(vehicle)
        val component = ScriptComponent(FeatureShowcase.VEHICLE_SCRIPT, properties.toMutableMap()).also { car.addComponent(it) }
        private val input = object : ScriptInput {
            override fun isKeyDown(key: Int) = false
            override fun isKeyPressed(key: Int) = false
            override fun isKeyReleased(key: Int) = false
            override fun isMouseButtonDown(button: Int) = false
            override fun action(name: String) = when (name) {
                FeatureShowcase.DRIVE_ACTION -> drive
                FeatureShowcase.STEER_ACTION -> -0.5f
                else -> 0f
            }
        }
        private val physics = object : ScriptPhysics {
            override val gravity = Vector3f(0f, -9.81f, 0f)
            override fun raycast(from: Vector3f, to: Vector3f): Float? = null
            override fun overlapBox(center: Vector3f, halfExtents: Vector3f, yawDegrees: Float): List<ScriptEntity> {
                boxCenter = Vector3f(center)
                return if (barrierAhead) listOf(ScriptEntityImpl(root.children.first())) else emptyList()
            }
        }

        fun run(source: String) {
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(KotlinScriptHost()) },
                services = ScriptServices(input = input, physics = physics),
                sceneRoot = { root },
                onError = { errors += it },
                readSource = { source },
            )
            runtime.update(listOf(component), 1f / 60f)
            runtime.stop()
        }
    }

    @Test
    fun VehicleScript_DeclaresPowerMaxSpeedAssistAndLookAhead() {
        assertEquals(listOf("power", "maxSpeed", "assist", "lookAhead"), ScriptParameters.parse(source).map { it.name })
    }

    @Test
    fun VehicleScript_DrivesFromTheActions_AndQueriesAheadOfTheCar() {
        val rig = Rig(emptyMap(), drive = 1f, barrierAhead = false).apply { run(source) }

        assertEquals(emptyList(), rig.errors)
        assertEquals(0.8f, rig.vehicle.throttle, 1e-5f)
        assertEquals(-0.5f, rig.vehicle.steering)
        assertEquals(0f, rig.vehicle.brake)
        assertEquals(0.9f + 0.75f, rig.boxCenter!!.z, 1e-4f)
        assertEquals(Vector4f(0.95f, 0.8f, 0.2f, 1f), rig.front.baseColor)
    }

    @Test
    fun VehicleScript_BarrierAhead_TurnsRedAndBrakes() {
        val rig = Rig(emptyMap(), drive = 1f, barrierAhead = true).apply { run(source) }

        assertEquals(emptyList(), rig.errors)
        assertEquals(0f, rig.vehicle.throttle)
        assertEquals(1f, rig.vehicle.brake)
        assertEquals(Vector4f(0.95f, 0.2f, 0.15f, 1f), rig.front.baseColor)
    }

    @Test
    fun VehicleScript_AssistOffAndPowerParameter_DriveIntoTheBarrier() {
        val rig = Rig(mapOf("assist" to "false", "power" to "1.0"), drive = 1f, barrierAhead = true).apply { run(source) }

        assertEquals(emptyList(), rig.errors)
        assertEquals(1f, rig.vehicle.throttle)
        assertEquals(0f, rig.vehicle.brake)
    }

    @Test
    fun VehicleScript_Reversing_QueriesBehindTheCar() {
        val rig = Rig(mapOf("lookAhead" to "4"), drive = -1f, barrierAhead = false).apply { run(source) }

        assertEquals(-0.8f, rig.vehicle.throttle, 1e-5f)
        assertEquals(-(0.9f + 2f), rig.boxCenter!!.z, 1e-4f)
    }

    @Test
    fun InputActions_DriveSteerAndBrake_AreKeyboardOnlyAndValid() {
        val set = FeatureShowcase.inputActions()
        listOf(FeatureShowcase.DRIVE_ACTION, FeatureShowcase.STEER_ACTION, FeatureShowcase.BRAKE_ACTION).forEach { id ->
            val action = set.action(id)!!
            assertTrue(action.defaults.all { it is com.pafoid.skate.engine.input.ActionBinding.Key }, id)
        }
        val codeIds = UiNavigationActions.register(ActionMap()).definitions().mapTo(HashSet()) { it.id }
        assertEquals(emptyList(), ProjectActionSet.fromJson(set.toJson()).validate(codeIds).issues)
    }
}
