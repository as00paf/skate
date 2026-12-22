package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBuilder
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import com.pafoid.skate.engine.utils.SkeletonMath
import com.sun.management.ThreadMXBean
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ClothBodyCapsulesTest {
    private val models = JacketModels()
    private val james = models.james
    private val automatic = RagdollBuilder.autoProfile(james)
    private val wide = automatic.deepCopy().also { p -> p.bodies.forEach { it.radius *= 1.3f } }
    private val uncovered = ClothProfile(colliderBones = emptyList())

    private inner class Worn(
        val profile: ClothProfile = ClothProfile(),
        ragdoll: RagdollProfile? = null,
        val world: Matrix4f = Matrix4f(),
    ) {
        private val body = SkeletonComponent(SkeletonPose(james.copy()))
        private val rig = models.build(profile)
        private val driver: SkinnedClothDriver
        private val positions: FloatArray
        private val point = Vector3f()
        val solver: ClothSolver

        init {
            val wearer = GameObject("James").addComponent(body)
            ragdoll?.let { wearer.addComponent(RagdollComponent(profile = it)) }
            driver = SkinnedClothDriver(rig, body, SkeletonComponent(SkeletonPose(rig.skeleton)), profile, world)
            solver = ClothSolver(driver.topology, profile)
            solver.gravity.add(world.transformDirection(Vector3f(0f, 0f, PUSH_FROM_BEHIND)))
            positions = FloatArray(solver.particleCount * 3)
        }

        fun bendLegs(angle: Float) {
            for (name in LEGS) body.pose.localTransforms[bone(name).index].rotateX(angle)
            SkeletonMath.buildSkinMatrices(body.pose, body.matrixPalette)
        }

        fun frame() {
            check(driver.pose(world, solver)) { "no pose" }
            solver.advance(1f / 60f)
            for (i in 0 until solver.particleCount) {
                solver.renderPosition(i, point)
                positions[i * 3] = point.x
                positions[i * 3 + 1] = point.y
                positions[i * 3 + 2] = point.z
            }
            driver.apply(positions)
        }

        fun crouch(afterFrame: () -> Unit = {}) {
            repeat(30) { frame() }
            repeat(CROUCH_FRAMES) {
                bendLegs(CROUCH / CROUCH_FRAMES)
                frame()
                afterFrame()
            }
            repeat(60) { frame() }
        }

        /** How far the deepest free particle is inside the capsule [body] gives [name], measured from the joints. */
        fun depth(name: String, body: RagdollProfile): Float {
            val shape = body.bodies.first { it.bone == name }
            val radius = shape.radius * world.getScale(Vector3f()).y
            val from = joint(name)
            val axis = joint(shape.end).sub(from)
            val length = axis.length()
            axis.div(length)
            val near = minOf(radius, length / 2f)
            val far = maxOf(length - radius, length / 2f)
            return (rig.proxy.columns until solver.particleCount).maxOf { i ->
                val offset = solver.position(i, Vector3f()).sub(from)
                val along = offset.dot(axis).coerceIn(near, far)
                radius - offset.sub(Vector3f(axis).mul(along)).length()
            }
        }

        private fun joint(name: String): Vector3f {
            val bone = bone(name)
            val bind = Matrix4f(bone.inverseBindMatrix).invert().getTranslation(Vector3f())
            return world.transformPosition(body.matrixPalette[bone.index].transformPosition(bind))
        }

        private fun bone(name: String) = checkNotNull(james.getBoneByName(name)) { "no bone $name" }
    }

    @Test
    fun WearerWithoutARagdoll_PushesTheJacketOutOfTheHipsAndUpperLegs() {
        val turned = Matrix4f().translation(3f, 1f, -2f).rotateY(0.7f)
        for (world in listOf(Matrix4f(), turned, Matrix4f(turned).scale(1.2f))) {
            val through = Worn(uncovered, world = world).also { it.crouch() }
            val worn = Worn(world = world).also { it.crouch() }
            for (bone in PUSHED) {
                assertTrue(through.depth(bone, automatic) > 0.01f, "$bone: ${through.depth(bone, automatic)} m inside")
                assertTrue(worn.depth(bone, automatic) < OUTSIDE, "$bone: ${worn.depth(bone, automatic)} m inside")
            }
        }
    }

    @Test
    fun WearerWithARagdoll_PushesTheJacketOutOfItsOwnProfile() {
        val slim = Worn().also { it.crouch() }
        val worn = Worn(ragdoll = wide).also { it.crouch() }
        for (bone in PUSHED) {
            assertTrue(slim.depth(bone, wide) > 0.005f, "$bone: ${slim.depth(bone, wide)} m inside the wide body")
            assertTrue(worn.depth(bone, wide) < OUTSIDE, "$bone: ${worn.depth(bone, wide)} m inside the wide body")
        }
    }

    @Test
    fun Capsules_FollowTheBonesDuringTheMotion() {
        val worn = Worn()
        var deepest = -1f
        worn.crouch { deepest = maxOf(deepest, PUSHED.maxOf { worn.depth(it, automatic) }) }
        assertTrue(deepest < 0.002f, "$deepest m inside while the legs rise")
    }

    @Test
    fun ColliderBones_PickTheBodiesOfTheProfile() {
        fun count(bones: List<String>, ragdoll: RagdollProfile? = null) =
            Worn(ClothProfile(colliderBones = bones), ragdoll).also { it.frame() }.solver.capsules.count

        val legless = automatic.deepCopy().also { p -> p.bodies.removeIf { it.bone in LEGS } }
        val foreign = RagdollProfile(automatic.deepCopy().bodies.take(1).onEach { it.bone = "Tail" }.toMutableList())
        assertEquals(4, count(ClothProfile().colliderBones))
        assertEquals(0, count(emptyList()))
        assertEquals(1, count(listOf("mixamorig:Hips", "Hips", "", "Tail")))
        assertEquals(2, count(ClothProfile().colliderBones, legless), "bones without a body get no capsule")
        assertEquals(4, count(ClothProfile().colliderBones, RagdollProfile()), "an empty profile is automatic")
        assertEquals(4, count(ClothProfile().colliderBones, foreign), "so is one for another rig")
    }

    @Test
    fun Frames_DoNotAllocate() {
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        val id = Thread.currentThread().id
        val worn = Worn(ragdoll = wide)
        var allocated = 0L
        fun frame(i: Int) {
            worn.bendLegs(if (i / 20 % 2 == 0) 0.05f else -0.05f)
            val before = threads.getThreadAllocatedBytes(id)
            worn.frame()
            allocated += threads.getThreadAllocatedBytes(id) - before
        }
        repeat(400) { frame(it) }
        allocated = 0
        repeat(400) { frame(it) }
        assertTrue(allocated / 400 < 16, "${allocated / 400} bytes per frame")
    }

    private companion object {
        val LEGS = listOf("LeftUpLeg", "RightUpLeg")
        val PUSHED = LEGS + "Hips"
        const val PUSH_FROM_BEHIND = 25f
        const val CROUCH = 2.4f
        const val CROUCH_FRAMES = 20
        const val OUTSIDE = -0.005f
    }
}
