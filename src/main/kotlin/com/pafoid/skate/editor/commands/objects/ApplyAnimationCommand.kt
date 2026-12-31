package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.systems.skeletonOf
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.BoneNameMapper
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent

class ApplyAnimationCommand(
    private val gameObject: GameObject,
    private val newAnimation: Animation,
    private val logger: LoggerService,
    private val skipMissingBones: Boolean = false,
) : Command {
    private var failure: String? = null

    var missingBones: List<String> = emptyList()
        private set
    private var createdAnimator: Animator? = null
    private var createdSkeleton: SkeletonComponent? = null

    override fun execute() {
        failure = null
        createdAnimator?.let { created ->
            createdSkeleton?.let { gameObject.addComponent(it) }
            gameObject.addComponent(created)
            return
        }
        val skeleton = skeletonOf(gameObject)
        val existing = gameObject.getComponent<Animator>()
        failure = refusal(skeleton, existing)
        if (skeleton == null || failure != null) {
            logger.log(failure.orEmpty(), LogLevel.ERROR)
            return
        }
        addMissingSkeleton(skeleton)
        if (existing != null) {
            existing.animations.add(newAnimation)
        } else {
            createdAnimator = Animator(mutableListOf(newAnimation)).also { gameObject.addComponent(it) }
        }
        logger.log("Animation '${newAnimation.name}' added successfully!", LogLevel.ACTION)
    }

    fun wouldApply(): Boolean = refusal(skeletonOf(gameObject), gameObject.getComponent<Animator>()) == null

    private fun refusal(skeleton: Skeleton?, existing: Animator?): String? {
        val clip = newAnimation.name
        val name = gameObject.name
        if (skeleton == null) return "Animation '$clip' cannot be added: $name does not currently have a skeleton."
        val validator = existing ?: Animator()
        missingBones = validator.missingBones(skeleton, newAnimation)
        val nothingLeft = missingBones.isNotEmpty() &&
            newAnimation.channels.all { BoneNameMapper.map(it.targetNodeName) in missingBones }
        return when {
            nothingLeft -> "Animation '$clip' moves none of the bones of $name."
            !skipMissingBones && !validator.validateSkeletonCompatibility(skeleton, newAnimation) ->
                "Animation '$clip' moves ${missingBones.size} bones that $name does not have: " +
                    "${missingBones.joinToString()}. " +
                    "animation.apply leaves their tracks out with skipMissingBones."
            existing?.animations?.any { it.name == clip } == true -> "'$name' already contains '$clip' animation."
            else -> null
        }
    }

    private fun addMissingSkeleton(skeleton: Skeleton) {
        if (gameObject.getComponent<SkeletonComponent>() != null) return
        createdSkeleton = SkeletonComponent(SkeletonPose(skeleton)).also { gameObject.addComponent(it) }
    }

    override fun undo() {
        val created = createdAnimator
        if (created != null) gameObject.removeComponent(created)
        else gameObject.getComponent<Animator>()?.animations?.remove(newAnimation)
        createdSkeleton?.let { gameObject.removeComponent(it) }
    }

    override fun wasSuccessful(): Boolean = failure == null

    override fun getFailureReason(): String? = failure

    override fun getTargetName(): String = gameObject.name
}
