package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelConfig
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.samples.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** PHY-39: VehicleComponent and JointComponent inspector logic, ranges and translations. */
class VehicleJointInspectorTest {

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        if (locale != "en") setLocale(locale)
    }

    private fun range(f: String) = FieldRange.of(VehicleComponent::class.java.getDeclaredField(f))

    @Test
    fun vehicleFields_HaveRanges() {
        for (f in listOf("differentialLimitedSlipRatio", "maxSteerAngle", "maxPitchRollAngle")) {
            assertTrue(range(f).bounded, f)
            assertTrue(range(f).clamp(-1f) >= 0f, "$f is never negative")
        }
        assertEquals(1.01f, range("differentialLimitedSlipRatio").clamp(0f))
        assertEquals(1.5f, range("maxSteerAngle").clamp(10f))
        assertEquals(0.05f, VehicleWheels.radiusRange.clamp(0f))
        assertEquals(3f, VehicleWheels.radiusRange.clamp(9f))
    }

    @Test
    fun replaced_ChangesOneWheel_ClampsItsRadius_AndCopies() {
        val wheels = VehicleComponent().wheels
        val edited = VehicleWheels.replaced(wheels, 1, wheels[1].copy(radius = 50f))
        assertEquals(3f, edited[1].radius)
        assertEquals(0.35f, wheels[1].radius, "the component's list is untouched")
        assertNotSame(wheels[0].offset, edited[0].offset)
        assertNotSame(wheels[0].longitudinalFriction, edited[0].longitudinalFriction, "undo states share no curve")
        assertNotSame(wheels[0].lateralFriction, edited[0].lateralFriction)
        assertEquals(wheels[0], edited[0])
    }

    @Test
    fun added_PutsANewWheelBehindTheLast_WithItsFlags() {
        val wheels = VehicleComponent().wheels
        val added = VehicleWheels.added(wheels)
        assertEquals(5, added.size)
        val last = wheels.last()
        assertEquals(Vector3f(last.offset).sub(0f, 0f, VehicleWheels.NEW_WHEEL_SPACING), added.last().offset)
        assertEquals(last.driven, added.last().driven)
        assertEquals(-1.2f, last.offset.z, "the original wheel did not move")
        assertEquals(listOf(WheelConfig()), VehicleWheels.added(emptyList()))
    }

    @Test
    fun removed_DropsOnlyThatWheel() {
        val wheels = VehicleComponent().wheels
        val removed = VehicleWheels.removed(wheels, 0)
        assertEquals(wheels.drop(1), removed)
    }

    @Test
    fun changes_AreOneUndoableEditOfTheWheelsField() {
        val vehicle = VehicleComponent()
        val after = VehicleWheels.removed(vehicle.wheels, 3)
        val changes = VehicleWheels.changes(vehicle, after)
        val change = changes.getValue(VehicleWheels.wheelsField)
        assertEquals(vehicle.wheels, change.before)
        assertEquals(after, change.after)
        assertEquals(1, changes.size)
    }

    @Test
    fun jointCandidates_AreTheOtherRigidBodies_AndDropsAcceptOnlyThem() {
        val owner = GameObject("Owner").addComponent(RigidBody3D())
        val other = GameObject("Other").addComponent(RigidBody3D())
        val plain = GameObject("Plain")
        val scene = Scene("S").apply { addChild(owner); addChild(other); addChild(plain) }

        val candidates = JointBodies.candidates(scene, owner)
        assertEquals(listOf(other), candidates)
        assertEquals(other.guid, JointBodies.dropGuid(candidates, other))
        assertNull(JointBodies.dropGuid(candidates, owner), "a joint cannot connect to its own body")
        assertNull(JointBodies.dropGuid(candidates, plain), "only rigid bodies can be connected")
        assertNull(JointBodies.dropGuid(candidates, null))
    }

    /** The Feature Showcase objects docs/testing/PHY-39.md uses. */
    @Test
    fun showcase_HasTheCarAndTheJointsTheManualTestUses() {
        val assets = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
            every { it.getTexture(any()) } returns Texture()
        }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
        val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })
        fun obj(name: String) = scene.children.single { it.name == name }

        val car = obj(FeatureShowcase.VEHICLE_CAR).getComponent<VehicleComponent>()!!
        assertEquals(4, car.wheels.size)
        assertEquals(5, VehicleWheels.added(car.wheels).size)

        val slider = obj("[Joints] SliderBlock")
        assertEquals("", slider.getComponent<JointComponent>()!!.connectedBodyGuid, "starts anchored to the world")
        val pendulum = obj("[Joints] HingePendulum")
        val candidates = JointBodies.candidates(scene, slider)
        assertEquals(pendulum.guid, JointBodies.dropGuid(candidates, pendulum))
        assertNull(JointBodies.dropGuid(candidates, obj("Camera")), "the camera has no rigid body")
    }

    @Test
    fun fieldsAndWheelRows_HaveTranslatedLabelsAndTooltips() {
        val en = strings("en")
        val fr = strings("fr")
        val keys = listOf("engine", "transmission", "differentials", "differentialLimitedSlipRatio", "antiRollBars",
            "maxSteerAngle", "maxPitchRollAngle", "wheels", "wheel.offset", "wheel.radius", "wheel.steerable",
            "wheel.driven", "wheel.add", "wheel.remove").map { "component.VehicleComponent.$it" } +
            "component.JointComponent.connectedBodyGuid"
        for (k in keys) for (suffix in listOf("", ".tooltip")) {
            val key = k + suffix
            val e = en.getString(key)
            val f = fr.getString(key)
            assertFalse(e.startsWith("!!"), key)
            assertFalse(f.startsWith("!!"), key)
            assertTrue(e != f, "$key is not translated")
        }
        assertEquals("Roue 2 (motrice)", fr.getString("component.VehicleComponent.wheel.title", 2, fr.getString("component.VehicleComponent.wheel.role.drive")))
        assertEquals("Wheels (4)", en.getString("component.VehicleComponent.wheels.count", 4))
    }
}
