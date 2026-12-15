package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SpotCameraSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.BuiltInFeature
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.game.input.SkateActions
import com.pafoid.skate.game.input.SkateControls
import com.pafoid.skate.game.items.SkateItems
import com.pafoid.skate.game.net.SKATER_PREDICTION_MODEL_ID
import com.pafoid.skate.game.net.SkaterPredictionModel
import com.pafoid.skate.game.ui.ControlHints
import com.pafoid.skate.game.ui.SkateHudSystem

/**
 * Skating, built into the engine like swimming: the engine installs it in every project (see
 * [com.pafoid.skate.engine.gameplay.BuiltInFeatures]) and its systems act only on objects with a [SkateStateComponent].
 */
class SkateFeature : BuiltInFeature {
    override fun install(engine: Engine) {
        engine.gameOptions.register(SkateControls.option())
        engine.gameOptions.register(SkateControls.deviceOption(engine.inputSchemes))
        engine.gameOptions.register(ControlHints.option())
        val systems = engine.systemManager
        if (systems.getSystem<SkateStateSystem>() == null) {
            val inputSample = systems.getSystem<InputSampleSystem>()
            val states = SkateStateSystem(engine.cameraManager, inputSample)
            systems.addSystem(SkateIntentSystem(engine.cameraManager, inputSample))
            systems.addSystem(states)
            systems.getSystem<RespawnSystem>()?.addParticipant(states)
        }
        if (systems.getSystem<SkateLandingLookSystem>() == null) systems.addSystem(SkateLandingLookSystem())
        val physics = systems.getSystem<PhysicsSystem>()
        if (physics != null && systems.getSystem<SkateSurfaceAudioSystem>() == null) {
            systems.addSystem(SkateSurfaceAudioSystem(physics.groundQueries, engine.eventSystem))
        }
        if (physics != null && systems.getSystem<SkateSurfaceSystem>() == null) {
            systems.addSystem(SkateSurfaceSystem(physics.groundQueries, physics.surfaceQueries))
        }
        if (physics != null && systems.getSystem<SkateSurfaceParticlesSystem>() == null) {
            val surfaces = physics.surfaceQueries
            systems.addSystem(SkateSurfaceParticlesSystem(physics.groundQueries, { hit -> synchronized(surfaces) { surfaces.surfaceOf(hit) } }))
        }
        if (systems.getSystem<SkateBailCraterSystem>() == null) systems.addSystem(SkateBailCraterSystem())
        // Once per engine: a second HUD would report every trick twice.
        if (systems.getSystem<SpotCameraSystem>() == null) systems.addSystem(
            SpotCameraSystem(SkateStateComponent::class) { it.getComponent<SkateStateComponent>()?.spotCamera },
        )
        if (systems.getSystem<SkateHudSystem>() == null) {
            val strings = engine.gameStrings
            systems.addSystem(SkateHudSystem(engine.eventSystem, device = { engine.inputSchemes.active }, string = { key, args ->
                if (args.isEmpty()) strings.getString(key) else strings.getString(key, *args)
            }))
        }
    }

    override fun register() {
        ActionPresets.register(SkateActions.CATEGORY, SkateActions::register)
        GameComponents.register { SkateStateComponent() }
        GameComponents.register { SkateComboComponent() }
        GameComponents.register { SkateTrickInputComponent() }
        // The engine's item systems load them on each scene init.
        ItemSets.register(SkateItems.SET_ID, SkateItems.BUNDLED)
        if (PredictionModels[SKATER_PREDICTION_MODEL_ID] == null) {
            val config = CharacterConfigs.load(Assets.Configs.SKATER_CHARACTER) { SkateControllerConfig() }
            PredictionModels.register(SKATER_PREDICTION_MODEL_ID, SkaterPredictionModel(config))
        }
    }
}
