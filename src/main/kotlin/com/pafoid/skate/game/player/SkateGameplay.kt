package com.pafoid.skate.game.player

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SpotCameraSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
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

/** Registers the game's content and systems with the engine. Safe to call more than once. */
object SkateGameplay {
    /**
     * Per-engine setup, called by each host (editor and exported game) once the engine has started: the skater's
     * systems (GPL-40e), the control scheme and control hint options in the pause menu, and the trick and combo HUD
     * (GPL-21, GPL-23); the water bail (GPL-32) and the item systems (GPL-27) are engine wiring (ECS-18, ECS-20). Call
     * [register] first. Safe to call again.
     */
    fun install(engine: Engine) {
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
        // GPL-39: the head looks at the landing point while the skater is in the air.
        if (systems.getSystem<SkateLandingLookSystem>() == null) systems.addSystem(SkateLandingLookSystem())
        // GPL-52: the board's roll, slide and landing sounds (AUD-19's AudioSystem plays them).
        val physics = systems.getSystem<PhysicsSystem>()
        if (physics != null && systems.getSystem<SkateSurfaceAudioSystem>() == null) {
            systems.addSystem(SkateSurfaceAudioSystem(physics.groundQueries, engine.eventSystem))
        }
        // GPL-49: the surface under each skater (sand, snow, ice...) for its riding and walking.
        if (physics != null && systems.getSystem<SkateSurfaceSystem>() == null) {
            systems.addSystem(SkateSurfaceSystem(physics.groundQueries, physics.surfaceQueries))
        }
        // GPL-66: sand puffs, snow spray and sparks on landings, sharp turns and bails.
        if (physics != null && systems.getSystem<SkateSurfaceParticlesSystem>() == null) {
            val surfaces = physics.surfaceQueries
            systems.addSystem(SkateSurfaceParticlesSystem(physics.groundQueries, { hit -> synchronized(surfaces) { surfaces.surfaceOf(hit) } }))
        }
        // GPL-50: a bail presses a crater into the sand or snow under the skater.
        if (systems.getSystem<SkateBailCraterSystem>() == null) systems.addSystem(SkateBailCraterSystem())
        // Once per engine: a second HUD would report every trick twice (GPL-25).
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

    fun register() {
        ActionPresets.register(SkateActions.CATEGORY, SkateActions::register)
        // The skater's components save and load with scenes and prefabs (GPL-40e).
        GameComponents.register { SkateStateComponent() }
        GameComponents.register { SkateComboComponent() }
        GameComponents.register { SkateTrickInputComponent() }
        // The skater's hat and glasses (GPL-24e); the engine's item systems load them on each scene init (ECS-20).
        ItemSets.register(SkateItems.SET_ID, SkateItems.BUNDLED)
        if (PredictionModels[SKATER_PREDICTION_MODEL_ID] == null) {
            val config = CharacterConfigs.load(Assets.Configs.SKATER_CHARACTER) { SkateControllerConfig() }
            PredictionModels.register(SKATER_PREDICTION_MODEL_ID, SkaterPredictionModel(config))
        }
    }
}
