package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.ecs.random.DEFAULT_RANDOM_SEED
import com.pafoid.skate.editor.settings.GraphicsQuality
import com.pafoid.skate.editor.settings.ShadowQuality
import com.pafoid.skate.editor.settings.TextureQuality
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.platform.steampipe.SteamPublishTarget
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.render.post.PostProcessProfile
import com.pafoid.skate.engine.render.rhi.GraphicsBackend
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
    val scenesPath: List<String>,
    var physicsFPS: Int = 60,
    /** Window size of the exported game. */
    @Contextual val resolution: Vector2i = Vector2i(1920, 1080),
    var useFbo: Boolean = true,
    var gameplaySettings: GameplaySettings = GameplaySettings(),
    /** Backend the exported game renders with (AST-12); the editor always uses OpenGL. */
    var graphicsBackend: GraphicsBackend = GraphicsBackend.DEFAULT,
    /** Seed of the engine's random streams in Play and in the exported game (ECS-14); see `resolveSeed`. */
    var randomSeed: Long = DEFAULT_RANDOM_SEED,
    /** Graphics quality preset for the exported game (REN-30). */
    var graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH,
    /** MSAA sample count for the exported game (REN-30). */
    var msaaSamples: Int = 4,
    /** Texture quality for the exported game (REN-30). */
    var textureQuality: TextureQuality = TextureQuality.HIGH,
    /** Shadow quality for the exported game (REN-30). */
    var shadowQuality: ShadowQuality = ShadowQuality.MEDIUM,
    /**
     * Terrain and water LOD error scale (REN-53, `LodSettings.pixelErrorScale`): above 1 coarsens sooner, below 1
     * keeps detail further. Null follows the graphics quality.
     */
    var lodErrorScale: Float? = null,
    /** Terrain and water LOD level bias (REN-53, `LodSettings.bias`): +1 one level coarser. Null follows the graphics quality. */
    var lodBias: Int? = null,
    /** Whether the exported game starts in fullscreen (EDT-57 / GUI-15). */
    var fullscreen: Boolean = false,
    /** Whether the exported game enables VSync (EDT-57 / GUI-15). */
    var vsync: Boolean = true,
    /** Supported UI locales for the exported game (EDT-57 / GUI-15); at least one is required. */
    var supportedLanguages: List<String> = listOf("en"),
    /** Startup locale for the exported game (EDT-57 / GUI-15); must be one of [supportedLanguages]. */
    var startupLanguage: String = "en",
    /**
     * Splash image the exported game shows at start (AST-29): a project file or an `engine:` reference; blank uses
     * the engine default (`engine:Textures/splash_screen.png`).
     */
    var splashPath: String = "",
    /** How long the splash shows, in seconds; 0 shows none (AST-29). */
    var splashSeconds: Float = DEFAULT_SPLASH_SECONDS,
    /** Frame cap of the exported game (AST-29): 0 is uncapped, else [MIN_TARGET_FPS]..[MAX_TARGET_FPS]. */
    var targetFps: Int = 0,
    /** Physics backend of the exported game and Play (AST-29); the game falls back to Bullet if Jolt fails to load. */
    var physicsBackend: PhysicsBackend = PhysicsBackend.BULLET,
    /** Constraint solver iterations per physics step in Play and the exported game (PHY-40); Simple has no solver. */
    var physicsSolverIterations: Int = SolverIterations.DEFAULT,
    /** Collision layer names and layer-vs-layer matrix (PHY-30), applied in Play and the exported game. */
    var collisionLayers: CollisionLayerTable = CollisionLayerTable(),
    /** Steam app and depot this project uploads to (NET-07); null until set up. Holds no credentials. */
    var steamPublish: SteamPublishTarget? = null,
    /** Networking tunables (NET-08), applied to `NetSettings` in the editor and the exported game. */
    var network: NetConfig = NetConfig(),
    /** Steam app ID, on/off and achievement IDs (NET-11), applied to `PlatformSettings`. */
    var steam: SteamSettings = SteamSettings(),
    /**
     * Post-processing defaults of every scene (REN-45 §3.3, EDT-120); a scene overrides single fields with its
     * `PostProcessComponent`. Loaded into `PostProcessConfig.shared` when the project opens, in the editor and in the
     * exported game; the editor copies edits back here.
     */
    var postProcess: PostProcessProfile = PostProcessProfile(),
) {
    companion object {
        const val DEFAULT_SPLASH_SECONDS = 2f
        const val MAX_SPLASH_SECONDS = 10f
        const val MIN_TARGET_FPS = 15
        const val MAX_TARGET_FPS = 240

        /** [fps] as a valid cap: 0 (or less) stays uncapped, anything else is clamped to the supported range. */
        fun normalizedTargetFps(fps: Int): Int = if (fps <= 0) 0 else fps.coerceIn(MIN_TARGET_FPS, MAX_TARGET_FPS)

        /** [seconds] in 0..[MAX_SPLASH_SECONDS]; NaN shows no splash. */
        fun normalizedSplashSeconds(seconds: Float): Float = if (seconds.isNaN()) 0f else seconds.coerceIn(0f, MAX_SPLASH_SECONDS)
    }

    fun getProjectDirectory(): File {
        return File(projectPath).parentFile
    }

    fun getProjectFile(): File {
        return File(projectPath)
    }
}