package com.pafoid.skate.engine.gameplay.skate.prefabs
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips
import com.pafoid.skate.engine.assets.defaults.clips.MixamoSwimClips
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.groundStateOf
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.player.SkateComboComponent
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.mountRider
import com.pafoid.skate.engine.gameplay.traversal.LedgeTuning
import com.pafoid.skate.engine.gameplay.traversal.TraversalGoals
import org.joml.Vector3f

/**
 * The character config is only the preset the components start from. It swims and climbs out at an edge, with no
 * on-foot parkour. On the board the deck lock holds the feet on the board's sockets instead of foot IK. A path-only
 * model has no skeleton to check clips against, so they are checked when the scene opens. The model's origin is at the
 * feet, so the capsule stands on it.
 */
class Skater(
    name: String,
    model: `3dModel`,
    skate: GameObject? = null,
    animations: List<Animation> = emptyList(),
) : GameObject(name) {

    /** Yaw 0 faces +Z like the board's nose, so walking forward and riding agree. */
    val transform = Transform(Vector3f(0f, SPAWN_HEIGHT, 0f), Vector3f(1f), Vector3f())
    val renderComponent = RenderComponent(model)
    val animator = Animator()
    /** Null for a path-only model: the skeleton is built when the scene loads the model. */
    val skeletonComponent: SkeletonComponent? = model.skeleton?.let { SkeletonComponent(SkeletonPose(it)) }
    /** Bail stays a choice in the inspector. */
    val playerController = PlayerController(waterResponse = WaterResponse.SWIM)

    init {
        skate?.addChild(this)

        addComponent(transform)
        addComponent(renderComponent)
        addComponent(animator)
        skeletonComponent?.let { addComponent(it) }

        addComponent(RigidBody3D(MASS_KG).apply {
            useCCD = true
            friction = 1.2f
            linearDamping = 0.2f
            angularDamping = 0.3f
        })
        addComponent(
            CapsuleCollider3D(
                radius = BODY_RADIUS,
                height = BODY_HEIGHT - 2f * BODY_RADIUS,
                offset = Vector3f(0f, BODY_HEIGHT / 2f, 0f),
            )
        )
        addComponent(InputStateComponent())
        val config = CharacterConfigs.load(CONFIG_PATH) { SkateControllerConfig() }
        addComponent(groundStateOf(config.onFoot.ground))
        addComponent(locomotionOf(config.onFoot))
        addComponent(config.mountRider())
        addComponent(playerController)
        addComponent(swimComponent())
        addComponent(climbOutOnly())
        addComponent(SkateStateComponent.of(config))
        addComponent(SkateComboComponent.of(config))
        addComponent(SkateTrickInputComponent())
        addComponent(CharacterAnimationComponent(config.blendTimes))
        addComponent(FootIkComponent())
        addComponent(RagdollComponent(bonesOnlyWhenLimp = true))
        addComponent(skaterIkSetup())
        addComponent(InventoryComponent())
        addComponent(TrailWriterComponent(feet = true))
        addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack(SkateItems.HAT, 1), "EYES" to ItemStack(SkateItems.GLASSES, 1))))

        if (skeletonComponent == null) animator.animations.addAll(animations) else animations.forEach { animator.addAnimation(it) }
        animator.controllerPath = CONTROLLER_PATH
    }

    companion object {
        private const val SPAWN_HEIGHT = 0.15f
        private const val MASS_KG = 180f

        /** Metres; the james model is 1.82 m tall. */
        private const val BODY_HEIGHT = 1.82f
        private const val BODY_RADIUS = 0.2f

        /** Its body for the submersion test; the rest is the engine's default. */
        fun swimComponent() = SwimComponent(
            bodyHeight = BODY_HEIGHT,
            bodyRadius = BODY_RADIUS + 0.05f,
        )

        /** For climbing out of the water only: the skater does no parkour on foot. */
        fun climbOutOnly() = TraversalComponent(
            vault = false, autoVault = false, ledge = false, stepUp = false, wallRun = false, climb = false, climbOut = true,
            ledgeTuning = LedgeTuning(climbDurationSec = CLIMB_OUT_SECONDS),
        )

        private const val CLIMB_OUT_SECONDS = 1.2f

        /** Minus the feet: the deck lock drives them while riding. Plus the hands that climb out of the water. */
        fun skaterIkSetup(): IkSetup = IkSetup(
            IkPreset.SKATER.chains
                .map { if (it.kind == IkChainKind.LIMB && it.target.isNotEmpty()) it.copy(enabled = false) else it }
                .plus(CLIMB_OUT_HANDS)
                .toMutableList(),
        )

        private val CLIMB_OUT_HANDS = IkPreset.PARKOUR.chains
            .filter { it.goal == TraversalGoals.LEFT_HAND || it.goal == TraversalGoals.RIGHT_HAND }
            .map { it.copy(name = "${it.name} on the edge") }

        const val CONFIG_PATH = Assets.Configs.SKATER_CHARACTER
        /** The `SkateStateComponent.animations` names are its state requests. */
        const val CONTROLLER_PATH = Assets.Configs.SKATER_CONTROLLER

        val SWIM_ANIMATIONS: List<String> = MixamoSwimClips.SPECS.map(MixamoParkourClips::reference)

        /** The root movement of a climb out of the water. */
        val CLIMB_OUT_ANIMATIONS: List<String> = MixamoParkourClips.SPECS.filter { it.state == "CLIMB_UP" }.map(MixamoParkourClips::reference)

        val DEFAULT_ANIMATIONS = listOf(
            EngineDefaults.Animations.IDLE_0,
            EngineDefaults.Animations.IDLE_1,
            EngineDefaults.Animations.FALLING_IDLE,
            EngineDefaults.Animations.JUMP,
            EngineDefaults.Animations.WALKING,
            EngineDefaults.Animations.RUNNING,
            EngineDefaults.Animations.LEFT_TURN,
            EngineDefaults.Animations.LEFT_TURN_90,
            EngineDefaults.Animations.LEFT_STRAFE,
            EngineDefaults.Animations.LEFT_STRAFE_WALKING,
            EngineDefaults.Animations.RIGHT_TURN,
            EngineDefaults.Animations.RIGHT_TURN_90,
            EngineDefaults.Animations.RIGHT_STRAFE,
            EngineDefaults.Animations.RIGHT_STRAFE_WALKING,
        ) + SWIM_ANIMATIONS + CLIMB_OUT_ANIMATIONS
    }
}