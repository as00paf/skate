package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.VehiclePreset
import com.pafoid.skate.engine.physics3d.VehiclePresets
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

/** physics.applyVehiclePreset and physics.fitWheels on a headless session of a real project (CLI-38). */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VehiclePresetOpsTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-vehicle-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val sceneName by lazy { session.scenes.first().name }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    /** A chassis: a 2 x 1 x 4 m box collider, a 1 kg body and a default vehicle. */
    private fun chassis(name: String, collider: BoxCollider3D? = BoxCollider3D(Vector3f(1f, 0.5f, 2f))): GameObject {
        val go = GameObject(name).apply {
            addComponent(RigidBody3D(mass = 1f))
            collider?.let { addComponent(it) }
            addComponent(VehicleComponent())
        }
        session.scene(sceneName).addChild(go)
        return go
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun target(entity: String) = """"scene":"$sceneName","entity":"$entity""""

    /** physics.applyVehiclePreset on [entity] with [more] arguments (a JSON object's members). */
    private fun preset(entity: String, more: String) = """{${target(entity)},$more}"""

    /** physics.fitWheels on [entity], with [more] arguments when given. */
    private fun fit(entity: String, more: String = "") =
        if (more.isEmpty()) "{${target(entity)}}" else preset(entity, more)

    private fun JsonObject.changed() = getValue("changed").jsonPrimitive.content == "true"

    @Test
    fun Operations_AreRegisteredAsEdits() {
        assertTrue(EditorOperations.find("physics.applyVehiclePreset") === PhysicsOps.applyVehiclePreset)
        assertTrue(EditorOperations.find("physics.fitWheels") === PhysicsOps.fitWheels)
        assertEquals(OpKind.EDIT, PhysicsOps.applyVehiclePreset.kind)
        assertEquals(OpKind.EDIT, PhysicsOps.fitWheels.kind)
    }

    @Test
    fun Preset_KeepsTheVehiclesSurfaceGrip() {
        val go = chassis("Chassis_Grip")
        val vehicle = requireNotNull(go.getComponent<VehicleComponent>()) { "vehicle" }
        vehicle.surfaceGrip = true

        ok(PhysicsOps.applyVehiclePreset, preset(go.name, """"preset":"kart""""))

        assertTrue(vehicle.surfaceGrip)
    }

    @Test
    fun EachPreset_FitsTheChassisAndSetsMass_OneUndoStep() {
        for (preset in VehiclePreset.entries) {
            val go = chassis("Chassis_${preset.name}")
            val vehicle = go.getComponent<VehicleComponent>()!!
            val body = go.getComponent<RigidBody3D>()!!
            val spec = VehiclePresets.spec(preset)
            val expected = VehiclePresets.create(preset, Vector3f(-1f, -0.5f, -2f), Vector3f(1f, 0.5f, 2f))

            val data = ok(PhysicsOps.applyVehiclePreset, preset(go.name, """"preset":"${preset.name.lowercase()}""""))
            assertTrue(data.changed(), preset.name)
            assertEquals("true", data.getValue("chassisFromColliders").jsonPrimitive.content)
            assertEquals(spec.mass, body.mass, preset.name)
            assertEquals(expected.wheels, vehicle.wheels, preset.name)
            assertEquals(expected.engine, vehicle.engine, preset.name)
            assertEquals(spec.airDrag to spec.downforce, vehicle.airDrag to vehicle.downforce, preset.name)
            assertEquals(Vector3f(0f, -0.5f + spec.centerOfMassHeight, 0f), body.centerOfMass, preset.name)
            assertEquals(expected.differentials, vehicle.differentials, preset.name)
            assertEquals(expected.antiRollBars, vehicle.antiRollBars, preset.name)
            val inside = vehicle.wheels.all { it.offset.y == -0.5f && it.offset.z in -2f..2f && it.offset.x in -1f..1f }
            assertTrue(inside, preset.name)
            assertEquals(preset == VehiclePreset.SLED, vehicle.wheels.all { it.runner }, preset.name)
            assertEquals(preset != VehiclePreset.SLED, vehicle.wheels.any { it.driven }, preset.name)

            val again = ok(PhysicsOps.applyVehiclePreset, preset(go.name, """"preset":"${preset.name}""""))
            assertFalse(again.changed(), "already that preset")
            assertTrue(session.undo())
            assertEquals(VehicleComponent().wheels, vehicle.wheels, "undo restores the wheels: ${preset.name}")
            assertEquals(1f, body.mass, "undo restores the mass too: ${preset.name}")
            assertEquals(Vector3f(), body.centerOfMass, "and the centre of mass: ${preset.name}")
        }
    }

    @Test
    fun Mass_OverrideOrKeep() {
        val go = chassis("Heavy")
        val body = go.getComponent<RigidBody3D>()!!
        ok(PhysicsOps.applyVehiclePreset, preset("Heavy", """"preset":"KART","mass":200"""))
        assertEquals(200f, body.mass)

        val kept = chassis("Kept")
        ok(PhysicsOps.applyVehiclePreset, preset("Kept", """"preset":"CAR","keepMass":true"""))
        val keptBody = kept.requireComponent<RigidBody3D>()
        assertEquals(1f, keptBody.mass)
        assertTrue(keptBody.centerOfMass.y < -0.5f, "the centre of mass still follows the preset")
        assertEquals(4, kept.getComponent<VehicleComponent>()!!.wheels.size)

        val noMass = failed(PhysicsOps.applyVehiclePreset, preset("Heavy", """"preset":"CAR","mass":0"""))
        assertTrue(noMass.contains("'mass'"))
    }

    @Test
    fun NoCollider_UsesTheCarChassis() {
        val bare = chassis("Bare", collider = null)
        val data = ok(PhysicsOps.applyVehiclePreset, preset("Bare", """"preset":"CAR""""))
        assertEquals("false", data.getValue("chassisFromColliders").jsonPrimitive.content)
        assertEquals(VehiclePresets.create(VehiclePreset.CAR).wheels, bare.getComponent<VehicleComponent>()!!.wheels)
    }

    @Test
    fun FitWheels_FollowsColliderOffsetAndBodyScale_KeepsRadii() {
        val go = chassis("Fitted", BoxCollider3D(Vector3f(1f, 0.5f, 2f), offset = Vector3f(0f, 0.5f, 0f)))
        (go.getComponent<Transform>() ?: Transform().also { go.addComponent(it) }).scale.set(2f)
        val vehicle = go.getComponent<VehicleComponent>()!!
        vehicle.wheels.forEach { it.radius = 0.3f }

        val data = ok(PhysicsOps.fitWheels, fit("Fitted", """"wheelbaseFraction":0.5"""))
        assertTrue(data.changed())
        val expected = VehicleComponent(wheels = vehicle.wheels.mapTo(ArrayList()) { it.deepCopy() })
        VehiclePresets.fitWheels(expected, Vector3f(-2f, 0f, -4f), Vector3f(2f, 2f, 4f), 0.5f)
        assertEquals(expected.wheels.map { it.offset }, vehicle.wheels.map { it.offset })
        val frontLeft = Vector3f(-2f + 0.2f, 0f, 2f)
        assertEquals(frontLeft, vehicle.wheels[0].offset, "front left: inset one wheel width, at the chassis bottom")
        assertTrue(vehicle.wheels.all { it.radius == 0.3f }, "radii kept")

        assertFalse(ok(PhysicsOps.fitWheels, fit("Fitted", """"wheelbaseFraction":0.5""")).changed(), "already fitted")
        assertTrue(session.undo())
        assertEquals(VehicleComponent().wheels.map { it.offset }, vehicle.wheels.map { it.offset })
    }

    @Test
    fun Failures_NameTheProblem() {
        GameObject("NoVehicle").also { session.scene(sceneName).addChild(it) }
        val car = """"preset":"CAR""""
        assertTrue(failed(PhysicsOps.applyVehiclePreset, preset("NoVehicle", car)).contains("no VehicleComponent"))
        assertTrue(failed(PhysicsOps.fitWheels, fit("NoVehicle")).contains("no VehicleComponent"))
        chassis("Odd")
        assertTrue(failed(PhysicsOps.applyVehiclePreset, preset("Odd", """"preset":"TANK"""")).contains("CAR"))
        assertTrue(failed(PhysicsOps.fitWheels, fit("Odd", """"wheelbaseFraction":1.5""")).contains("between 0 and 1"))
        chassis("Wheelless").getComponent<VehicleComponent>()!!.wheels.clear()
        assertTrue(failed(PhysicsOps.fitWheels, fit("Wheelless")).contains("no wheels"))
    }
}
