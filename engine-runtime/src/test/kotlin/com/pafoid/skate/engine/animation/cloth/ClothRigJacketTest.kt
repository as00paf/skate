package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.animation.retarget.JointRemapResult
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AnimationSystem
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The real jacket on the real James rig. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ClothRigJacketTest {
    private val loader = AssimpLoader(
        mockk(relaxed = true),
        mockk<VAOLoader> {
            every {
                loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } answers {
                MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
            }
        },
    )
    private val jacket = loader.loadModel("assets/Models/skate_jacket.glb")
    private val source = checkNotNull(jacket.skeleton) { "the jacket has no skeleton" }
    private val james = checkNotNull(loader.loadModel("assets/Models/james.glb").skeleton) { "James has no skeleton" }
    private val bodyJoints = when (val remap = JointRemap.remap(jacket.mesh, source, james)) {
        is JointRemapResult.Remapped -> remap.joints
        is JointRemapResult.Refused -> error(remap.reason)
    }

    fun profiles() = listOf(
        ClothProfile(),
        ClothProfile(freeBelowBone = "Spine1", freeBelowOffset = 0f),
        ClothProfile(rows = 4, freeBelowBone = "Spine", pinBones = listOf("Hips", "", "Spine")),
    )

    private fun build(profile: ClothProfile): ClothRig =
        when (val result = ClothRig.build(jacket.mesh, source, james, profile)) {
            is ClothRigResult.Built -> result.rig
            is ClothRigResult.Refused -> error(result.reason)
        }

    private fun boneHeight(name: String) = checkNotNull(james.getBoneByName(name)) { "no bone $name" }
        .let { Matrix4f(it.inverseBindMatrix).invert().getTranslation(Vector3f()).y }

    private fun cut(profile: ClothProfile) = boneHeight(profile.freeBelowBone) + profile.freeBelowOffset

    private inner class Worn(val profile: ClothProfile, val world: Matrix4f) {
        val rig = build(profile)
        val body = SkeletonComponent(SkeletonPose(james.copy()))
        val garment = SkeletonComponent(SkeletonPose(rig.skeleton))
        val driver = SkinnedClothDriver(rig, body, garment, profile, world)
        private val solver = ClothSolver(driver.topology, profile)

        fun targets(): FloatArray {
            assertTrue(driver.pose(world, solver))
            val out = FloatArray(solver.particleCount * 3)
            val p = Vector3f()
            for (i in 0 until solver.particleCount) solver.target(i, p).get(out, i * 3)
            return out
        }

        fun rest() = driver.apply(targets())

        fun pose(vararg bones: Pair<String, Matrix4f>) {
            for ((name, turn) in bones) {
                val index = checkNotNull(james.getBoneByName(name)) { "no bone $name" }.index
                body.pose.localTransforms[index].mul(turn)
            }
            SkeletonMath.buildSkinMatrices(body.pose, body.matrixPalette)
        }

        /** Distance of every vertex from where the wearer's own skinning puts it, by bind height. */
        fun differences(): List<Pair<Float, Float>> = jacket.mesh.flatMapIndexed { p, part ->
            (0 until part.vertices.size / 3).map { v ->
                val today = skin(part.vertices, bodyJoints[p], part.weights, body.matrixPalette, v)
                val cloth = skin(part.vertices, rig.skins[p].joints, rig.skins[p].weights, garment.matrixPalette, v)
                part.vertices[v * 3 + 1] to today.distance(cloth)
            }
        }
    }

    private fun Vector3f.get(out: FloatArray, o: Int) {
        out[o] = x
        out[o + 1] = y
        out[o + 2] = z
    }

    private fun skin(
        xyz: FloatArray,
        joints: IntArray,
        weights: FloatArray,
        palette: Array<Matrix4f>,
        v: Int,
    ): Vector3f {
        val out = Vector3f()
        for (k in v * 4 until v * 4 + 4) {
            if (weights[k] == 0f) continue
            val p = Vector3f(xyz[v * 3], xyz[v * 3 + 1], xyz[v * 3 + 2])
            out.add(palette[joints[k]].transformPosition(p).mul(weights[k]))
        }
        return out
    }

    @ParameterizedTest
    @MethodSource("profiles")
    fun Weights_SumToOneOverAtMostFourBonesOfThePalette(profile: ClothProfile) {
        val rig = build(profile)
        for ((p, skin) in rig.skins.withIndex()) {
            val vertices = jacket.mesh[p].vertices.size / 3
            assertEquals(vertices * 4, skin.joints.size, "four slots per vertex")
            assertEquals(vertices * 4, skin.weights.size)
            assertTrue(skin.joints.all { it in 0 until rig.skeleton.boneCount })
            assertTrue(skin.weights.all { it in 0f..1.0001f })
            for (v in 0 until vertices) {
                val sum = (v * 4 until v * 4 + 4).sumOf { skin.weights[it].toDouble() }
                assertEquals(1.0, sum, 1e-3, "vertex $v")
            }
        }
    }

    @ParameterizedTest
    @MethodSource("profiles")
    fun VerticesAboveTheCut_KeepTheirBonesAndWeights(profile: ClothProfile) {
        val rig = build(profile)
        val cut = cut(profile)
        jacket.mesh.forEachIndexed { p, part ->
            val skin = rig.skins[p]
            val (kept, free) = (0 until part.vertices.size / 3).partition { part.vertices[it * 3 + 1] >= cut }
            assertTrue(free.size > 50, "${free.size} free vertices")
            assertTrue(kept.size > 3000, "${kept.size} vertices stay on the body")
            for (k in kept.flatMap { it * 4 until it * 4 + 4 }) {
                assertEquals(part.weights[k], skin.weights[k])
                if (part.weights[k] > 0f) assertEquals(bodyJoints[p][k], rig.bodyBones[skin.joints[k]])
            }
        }
    }

    @ParameterizedTest
    @MethodSource("profiles")
    fun Palette_FitsTheGlEsLimit(profile: ClothProfile) {
        val rig = build(profile)
        assertEquals(rig.bodyBones.size + rig.proxy.particleCount, rig.skeleton.boneCount)
        assertTrue(rig.skeleton.boneCount <= 56, "${rig.skeleton.boneCount} palette bones")
        val names = JointRemap.names(rig.skeleton)
        val table = JointRemap.table(names.take(rig.bodyBones.size), JointRemap.names(james))
        assertEquals(rig.bodyBones.toList(), table.toList(), "body bones keep their names")
        assertEquals(names.size, names.filterNotNull().toSet().size, "names are unique")
    }

    @ParameterizedTest
    @MethodSource("profiles")
    fun BindPose_LooksLikeTheWearersOwnSkinning(profile: ClothProfile) {
        val turned = Matrix4f().translation(3f, 1f, -2f).rotateY(0.7f)
        for (world in listOf(Matrix4f(), turned, Matrix4f(turned).scale(1.2f))) {
            val worn = Worn(profile, world)
            assertTrue(worn.differences().all { it.second < 1e-5f }, "before the first cloth frame")
            worn.rest()
            assertEquals(0f, worn.differences().maxOf { it.second }, 2e-5f)
        }
    }

    @ParameterizedTest
    @MethodSource("profiles")
    fun AnimatedPose_AtRest_StaysCloseToTheWearersSkinning(profile: ClothProfile) {
        val worn = Worn(profile, Matrix4f().translation(1f, 0f, 2f))
        worn.pose("Hips" to Matrix4f().rotateY(0.6f), "Spine" to Matrix4f().rotateX(0.25f))
        worn.rest()
        val (above, below) = worn.differences().partition { it.first >= cut(profile) }
        assertEquals(0f, above.maxOf { it.second }, 1e-5f, "the collar is the wearer's skin")
        assertTrue(below.maxOf { it.second } < 0.05f, "hem off by ${below.maxOf { it.second }} m")
    }

    @Test
    fun TopRow_IsPinnedToOneBoneAndSitsOnTheCut() {
        val profile = ClothProfile(rows = 4, freeBelowBone = "Spine", pinBones = listOf("Hips", "", "Spine"))
        val proxy = build(profile).proxy
        val hips = checkNotNull(james.getBoneByName("Hips")).index
        val spine = checkNotNull(james.getBoneByName("Spine")).index
        assertEquals(hips, proxy.anchorJoints[0])
        assertEquals(spine, proxy.anchorJoints[8])
        for (c in 0 until proxy.columns) {
            assertEquals(1f, proxy.anchorWeights[c * 4])
            assertEquals(cut(profile), proxy.positions[c * 3 + 1], 1e-5f)
        }
        val hem = jacket.mesh.minOf { part -> (part.vertices.indices step 3).minOf { part.vertices[it + 1] } }
        assertEquals(hem, proxy.positions[(proxy.particleCount - 1) * 3 + 1], 1e-5f, "the last row is on the hem")
        for (i in 0 until proxy.particleCount) {
            val radius = Vector3f(proxy.positions[i * 3], 0f, proxy.positions[i * 3 + 2]).length()
            assertTrue(radius in 0.08f..0.25f, "particle $i is on the jacket: $radius m from the spine")
        }
    }

    @Test
    fun MovedParticles_CarryTheHemAndLeaveTheCollar() {
        val worn = Worn(ClothProfile(freeBelowBone = "Spine1", freeBelowOffset = 0f), Matrix4f().rotateY(1f))
        val positions = worn.targets()
        val push = worn.world.transformDirection(Vector3f(0f, 0f, -0.1f))
        for (i in worn.rig.proxy.columns until worn.rig.proxy.particleCount) {
            positions[i * 3] += push.x
            positions[i * 3 + 1] += push.y
            positions[i * 3 + 2] += push.z
        }
        worn.driver.apply(positions)
        val (above, below) = worn.differences().partition { it.first >= cut(worn.profile) }
        assertEquals(0f, above.maxOf { it.second }, 1e-5f)
        val hem = below.sortedBy { it.first }.take(50)
        val moved = hem.minOf { it.second }.rangeTo(hem.maxOf { it.second })
        assertTrue(moved.start > 0.07f && moved.endInclusive < 0.13f, "hem moved $moved")
    }

    @Test
    fun InAScene_WindMovesTheHem_AndAnimationLeavesTheGarmentAlone() {
        val profile = ClothProfile(freeBelowBone = "Spine1", freeBelowOffset = 0f)
        val worn = Worn(profile, Matrix4f().translation(0f, 1f, 0f))
        val cloth = ClothComponent(profile).also { it.driver = worn.driver }
        val child = GameObject("Equip:TORSO").addComponent(Transform().also { it.worldMatrix.set(worn.world) })
            .addComponent(worn.garment)
            .addComponent(cloth)
        val scene = Scene("cloth").apply { isRunning = true }
        scene.addComponent(EnvironmentComponent().apply { windSpeed = 12f })
        scene.addChild(child)

        val before = worn.garment.paletteVersion
        AnimationSystem().also { it.init(scene) }.update(1f / 60f)
        assertEquals(before, worn.garment.paletteVersion, "no Animator: not animated")

        val system = ClothSystem().also { it.init(scene) }
        repeat(120) { system.update(1f / 60f) }
        assertTrue(cloth.simulating)
        val (above, below) = worn.differences().partition { it.first >= cut(profile) }
        assertEquals(0f, above.maxOf { it.second }, 1e-5f)
        val moved = below.maxOf { it.second }
        assertTrue(moved > 0.02f && moved < profile.maxDistanceBottom * 1.5f, "the hem moved $moved m")
    }

    @Test
    fun SkeletonBounds_CoverTheJacketAtFullMaxDistance() {
        val worn = Worn(ClothProfile(freeBelowBone = "Spine1", freeBelowOffset = 0f), Matrix4f())
        val center = worn.garment.boundsCenter
        val farthest = jacket.mesh.maxOf { part ->
            (part.vertices.indices step 3).maxOf {
                center.distance(part.vertices[it], part.vertices[it + 1], part.vertices[it + 2])
            }
        }
        val reach = farthest + worn.profile.maxDistanceBottom
        assertTrue(reach <= worn.garment.boundsRadius, "$reach m from the centre")
    }

    @Test
    fun Apply_ReplacesOnlyTheSkin_AndLeavesTheSharedModel() {
        val original = jacket.mesh.map { it.joints.copyOf() to it.weights.copyOf() }
        val rig = build(ClothProfile())
        val worn = rig.apply(jacket.mesh)
        jacket.mesh.forEachIndexed { i, part ->
            assertTrue(part.joints.contentEquals(original[i].first))
            assertTrue(part.weights.contentEquals(original[i].second))
            assertTrue(worn[i].vertices === part.vertices)
            assertTrue(worn[i].joints === rig.skins[i].joints)
        }
    }

    @Test
    fun UnknownBonesAndAnEmptyFreeRegion_AreRefusedWithAReason() {
        fun reason(profile: ClothProfile, wearer: Skeleton = james) =
            (ClothRig.build(jacket.mesh, source, wearer, profile) as? ClothRigResult.Refused)?.reason.orEmpty()
        assertTrue("Tail" in reason(ClothProfile(freeBelowBone = "Tail")))
        assertTrue("Wing" in reason(ClothProfile(pinBones = listOf("Hips", "Wing"))))
        assertTrue("below the cloth cut" in reason(ClothProfile(freeBelowBone = "LeftFoot")))
        assertTrue("over the limit" in reason(ClothProfile(rows = 10, columns = 10)))
        assertTrue("not in the target skeleton" in reason(ClothProfile(), Skeleton(james.rootBone.copy(), 3)))
    }
}
