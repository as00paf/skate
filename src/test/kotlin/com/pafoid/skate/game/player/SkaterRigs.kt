package com.pafoid.skate.game.player

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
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
    if (getComponent<LocomotionComponent>() == null) addComponent(LocomotionComponent.of(config.onFoot))
    if (getComponent<MountRiderComponent>() == null) addComponent(config.mountRider())
    addComponent(SkateStateComponent.of(config))
    addComponent(SkateComboComponent.of(config))
    addComponent(SkateTrickInputComponent())
    return this
}

/** This object's skater view; fails when a component is missing. */
internal val GameObject.skater: SkateCharacter get() = requireNotNull(SkateCharacter.of(this)) { "$name is no skater" }

/** [CharacterAnimationDriver.drive] for a skater, as `SkateStateSystem` calls it. */
internal fun CharacterAnimationDriver.drive(skater: SkateCharacter, motion: CharacterMotion, previousState: String, animator: Animator?): String =
    drive(skater.animationBlendTimes, skater::writeAnimationParameters, motion, previousState, animator)
