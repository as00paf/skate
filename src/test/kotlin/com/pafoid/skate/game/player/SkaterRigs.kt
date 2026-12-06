package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.ecs.systems.CharacterAnimationDriver
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.game.prefabs.Skater

/** The bundled skater preset, as the Skater prefab loads it. */
internal fun skaterPreset(): SkateControllerConfig = CharacterConfigs.load(Skater.CONFIG_PATH) { SkateControllerConfig() }

/**
 * Test rigs (GPL-40e): adds the components a skater needs, filled from [config], to this object (the on-foot and
 * mount components only when missing), as the Skater prefab does.
 */
internal fun GameObject.withSkateComponents(config: SkateControllerConfig = skaterPreset()): GameObject {
    if (getComponent<LocomotionComponent>() == null) addComponent(locomotionOf(config.onFoot))
    if (getComponent<MountRiderComponent>() == null) addComponent(config.mountRider())
    addComponent(SkateStateComponent.of(config))
    addComponent(SkateComboComponent.of(config))
    addComponent(SkateTrickInputComponent())
    if (getComponent<CharacterAnimationComponent>() == null) addComponent(CharacterAnimationComponent(config.blendTimes))
    return this
}

/** This object's skater view; fails when a component is missing. */
internal val GameObject.skater: SkateCharacter get() = requireNotNull(SkateCharacter.of(this)) { "$name is no skater" }

/**
 * One frame of a skater's animation the way the systems run it (GPL-40f): `SkateStateSystem` requests [motion] and
 * writes the parameters on [animation], then `CharacterAnimationSystem` applies them to [animator].
 */
internal fun SkateCharacter.animate(motion: CharacterMotion, animation: CharacterAnimationComponent, animator: Animator?) {
    animation.request(motion)
    writeAnimationParameters(animation::setFloat)
    CharacterAnimationDriver.apply(animation, animator)
}
