package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationDriver
import com.pafoid.skate.engine.gameplay.CharacterConfigs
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
