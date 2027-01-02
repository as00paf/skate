package com.pafoid.skate.engine.project

import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.engine.gameplay.replay.ReplayOptions
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.platform.steampipe.SteamPublishTarget
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import org.joml.Vector2i
import java.io.File

@Serializable
data class Project(
    var name: String,
    var version: String = "1.0.0",
    var createdDate: Long = System.currentTimeMillis(),
    var lastOpenedDate: Long = System.currentTimeMillis(),
    var iconPath: String = "",
    var projectPath: String,
    var description: String = "",
    var defaultScene: String,
    var scenesPath: List<String>,
    var physicsFPS: Int = 60,
    @Contextual val resolution: Vector2i = Vector2i(1920, 1080),
    var useFbo: Boolean = true,
    var gameplaySettings: GameplaySettings = GameplaySettings(),
    /** The editor always uses OpenGL. */
    var graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT,
    /** See `resolveSeed`. */
    var randomSeed: Long = DEFAULT_RANDOM_SEED,
    var graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH,
    /** 0, 2, 4 or 8. Null follows the graphics quality. */
    var msaaSamples: Int? = null,
    var textureQuality: TextureQuality = TextureQuality.HIGH,
    var shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    /** Above 1 coarsens sooner, below 1 keeps detail further. Null follows the graphics quality. */
    var lodErrorScale: Float? = null,
    /** +1 is one level coarser. Null follows the graphics quality. */
    var lodBias: Int? = null,
    /** New projects export fullscreen; project.play with a size or a hidden window still plays windowed. */
    var fullscreen: Boolean = true,
    var vsync: Boolean = true,
    /** At least one is required. */
    var supportedLanguages: List<String> = listOf("en"),
    /** One of [supportedLanguages]; blank starts the game in the player's system language when it is one of them. */
    var startupLanguage: String = "en",
    /** A project file or an `engine:` reference; blank uses the engine default. */
    var splashPath: String = "",
    /** Seconds; 0 shows none. */
    var splashSeconds: Float = DEFAULT_SPLASH_SECONDS,
    /** 0 is uncapped, else [MIN_TARGET_FPS]..[MAX_TARGET_FPS]. */
    var targetFps: Int = 0,
    /** The game falls back to Bullet if Jolt fails to load. */
    var physicsBackend: PhysicsBackend = PhysicsBackend.BULLET,
    /** Simple has no solver. */
    var physicsSolverIterations: Int = SolverIterations.DEFAULT,
    var collisionLayers: CollisionLayerTable = CollisionLayerTable(),
    /** Null until set up. Holds no credentials. */
    var steamPublish: SteamPublishTarget? = null,
    var network: NetConfig = NetConfig(),
    var steam: SteamSettings = SteamSettings(),
    var android: AndroidSettings = AndroidSettings(),
    /** Adaptive (default) or a fixed letterboxed aspect for the exported game. */
    var display: DisplaySettings = DisplaySettings(),
    /** The online service and leaderboards; a blank service URL keeps every board local. */
    var online: OnlineSettings = OnlineSettings(),
    /** A scene overrides single fields with its `PostProcessComponent`; the editor copies edits back here. */
    var postProcess: PostProcessProfile = PostProcessProfile(),
    /** Scene files relative to the project, `Scenes/Race.scene`, that exports leave out by default. */
    var testScenes: List<String> = emptyList(),
    /** Build Settings › Include video export: desktop exports ship the LGPL FFmpeg program and its notices. */
    var includeVideoExport: Boolean = false,
    /** What scenes record for replays and how videos of them are exported. */
    var replay: ReplayOptions = ReplayOptions(),
) {
    companion object {
        const val DEFAULT_SPLASH_SECONDS = 2f
        const val MAX_SPLASH_SECONDS = 10f
        const val MIN_TARGET_FPS = 15
        const val MAX_TARGET_FPS = 240

        fun normalizedTargetFps(fps: Int): Int = if (fps <= 0) 0 else fps.coerceIn(MIN_TARGET_FPS, MAX_TARGET_FPS)

        /** NaN shows no splash. */
        fun normalizedSplashSeconds(seconds: Float): Float = if (seconds.isNaN()) 0f else seconds.coerceIn(0f, MAX_SPLASH_SECONDS)
    }

    fun getProjectDirectory(): File {
        return File(projectPath).parentFile
    }

    fun getProjectFile(): File {
        return File(projectPath)
    }
}