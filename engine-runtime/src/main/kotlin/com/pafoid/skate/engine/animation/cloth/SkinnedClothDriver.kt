package com.pafoid.skate.engine.animation.cloth

import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.physics3d.cloth.ClothDriver
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothSolver
import com.pafoid.skate.engine.physics3d.cloth.ClothTopology
import com.pafoid.skate.engine.physics3d.cloth.clothGrid
import org.joml.Matrix4f
import org.joml.Vector3f

/**
 * Pins a [ClothRig] to the final pose of [wearer] and writes the result to [garment], the component on the garment
 * object that holds the rig's skeleton. The garment object must share the wearer's world matrix; [world] is that matrix
 * when the cloth is built, and rest lengths and capsule radii are taken from it. The body capsules are those of the
 * wearer's `RagdollComponent`, or of the automatic ragdoll profile without one, on [ClothProfile.colliderBones].
 */
class SkinnedClothDriver(
    private val rig: ClothRig,
    private val wearer: SkeletonComponent,
    private val garment: SkeletonComponent,
    profile: ClothProfile,
    world: Matrix4f,
) : ClothDriver {
    private val proxy = rig.proxy
    private val frames = proxy.frames()
    private val toModel = Matrix4f()
    private val model = FloatArray(proxy.particleCount * 3)
    private val boneFrames = Array(proxy.particleCount) { Matrix4f() }
    private val inverseBinds = Array(proxy.particleCount) { i ->
        frames.frame(proxy.positions, i, boneFrames[i]).invertAffine(Matrix4f())
    }
    private val body = BodyCapsules(wearer, profile.colliderBones, world)
    private val point = Vector3f()
    private val target = Vector3f()

    override val topology: ClothTopology

    init {
        require(garment.pose.skeleton === rig.skeleton) { "the garment must use the rig's skeleton" }
        val rest = FloatArray(proxy.positions.size)
        for (i in 0 until proxy.particleCount) {
            world.transformPosition(bindPosition(i, point)).also { put(rest, i, it) }
        }
        topology = clothGrid(proxy.rows, proxy.columns, rest, profile, proxy.shape)
    }

    /** False while the garment is scaled to nothing: its particles have no model-space position. */
    override fun pose(world: Matrix4f, solver: ClothSolver): Boolean {
        if (world.determinantAffine() == 0f) return false
        world.invertAffine(toModel)
        for (i in 0 until proxy.particleCount) {
            world.transformPosition(animated(i))
            solver.setTarget(i, target.x, target.y, target.z)
        }
        body.pose(world, solver.capsules)
        return true
    }

    override fun apply(positions: FloatArray) {
        for (i in 0 until proxy.particleCount) {
            point.set(positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2])
            put(model, i, toModel.transformPosition(point))
        }
        val palette = garment.matrixPalette
        val bones = rig.bodyBones
        for (slot in bones.indices) palette[slot].set(wearer.matrixPalette[bones[slot]])
        for (i in 0 until proxy.particleCount) {
            frames.frame(model, i, boneFrames[i]).mulAffine(inverseBinds[i], palette[bones.size + i])
        }
        garment.markPaletteDirty()
    }

    private fun animated(i: Int): Vector3f {
        target.zero()
        for (k in i * JointRemap.SLOTS until (i + 1) * JointRemap.SLOTS) {
            val w = proxy.anchorWeights[k]
            if (w > 0f) {
                wearer.matrixPalette[proxy.anchorJoints[k]].transformPosition(bindPosition(i, point))
                target.add(point.mul(w))
            }
        }
        return target
    }

    private fun bindPosition(i: Int, out: Vector3f): Vector3f =
        out.set(proxy.positions[i * 3], proxy.positions[i * 3 + 1], proxy.positions[i * 3 + 2])

    private fun put(out: FloatArray, i: Int, p: Vector3f) {
        out[i * 3] = p.x
        out[i * 3 + 1] = p.y
        out[i * 3 + 2] = p.z
    }
}
