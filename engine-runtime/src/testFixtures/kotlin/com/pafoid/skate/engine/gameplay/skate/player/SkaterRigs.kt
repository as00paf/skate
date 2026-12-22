package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationDriver
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.skate.prefabs.Skater
import com.pafoid.skate.engine.getComponent

internal fun skaterPreset(): SkateControllerConfig = CharacterConfigs.load(Skater.CONFIG_PATH) { SkateControllerConfig() }

/** As the Skater prefab does; the on-foot and mount components only when missing. */
internal fun GameObject.withSkateComponents(config: SkateControllerConfig = skaterPreset()): GameObject {
    if (getComponent<LocomotionComponent>() == null) addComponent(locomotionOf(config.onFoot))
    if (getComponent<MountRiderComponent>() == null) addComponent(config.mountRider())
    addComponent(SkateStateComponent.of(config))
    addComponent(SkateComboComponent.of(config))
    addComponent(SkateTrickInputComponent())
    if (getComponent<CharacterAnimationComponent>() == null) addComponent(CharacterAnimationComponent(config.blendTimes))
    return this
}

internal val GameObject.skater: SkateCharacter get() = requireNotNull(SkateCharacter.of(this)) { "$name is no skater" }

/** As `SkateStateSystem` then `CharacterAnimationSystem` run it. */
internal fun SkateCharacter.animate(motion: CharacterMotion, animation: CharacterAnimationComponent, animator: Animator?) {
    animation.request(motion)
    writeAnimationParameters(animation::setFloat)
    CharacterAnimationDriver.apply(animation, animator)
}

/** A skater on its own components, outside any scene. */
internal fun SkateCharacter.Companion.standalone(config: SkateControllerConfig = SkateControllerConfig()) = SkateCharacter(
    SkateStateComponent.of(config), SkateComboComponent.of(config), SkateTrickInputComponent(),
    config.mountRider(), locomotionOf(config.onFoot), FootIkComponent(),
)

internal fun SkateCharacter.Companion.components(config: SkateControllerConfig): List<Component> = standalone(config).let {
    listOf(
        it.skate, it.comboState, it.trickInput, it.rider, it.locomotion, CharacterAnimationComponent(config.blendTimes),
    )
}

/** Both systems' work for one frame, in engine order. */
internal fun SkateCharacter.update(input: CharacterInput, dt: Float): CharacterMotion {
    readIntent(input, dt)
    return advance(input, dt)
}

internal fun SkateCharacter.writeAnimationParameters(parameters: AnimParameters) =
    writeAnimationParameters(parameters::setFloat)

/** The riding values the components hold, back as a config; other sections and the blend times come from [base]. */
internal fun SkateStateComponent.toConfig(base: SkateControllerConfig = SkateControllerConfig()): SkateControllerConfig = base.copy(
    input = input.copy(), push = push.copy(), ride = ride.copy(), air = air.copy(), grind = grind.copy(),
    manual = manual.copy(), bail = bail.copy(), tricks = tricks.deepCopy(), preferredStance = preferredStance,
    spotCamera = spotCamera.copy(), prediction = prediction.copy(), skeletonConfig = skeletonConfig,
    lookPreview = lookPreview.copy(),
    animations = animations, surfaceResponse = surfaceResponse.copy(),
)

/** A copy: changing it changes nothing. */
internal val SkateCharacter.config: SkateControllerConfig get() = skate.toConfig()
