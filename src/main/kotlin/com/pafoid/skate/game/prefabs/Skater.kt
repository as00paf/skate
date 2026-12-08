package com.pafoid.skate.game.prefabs

import com.pafoid.skate.engine.ecs.components.groundStateOf
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.WaterResponse
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.TrailWriterComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.game.items.SkateItems
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.game.player.SkateControllerConfig
import com.pafoid.skate.game.player.mountRider
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.game.player.SkateComboComponent
import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.game.player.SkateTrickInputComponent
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.game.samples.MixamoParkourClips
import com.pafoid.skate.game.samples.MixamoSwimClips
import org.joml.Vector3f

class Skater(
    name: String,
    model: `3dModel`,
    skate: GameObject? = null,
    position: Vector3f = Vector3f(0f, 0.15f, 0f),
    /** Yaw 0 faces +Z, the same direction as the skateboard's nose, so walking forward and riding agree. */
    rotation: Vector3f = Vector3f(0f, 0f, 0f),
    scale: Vector3f = Vector3f(1f, 1f, 1f),
    mass: Float = 180f,// kg
    /** Collider half extents in meters; the james model is 1.82 m tall. */
    hitBoxSize: Vector3f = Vector3f(0.2f, 0.91f, 0.2f),
    animations: List<Animation> = emptyList()
): GameObject(name) {

    val transform = Transform(position, scale, rotation)
    val renderComponent = RenderComponent(model)
    val animator = Animator()
    /** Null for a path-only model (scene generation, GPL-37): the skeleton is built when the scene loads the model. */
    val skeletonComponent: SkeletonComponent? = model.skeleton?.let { SkeletonComponent(SkeletonPose(it)) }
    /** GPL-72 (GPL-29 Q4): the skater swims in deep water; Bail stays a choice in the inspector. */
    val playerController = PlayerController(waterResponse = WaterResponse.SWIM)

    init {
        SkateGameplay.register()
        // Parenting: Skater follows Skateboard
        skate?.addChild(this)

        addComponent(transform)
        addComponent(renderComponent)
        addComponent(animator)
        skeletonComponent?.let { addComponent(it) }

        addComponent(RigidBody3D(mass).apply {
            useCCD = true
            friction = 1.2f
            linearDamping = 0.2f
            angularDamping = 0.3f
        })
        addComponent(
            BoxCollider3D(
                hitBoxSize,
                Vector3f(0f, hitBoxSize.y, 0f),// model origin is at the feet, so the box sits on top of it
                0.01f
            )
        )
        addComponent(InputStateComponent())
        // All tuning lives in the components (GPL-40c-e); the character config is only the preset they start from.
        val config = CharacterConfigs.load(CONFIG_PATH) { SkateControllerConfig() }
        addComponent(groundStateOf(config.onFoot.ground))
        addComponent(locomotionOf(config.onFoot))
        addComponent(config.mountRider())
        addComponent(playerController)
        // GPL-72: swimming (GPL-29), sized to the James model, and climbing out at an edge; no on-foot parkour.
        addComponent(swimComponent(hitBoxSize))
        addComponent(climbOutOnly())
        addComponent(SkateStateComponent.of(config))
        addComponent(SkateComboComponent.of(config))
        addComponent(SkateTrickInputComponent())
        // GPL-40f: the skater's states reach the animator through it, with the preset's blend times.
        addComponent(CharacterAnimationComponent(config.blendTimes))
        // GPL-40g: feet planted on uneven ground while standing or walking slowly; on the board the deck lock (ANI-41) holds them.
        addComponent(FootIkComponent())
        // GPL-39 (decision A): the Skater IK preset with its foot chains off, since the deck lock above places the feet
        // on the board's sockets (ANI-44). The look reaches the landing point while airborne (SkateLandingLookSystem);
        // the hand chains wait for their grab and rail goals.
        addComponent(skaterIkSetup())
        addComponent(InventoryComponent())
        // GPL-50: footprints in sand and snow while walking, and a crater on a bail.
        addComponent(TrailWriterComponent(feet = true))
        // Starts with the bundled hat and glasses on (GPL-24e); AppearanceSystem shows them on the head.
        addComponent(EquipmentComponent(linkedMapOf("HEAD" to ItemStack(SkateItems.HAT, 1), "EYES" to ItemStack(SkateItems.GLASSES, 1))))

        // Without a skeleton the compatibility check cannot run: path-only clips are kept as they are and the Animator
        // loads and checks them when the scene opens (GPL-37).
        if (skeletonComponent == null) animator.animations.addAll(animations) else animations.forEach { animator.addAnimation(it) }
        animator.controllerPath = CONTROLLER_PATH
    }

    companion object {
        /** The skater's swim tuning (GPL-72): its body for the submersion test; the rest is the engine's default. */
        fun swimComponent(hitBoxSize: Vector3f = Vector3f(0.2f, 0.91f, 0.2f)) = SwimComponent(
            bodyHeight = 2f * hitBoxSize.y,
            bodyRadius = maxOf(hitBoxSize.x, hitBoxSize.z) + 0.05f,
        )

        /** Traversal for climbing out of the water only: the skater does no parkour on foot (GPL-72). */
        fun climbOutOnly() = TraversalComponent(
            vault = false, autoVault = false, ledge = false, stepUp = false, wallRun = false, climb = false, climbOut = true,
        )

        /** The Skater preset's chains, minus the feet (the deck lock drives them while riding, GPL-39). */
        fun skaterIkSetup(): IkSetup = IkSetup(
            IkPreset.SKATER.chains.map { if (it.kind == IkChainKind.LIMB && it.target.isNotEmpty()) it.copy(enabled = false) else it }
                .toMutableList(),
        )

        /** The preset the skater's components start from. */
        const val CONFIG_PATH = Assets.Configs.SKATER_CHARACTER
        /** Animation controller; the `SkateStateComponent.animations` names (from [CONFIG_PATH]) are its state requests. */
        const val CONTROLLER_PATH = Assets.Configs.SKATER_CONTROLLER

        /** The swim clips (ANI-52) the controller's swim states play (ANI-53). */
        val SWIM_ANIMATIONS: List<String> = MixamoSwimClips.SPECS.map(MixamoParkourClips::reference)

        /** The climb-up clip: the root movement of a climb out of the water (GPL-69), from the hang onto the top. */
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
            EngineDefaults.Animations.SKATE_RIDING,
        ) + SWIM_ANIMATIONS + CLIMB_OUT_ANIMATIONS
    }
}