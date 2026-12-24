package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.ecs.systems.InputSampleSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.RespawnSystem
import com.pafoid.skate.engine.ecs.systems.SkateBailCraterSystem
import com.pafoid.skate.engine.ecs.systems.SkateIntentSystem
import com.pafoid.skate.engine.ecs.systems.SkateStateSystem
import com.pafoid.skate.engine.ecs.systems.SkateSurfaceSystem
import com.pafoid.skate.engine.ecs.systems.SpotCameraSystem
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.BuiltInFeature
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.gameplay.skate.customize.LookPreviewSystem
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomizationSystem
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.net.SKATER_PREDICTION_MODEL_ID
import com.pafoid.skate.engine.gameplay.skate.net.SkaterPredictionModel
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.engine.ui.PauseMenuSystem

/**
 * Skating, built into the engine like swimming: the engine installs it in every project (see
 * [com.pafoid.skate.engine.gameplay.BuiltInFeatures]) and its systems act only on objects with a [SkateStateComponent].
 */
class SkateFeature : BuiltInFeature {
    override fun install(engine: Engine) {
        engine.gameOptions.register(SkateControls.option())
        engine.gameOptions.register(SkateControls.deviceOption(engine.inputSchemes))
        FollowCameraSettings.options().forEach(engine.gameOptions::register)
        SkateCustomization.options().forEach(engine.gameOptions::register)
        val systems = engine.systemManager
        if (systems.getSystem<SkateStateSystem>() == null) {
            val inputSample = systems.getSystem<InputSampleSystem>()
            val states = SkateStateSystem(engine.cameraManager, inputSample, engine.eventSystem)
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
        if (systems.getSystem<SkateCustomizationSystem>() == null) {
            systems.addSystem(SkateCustomizationSystem(engine.eventSystem))
        }
        installLookPreview(engine)
        if (systems.getSystem<SpotCameraSystem>() == null) systems.addSystem(
            SpotCameraSystem(SkateStateComponent::class) { it.getComponent<SkateStateComponent>()?.spotCamera },
        )
    }

    private fun installLookPreview(engine: Engine) {
        val systems = engine.systemManager
        if (systems.getSystem<LookPreviewSystem>() != null) return
        val probe = systems.getSystem<PhysicsSystem>()?.let { CameraProbe(it::sphereCast) }
        systems.addSystem(
            LookPreviewSystem(engine.cameraManager, probe) {
                systems.getSystem<PauseMenuSystem>()?.let { it.isOpen && it.page == SkateCustomization.GROUP } == true
            },
        )
    }

    /** The engine's item systems load the item sets on each scene init. */
    override fun register() {
        ActionPresets.register(SkateActions.CATEGORY, SkateActions::register)
        ItemSets.register(SkateItems.SET_ID, SkateItems.BUNDLED)
        if (PredictionModels[SKATER_PREDICTION_MODEL_ID] == null) {
            val config = CharacterConfigs.load(Assets.Configs.SKATER_CHARACTER) { SkateControllerConfig() }
            PredictionModels.register(SKATER_PREDICTION_MODEL_ID, SkaterPredictionModel(config))
        }
    }
}
