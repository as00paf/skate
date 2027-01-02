package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.vehicle.DrivingLine
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriverSystem
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.RacingDrive
import com.pafoid.skate.templates.RacingField
import com.pafoid.skate.templates.RacingTemplate
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.hypot

class PathOpsTest {
    private val undo = UndoRedoManager(EventSystem(), mockk(relaxed = true))
    private val scene = Scene("Main")
    private val session = mockEditorSession(undo).also {
        val objects = GameObjectManager().apply { init(scene) }
        every { it.engine.gameObjectManager } returns objects
        every { it.engine.sceneManager.openScenes } returns mutableListOf(scene)
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement("""{"scene":"Main",$args}""").jsonObject)

    private fun ok(op: Operation<*>, args: String) = call(op, args).also { assertTrue(it is OpResult.Ok, "$args: $it") }

    private fun names(path: String) = session.entity(scene, path).children.map { it.name }
    private fun lineOf(path: String): DrivingLine {
        val component = session.entity(scene, path).requireComponent<DrivingPathComponent>()
        component.refresh()
        return requireNotNull(component.line)
    }

    private fun assertAt(expected: Vector3f, path: String) {
        val place = session.entity(scene, path).worldPosition
        assertTrue(expected.distance(place) < 1e-3f, "$path: expected $expected, was $place")
    }

    @Test
    fun AddPoint_GoesAfterTheNamedOneWithoutMovingTheLine_UndoAndRedo() {
        ok(PathOps.create, """"name":"Road","points":"$OVAL"""")
        ok(EntityOps.transform, """"entity":"Road","position":"5,1,5","rotation":"0,90,0"""")
        val before = lineOf("Road")
        ok(PathOps.addPoint, """"entity":"Road/Point_01"""")
        val added = listOf("Point_00", "Point_01", "Point_04", "Point_02", "Point_03")
        assertEquals(added, names("Road"))
        val place = session.entity(scene, "Road/Point_04").worldPosition
        assertTrue(before.pointAt(before.nearest(place)).distance(place) < 0.1f, "$place is off the line")

        undo.undo()
        assertEquals(added - "Point_04", names("Road"))
        undo.redo()
        assertEquals(added, names("Road"))

        ok(PathOps.addPoint, """"entity":"Road","position":"1,2,3"""")
        assertEquals(added + "Point_05", names("Road"))
        assertAt(Vector3f(1f, 2f, 3f), "Road/Point_05")
    }

    @Test
    fun AddPoint_AtTheEndOfAnOpenPath_LeadsOn() {
        ok(PathOps.create, """"points":[[0,0,0],[0,0,10]],"loop":false""")
        ok(PathOps.addPoint, """"entity":"Driving Path"""")
        assertAt(Vector3f(0f, 0f, 20f), "Driving Path/Point_02")
    }

    @Test
    fun Create_RefusesTooFewPoints_AndNeverTakesAUsedName() {
        assertTrue(call(PathOps.create, """"points":"0,0,0;0,0,9;0,0,9"""") is OpResult.Failed)
        assertTrue(call(PathOps.create, """"points":"$OVAL","halfWidth":0""") is OpResult.Failed)
        assertEquals(0, scene.children.size)
        repeat(2) { ok(PathOps.create, """"points":"$OVAL"""") }
        assertEquals(listOf("Driving Path", "Driving Path (1)"), scene.children.map { it.name })
        assertTrue(call(PathOps.addPoint, """"entity":"Nowhere"""") is OpResult.Failed)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Car_FollowsACreatedPathWithAnAddedPoint(backend: PhysicsBackend) {
        ok(PathOps.create, """"points":"$OVAL"""")
        ok(PathOps.addPoint, """"entity":"Driving Path/Point_03","position":"18,0,18"""")
        val line = lineOf("Driving Path")
        val start = line.pointAt(-10f).add(0f, RacingTemplate.START_HEIGHT, 0f)
        val car = RacingField.Car("Car", 0.5f, start, Math.toDegrees(line.yawAt(-10f).toDouble()).toFloat())
        val ground = GameObject("Ground").addComponent(Transform(Vector3f(0f, -1f, 0f)))
        ground.addComponent(BoxCollider3D(Vector3f(100f, 1f, 100f)))
        ground.addComponent(RigidBody3D(bodyType = BodyType.Static))
        scene.addChild(ground)
        scene.addChild(car.go)
        val world = PhysicsBackends.create(backend)
        try {
            val physics = PhysicsSystem(mockk(relaxed = true), null, world)
            val drivers = VehicleDriverSystem(physics::teleport)
            SystemManager().apply { addSystem(drivers); addSystem(physics); loadScene(scene); start() }
            scene.start()
            car.driver.driving = true
            var steps = 0
            while (car.driver.lap < 2 && steps++ < 60 * 60) {
                drivers.fixedUpdate(RacingDrive.DT)
                physics.fixedUpdate(RacingDrive.DT)
                val off = car.position.sub(line.pointAt(line.nearest(car.position)))
                val beside = hypot(off.x, off.z)
                assertTrue(!car.recovering && beside < 5f, "$beside m beside the line at ${car.driver.distance} m")
            }
            assertEquals(2, car.driver.lap, "after $steps steps at ${car.driver.distance} m")
        } finally {
            world.destroy()
        }
    }

    private companion object {
        const val OVAL = "20,0,0;0,0,-30;-20,0,0;0,0,30"
    }
}
