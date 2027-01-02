package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ui.SpawnLoadingSystem

/**
 * Which frames are drawn when the scene changes during play. The last picture stays until the new scene has played a
 * frame: its scripts have then started and its camera is placed. While that frame waits, only the splash or the
 * loading screen ([SpawnLoadingSystem]) is drawn. This never holds the simulation.
 */
internal class SceneChangePicture(private val engine: Engine, private val splashShowing: () -> Boolean) {
    private var shown: Scene? = null

    /**
     * Whether to draw the frame that updated [updated]. [played]: that scene was running when the frame began, so its
     * scripts could start in it.
     */
    fun draws(updated: Scene, played: Boolean): Boolean {
        val current = engine.sceneManager.currentScene
        val changes = engine.runtimePlaying && shown != null && (updated !== shown || current !== shown)
        val loading = if (changes) loading() else null
        val isReady = !changes || (updated === current && played && loading == null)
        if (isReady) shown = current
        return isReady || (updated === current && loading != null && (splashShowing() || loading.isOverlayVisible))
    }

    private fun loading() = engine.systemManager.getSystem<SpawnLoadingSystem>()?.takeIf { it.isLoading }
}
