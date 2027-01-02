package com.pafoid.skate.engine.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EngineSystemOrderTest {
    @Test
    fun HeadlessEngine_ResolvesTheExpectedSystemOrder() {
        val engine = Engine(referenceOnlyAssets = true).apply {
            logger.consoleSink = { _, _ -> }
            startHeadless()
        }
        try {
            val actual = engine.systemManager.executionOrder
                .map { "${it.phase} ${it.javaClass.name.removePrefix(PACKAGE)}" }
            assertEquals(EXPECTED.joinToString("\n"), actual.joinToString("\n"))
        } finally {
            engine.destroy()
        }
    }

    private companion object {
        const val PACKAGE = "com.pafoid.skate.engine."

        val EXPECTED = listOf(
            "PRE_UPDATE ecs.systems.GameObjectManager",
            "PRE_UPDATE ecs.systems.InputSystem",
            "PRE_UPDATE ecs.systems.InputContextSystem",
            "PRE_UPDATE ecs.systems.EnvironmentSystem",
            "PRE_UPDATE ecs.systems.TerrainSystem",
            "PRE_UPDATE ecs.systems.FoliageSystem",
            "PRE_UPDATE ecs.systems.TerrainStreamingSystem",
            "PRE_UPDATE ecs.systems.TerrainScatterEntitySystem",
            "PRE_UPDATE ecs.systems.DayNightCycleSystem",
            "PRE_UPDATE ecs.systems.FlickRestoreSystem",
            "PRE_UPDATE ecs.systems.TakeControlSystem",
            "PRE_UPDATE ecs.systems.InputSampleSystem",
            "PRE_UPDATE ui.SpawnLoadingSystem",
            "PRE_UPDATE ui.AchievementToastSystem",
            "PRE_UPDATE ui.QuestUiSystem",
            "PRE_UPDATE ui.CurrencyUiSystem",
            "PRE_UPDATE ui.WeaponUiSystem",
            "PRE_UPDATE ui.ScreenOverlaySystem",
            "PRE_UPDATE ui.skills.SkillTreeSystem",
            "PRE_UPDATE ui.skills.SkillBarSystem",
            "FIXED_UPDATE ecs.systems.EnvironmentClockSystem",
            "FIXED_UPDATE gameplay.vehicle.VehicleDriverSystem",
            "FIXED_UPDATE ecs.systems.PhysicsSystem",
            "FIXED_UPDATE ecs.systems.DestructionSystem",
            "FIXED_UPDATE ecs.systems.DebrisSystem",
            "FIXED_UPDATE ecs.systems.GroundProbeSystem",
            "FIXED_UPDATE ecs.systems.TrailStampSystem",
            "FIXED_UPDATE gameplay.vehicle.TyreEffectsSystem",
            "FIXED_UPDATE net.LoopbackPredictionSystem",
            "FIXED_UPDATE gameplay.skate.player.SkateSurfaceAudioSystem",
            "UPDATE ecs.systems.CombatSystem",
            "UPDATE ecs.systems.WeaponSystem",
            "UPDATE ecs.systems.ProjectileSystem",
            "UPDATE ecs.systems.AreaEffectSystem",
            "UPDATE ecs.systems.FlashSystem",
            "UPDATE ecs.systems.WeaponPickupSystem",
            "UPDATE ecs.systems.NavigationSystem",
            "UPDATE ecs.systems.AiSystem",
            "UPDATE ecs.systems.RespawnSystem",
            "UPDATE ecs.systems.TraversalSystem",
            "UPDATE ecs.systems.SwimSystem",
            "UPDATE ecs.systems.NavAgentSystem",
            "UPDATE ecs.systems.WeaponPoseSystem",
            "UPDATE ecs.systems.DestructionDustSystem",
            "UPDATE gameplay.weapons.ImpactEffectsSystem",
            "UPDATE gameplay.combat.ExplosionEffectsSystem",
            "UPDATE ecs.systems.InventorySystem",
            "UPDATE ecs.systems.AppearanceSystem",
            "UPDATE ecs.systems.StatsSystem",
            "UPDATE ecs.systems.HealthSystem",
            "UPDATE ecs.systems.InteractionSystem",
            "UPDATE ecs.systems.CameraControlSystem",
            "UPDATE ecs.systems.ScriptingSystem",
            "UPDATE ecs.systems.SkateIntentSystem",
            "UPDATE ecs.systems.SkateSurfaceSystem",
            "UPDATE ecs.systems.SkateStateSystem",
            "UPDATE ecs.systems.LocomotionSystem",
            "UPDATE ecs.systems.CharacterStatusSystem",
            "UPDATE ecs.systems.CharacterAnimationSystem",
            "UPDATE ecs.systems.CharacterMotionSystem",
            "UPDATE ecs.systems.DeathSystem",
            "UPDATE ecs.systems.MountSystem",
            "UPDATE ecs.systems.PhysicsFrameSystem",
            "UPDATE ecs.systems.AnimationSystem",
            "UPDATE ecs.systems.RagdollSystem",
            "UPDATE gameplay.skate.player.SkateLandingLookSystem",
            "UPDATE gameplay.skate.player.SkateSurfaceParticlesSystem",
            "UPDATE ecs.systems.SkateBailCraterSystem",
            "UPDATE gameplay.skate.customize.SkateCustomizationSystem",
            "UPDATE ecs.replay.ReplayPlayer",
            "UPDATE gameplay.skills.SkillsSystem",
            "LATE_UPDATE ecs.systems.SceneCheckSystem",
            "LATE_UPDATE ecs.systems.MountFollowSystem",
            "LATE_UPDATE ecs.systems.FollowCameraSystem",
            "LATE_UPDATE ecs.systems.BoneAttachmentSystem",
            "LATE_UPDATE ecs.systems.CameraCycleSystem",
            "LATE_UPDATE ecs.systems.WeaponPlacementSystem",
            "LATE_UPDATE ecs.systems.FlickSystem",
            "LATE_UPDATE ecs.systems.CutsceneSystem",
            "LATE_UPDATE ui.PauseMenuSystem",
            "LATE_UPDATE ui.replay.ReplayScreenSystem",
            "LATE_UPDATE ui.InventoryScreenSystem",
            "LATE_UPDATE ui.ContainerScreenSystem",
            "LATE_UPDATE ui.UiMapSystem",
            "LATE_UPDATE ui.UiLayoutSystem",
            "LATE_UPDATE ui.UiInputSystem",
            "LATE_UPDATE gameplay.skate.customize.LookPreviewSystem",
            "LATE_UPDATE ecs.systems.SpotCameraSystem",
            "LATE_UPDATE gameplay.replay.ReplayCameraSystem",
            "LATE_UPDATE ecs.systems.TransformSystem",
            "LATE_UPDATE ecs.systems.IkSetupSystem",
            "LATE_UPDATE ecs.systems.CameraManager",
            "LATE_UPDATE ecs.systems.DirectionalLightSystem",
            "LATE_UPDATE ecs.systems.FootIkSystem",
            "LATE_UPDATE ecs.systems.FootContactSystem",
            "LATE_UPDATE ecs.systems.ClothSystem",
            "LATE_UPDATE ecs.systems.ParticleSystem",
            "LATE_UPDATE gameplay.replay.SceneReplaySystem",
            "LATE_UPDATE ui.replay.ReplayRequestSystem",
        )
    }
}
