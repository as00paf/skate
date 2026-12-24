package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Vector3f

/** The default character in its idle, posed by a hold one frame at a time. */
internal class HeldBody {
    val hold = WeaponHold()
    val motion = HoldMotion()
    val component = SkeletonComponent(SkeletonPose(SKELETON))

    init {
        rest()
    }

    fun rest() {
        val locals = component.pose.localTransforms
        IDLE.update(0.5f, SKELETON)
        SKELETON.getAllBones().filter { it.index in locals.indices }.forEach { locals[it.index].set(it.localTransform) }
    }

    /** One frame at 60 Hz: the animation, then the arms over it. */
    fun step(input: HoldInput) {
        motion.update(FRAME, input, hold)
        rest()
        hold.apply(SKELETON, component.pose.localTransforms)
        SkeletonMath.buildSkinMatrices(component.pose, component.matrixPalette)
    }

    fun run(seconds: Float, input: HoldInput) = repeat((seconds / FRAME).toInt()) { step(input) }

    fun palm(side: CarrySide): Vector3f =
        requireNotNull(hold.palm(SKELETON, component.pose.globalTransforms, side)).position

    fun bone(name: String): Vector3f {
        val index = SKELETON.getAllBones().first { it.name.endsWith(name) }.index
        return component.pose.globalTransforms[index].getTranslation(Vector3f())
    }

    /** Metres from the farther palm to its grip on the object. */
    fun offGrip(): Float {
        val right = palm(CarrySide.RIGHT).distance(hold.main.on(hold.placed).position)
        val left = palm(CarrySide.LEFT).distance(hold.support.on(hold.placed).position)
        return if (hold.supportWeight > 0f) maxOf(right, left) else right
    }

    companion object {
        const val FRAME = 1 / 60f

        val SKELETON: Skeleton by lazy {
            val loader = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true))
            requireNotNull(loader.loadModel("assets/Models/james.glb").skeleton)
        }
        private val IDLE: Animation by lazy { AnimationLoader().loadAnimations("assets/Animations/idle_0.fbx").first() }
    }
}
