package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.decode.PlatformDecoders
import com.pafoid.skate.engine.audio.AttenuationModel
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.ClipPicker
import com.pafoid.skate.engine.audio.DestructionAudioConfig
import com.pafoid.skate.engine.audio.DestructionSoundKind
import com.pafoid.skate.engine.audio.DestructionSounds
import com.pafoid.skate.engine.audio.FootstepCadence
import com.pafoid.skate.engine.audio.OverlaySurfaces
import com.pafoid.skate.engine.audio.ReverbZoneResolver
import com.pafoid.skate.engine.audio.SoundImportSettings
import com.pafoid.skate.engine.audio.SoundImportSettingsCache
import com.pafoid.skate.engine.audio.SpatialAudio
import com.pafoid.skate.engine.audio.SplashCooldown
import com.pafoid.skate.engine.audio.StreamMode
import com.pafoid.skate.engine.audio.StreamPolicy
import com.pafoid.skate.engine.audio.StreamingPlayer
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.SurfaceLoopMix
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.audio.SurfaceSounds
import com.pafoid.skate.engine.audio.SurfaceZone
import com.pafoid.skate.engine.audio.SurfaceZoneResult
import com.pafoid.skate.engine.audio.SurfaceZoneVolume
import com.pafoid.skate.engine.audio.SurfaceZones
import com.pafoid.skate.engine.audio.SwimAudioConfig
import com.pafoid.skate.engine.audio.SwimBreath
import com.pafoid.skate.engine.audio.SwimSounds
import com.pafoid.skate.engine.audio.TyreAudio
import com.pafoid.skate.engine.audio.TyreContact
import com.pafoid.skate.engine.audio.TyreSounds
import com.pafoid.skate.engine.audio.UnderwaterFilter
import com.pafoid.skate.engine.audio.UnderwaterProbe
import com.pafoid.skate.engine.audio.VehicleEngineAudio
import com.pafoid.skate.engine.audio.VehicleEngineAudioConfig
import com.pafoid.skate.engine.audio.VoiceManager
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.audio.WeaponAudio
import com.pafoid.skate.engine.audio.WeaponAudioConfig
import com.pafoid.skate.engine.audio.WeaponCue
import com.pafoid.skate.engine.audio.ZoneShape
import com.pafoid.skate.engine.audio.replay.AudioReplayFrame
import com.pafoid.skate.engine.audio.replay.AudioReplaySource
import com.pafoid.skate.engine.audio.replay.AudioReplayTrack
import com.pafoid.skate.engine.audio.replay.ReplayVoicePlayer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.AudioListener
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.replay.ReplayPlayback
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.events.BreathChanged
import com.pafoid.skate.engine.events.DestructibleDamaged
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.events.SurfaceContact
import com.pafoid.skate.engine.events.SurfaceLanded
import com.pafoid.skate.engine.events.SwimSurfaced
import com.pafoid.skate.engine.events.WaterEntered
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.surface.SurfaceBlend
import com.pafoid.skate.engine.terrain.surface.SurfaceQueries
import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector3fc
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Sources with `playOnAwake` start when the scene starts running and every voice is released when it stops, which
 * re-arms `playOnAwake` for the next Play. Explicit `play()` also works while editing, for inspector previews.
 *
 * Replays: [replayTrack] records every voice heard (add it to the replay recorder's tracks). In replay mode the live
 * voices are held and the track's voices play instead; leaving replay mode resumes the live ones where they were.
 *
 * Its event subscriptions are never removed: `EventSystem.unsubscribe` drops every listener of the type,
 * gameplay's included.
 */
class AudioSystem(
    val audioEngine: AudioEngine,
    private val logger: LoggerService,
    private val assetsManager: AssetsManager,
    private val cameraManager: CameraManager,
    private val localPath: (String) -> String = { it },
    /** Null turns splashes off; the ambience still plays. */
    eventSystem: EventSystem? = null,
    private val soundSettings: (String) -> SoundImportSettings = SoundImportSettingsCache()::get,
    /** Refreshed every fixed step; null hears every surface as concrete. */
    var surfaceQueries: SurfaceQueries? = null,
) : System() {
    override val phase: SystemPhase get() = SystemPhase.LATE_UPDATE

    override val runsInEditMode: Boolean get() = true

    override val runsAfter = listOf(CameraManager::class)

    private var isInitialized = false
    var masterVolume = 1.0f
        set(volume) {
            val clamped = volume.coerceIn(0f, 1f)
            field = clamped
            if (clamped > 0.001f) {
                lastNonMutedVolume = clamped
            }
            audioEngine.setMasterVolume(clamped)
        }
    var lastNonMutedVolume = 1.0f

    private var frameDt = 0f
    private var spatialConfigured = false
    private val listenerPos = Vector3f()
    private val listenerVel = Vector3f()
    private val listenerForward = Vector3f(0f, 0f, -1f)
    private val listenerUp = Vector3f(0f, 1f, 0f)
    private val previousPositions = mutableMapOf<Int, Vector3f>()

    private val playbacks = mutableMapOf<Int, Playback>()
    private val clipPicker = ClipPicker()
    private val failedClips = mutableSetOf<String>()
    private val missingClips = mutableSetOf<String>()

    /** By buffer id; absent means never changed, so the whole buffer loops. */
    private val bufferLoops = mutableMapOf<Int, Pair<Long, Long>>()
    private val loopPointWarnings = mutableSetOf<String>()
    private var wasRunning = false

    private var wasPaused = false
    private val heldByPause = mutableSetOf<Int>()

    /** How far the lowering of a pause has come: 0 none, 1 all of it. */
    private var pauseFade = 0f
    private var sceneHasRun = false
    private val kept = KeptVoices(audioEngine)

    /**
     * Whether the game is in Play. A scene that loads in Play is not running yet in its first frame, which this tells
     * from a Stop that puts the saved scene back; null goes by the scene alone.
     */
    var gameInPlay: (() -> Boolean)? = null

    private val inPlay: Boolean get() = gameInPlay?.invoke() ?: scene.isRunning

    var waterAudio = WaterAudioConfig()

    /** Keys are negative, never an entity id (see [ambienceKey], [nextSplashKey]). */
    private val engineSounds = mutableMapOf<Int, EngineSound>()
    private val pendingSplashes = ConcurrentLinkedQueue<WaterEntered>()
    private val splashCooldown = SplashCooldown()
    private val splashPicker = ClipPicker()
    private var nextSplashKey = -1
    private var clock = 0f
    private val heldEngine = mutableSetOf<Int>()

    var surfaceAudio = SurfaceAudioConfig()

    /**
     * A null surface is looked up at the position. A footstep marker names the animated object in [character]: the
     * character owning it gives the surface underfoot and the volume.
     */
    private class SurfaceHit(
        val position: Vector3f,
        val surface: String?,
        val kind: SurfaceSoundKind,
        val volume: Float,
        val character: GameObject? = null,
    )

    private class SurfaceBody {
        val roll = SurfaceLoopMix()
        val slide = SurfaceLoopMix()
        val grind = SurfaceLoopMix()
        val position = Vector3f()
        var rollSpeed = 0f
        var slideSpeed = 0f
        var grindSpeed = 0f
        var grounded = false
        var surface: String? = null
        var lastSeen = 0f
        val isSilent: Boolean get() = roll.isSilent && slide.isSilent && grind.isSilent
    }

    private val pendingSurfaceHits = ConcurrentLinkedQueue<SurfaceHit>()
    private val pendingContacts = ConcurrentLinkedQueue<SurfaceContact>()
    private val surfaceBodies = mutableMapOf<Int, SurfaceBody>()
    private val surfacePicker = ClipPicker()
    private val surfaceBlend = SurfaceBlend()
    private var nextSurfaceKey = -2

    private val characters = query(GroundStateComponent::class)
    private val surfaceZones = query(SurfaceZone::class)
    private val zoneVolumes = ArrayList<SurfaceZoneVolume>()
    private val activeZones = ArrayList<SurfaceZoneVolume>()
    private val zoneResult = SurfaceZoneResult()

    private class Walker {
        val cadence = FootstepCadence()
        val feet = CharacterFeet()
    }

    private val walkers = mutableMapOf<Int, Walker>()
    private val seenCharacters = mutableSetOf<Int>()

    /** One tyre and one skid loop per vehicle, on the load-weighted surfaces of its grounded wheels ([TyreAudio]). */
    private class VehicleTyres {
        val tyre = SurfaceLoopMix()
        val skid = SurfaceLoopMix()
        val contact = TyreContact()
        val position = Vector3f()
        var seen = false
        val isSilent: Boolean get() = tyre.isSilent && skid.isSilent
    }

    private val vehicles = query(VehicleComponent::class)
    private val vehicleTyres = mutableMapOf<Int, VehicleTyres>()
    private val wheelSurface: (String?, Vector3fc) -> SurfaceType = { id, p -> surfaceFor(id, p.x(), p.z()) }

    var vehicleEngineAudio = VehicleEngineAudioConfig()

    private val vehicleEngines = mutableMapOf<Int, VehicleEngineAudio>()

    var destructionAudio = DestructionAudioConfig()

    private class DestructionHit(
        val position: Vector3f, val surface: String, val kind: DestructionSoundKind, val strength: Float, val target: Int,
    )

    private val pendingDestruction = ConcurrentLinkedQueue<DestructionHit>()
    private val crackCooldown = SplashCooldown()

    var weaponAudio = WeaponAudioConfig()

    /** Names each weapon's own clips; without it every weapon plays the built-in sets. */
    var weapons: WeaponLibrary? = null

    private val weaponSounds = WeaponAudio { weapons?.get(it) }

    var swimAudio = SwimAudioConfig()

    private sealed class SwimEvent {
        class Stroke(val position: Vector3f) : SwimEvent()
        class Breath(val body: GameObject, val fraction: Float, val warning: Boolean) : SwimEvent()
        class Surfaced(val body: GameObject) : SwimEvent()
    }

    private val pendingSwim = ConcurrentLinkedQueue<SwimEvent>()
    private val swimBreaths = mutableMapOf<Int, SwimBreath>()
    private val swimBodies = mutableMapOf<Int, GameObject>()

    private val heartbeats = mutableMapOf<Int, Int>()
    private var underwaterAmbienceKey = 0
    private val swimPicker = ClipPicker()

    init {
        eventSystem?.subscribe<WaterEntered> { pendingSplashes.add(it) }
        eventSystem?.subscribe<AnimationEvent> { e ->
            val footstep = SurfaceSounds.isFootstep(e.name)
            if (!footstep && !SwimSounds.isStroke(e.name)) return@subscribe
            val m = e.gameObject.getComponent<Transform>()?.worldMatrix ?: return@subscribe
            val at = Vector3f(m.m30(), m.m31(), m.m32())
            if (footstep) {
                pendingSurfaceHits.add(SurfaceHit(at, null, SurfaceSoundKind.FOOTSTEP, 1f, e.gameObject))
            } else {
                pendingSwim.add(SwimEvent.Stroke(at))
            }
        }
        eventSystem?.subscribe<BreathChanged> { pendingSwim.add(SwimEvent.Breath(it.body, it.fraction, it.warning)) }
        eventSystem?.subscribe<SwimSurfaced> { pendingSwim.add(SwimEvent.Surfaced(it.body)) }
        eventSystem?.subscribe<SurfaceLanded> { e ->
            pendingSurfaceHits.add(SurfaceHit(Vector3f(e.point), e.surface, SurfaceSoundKind.LAND, e.speed))
        }
        eventSystem?.subscribe<SurfaceContact> { pendingContacts.add(it) }
        eventSystem?.subscribe<Fractured> { e ->
            pendingDestruction.add(DestructionHit(Vector3f(e.point), e.surface, DestructionSoundKind.BREAK, e.impulse, e.target.uId))
        }
        eventSystem?.subscribe<DestructibleDamaged> { e ->
            if (e.remaining <= 0f) return@subscribe
            val surface = e.target.getComponent<DestructibleComponent>()?.surface ?: DestructionSounds.DEFAULT
            pendingDestruction.add(DestructionHit(Vector3f(e.point), surface, DestructionSoundKind.CRACK, e.amount, e.target.uId))
        }
        eventSystem?.subscribe<SceneAction.Closed> { if (it.scene === scene && !inPlay) stopAll() }
        eventSystem?.let(weaponSounds::listen)
    }

    /** A pause holds the voices that do not play through it and continues them on resume. */
    override val runsWhilePaused get() = true

    /**
     * Another scene (switch, Restart): the old scene's voices are released, including ones held by the pause, so
     * they neither keep playing as orphans nor resume in the new scene. Those with `keepAcrossScenes` go on
     * ([KeptVoices]).
     */
    override fun init(scene: Scene) {
        val changed = scene !== this.scene
        if (changed) {
            if (wasRunning && inPlay) keepVoices()
            if (inPlay) kept.sceneChanged() else kept.close()
            sceneHasRun = false
            heldByPause.clear()
            wasPaused = false
            wasRunning = false
            playbacks.keys.toList().forEach { releasePlayback(it) }
            releaseEngineSounds()
            closeReplayPlayer()
        }
        super.init(scene)
        if (changed && !kept.isEmpty) showKeptPositions()
    }

    override fun update(dt: Float) {
        if (!isInitialized) {
            if (audioEngine.init()) {
                isInitialized = true
                logger.log("AudioSystem: Audio initialized", LogLevel.INFO)
            } else {
                logger.log("AudioSystem: Failed to initialize - audio disabled", LogLevel.WARN)
                return
            }
        }

        frameDt = dt
        if (!spatialConfigured) {
            audioEngine.configureSpatial()
            spatialConfigured = true
        }
        val replay = scene.replay
        if (replay != null) updateReplay(replay, dt) else updateLive(dt)
    }

    private fun updateLive(dt: Float) {
        if (replayPlayer != null) leaveReplay()
        val running = scene.isRunning
        if (wasRunning && !running) stopAll()
        wasRunning = running

        val paused = running && scene.isPaused
        if (paused != wasPaused) if (paused) pauseEngineSounds() else resumeEngineSounds()
        wasPaused = paused
        updatePauseFade(running, paused)

        updateListener()
        if (!paused) {
            updateUnderwater(dt)
            updateReverbZone()
        }
        updateAudioSources(running, paused)
        if (!inPlay) kept.close()
        kept.update(running && !paused, dt.coerceAtMost(MAX_FADE_STEP), ::refill)
        if (paused) return
        clock += dt
        updateEngineSounds(running)
    }

    private val audioSources = query(AudioComponent::class, includeDisabled = true)
    private val listeners = query(AudioListener::class, includeDisabled = true)
    private val reverbZones = query(ReverbZone::class, includeDisabled = true)
    private val waters = query(WaterComponent::class, includeDisabled = true)

    /** Held, not released, so Resume continues each voice where it was. */
    private fun pauseEngineSounds() {
        heldEngine.clear()
        engineSounds.forEach { (key, ws) ->
            if (!ws.playback.source.isPlaying()) return@forEach
            ws.playback.source.pause()
            heldEngine.add(key)
        }
    }

    private fun resumeEngineSounds() {
        heldEngine.forEach { engineSounds[it]?.playback?.source?.play() }
        heldEngine.clear()
    }

    /** True while the pause holds this source: nothing about it changes. Sounds paused by gameplay stay paused. */
    private fun isHeldByPause(id: Int, ac: AudioComponent, paused: Boolean): Boolean {
        if (!paused || ac.playsWhilePaused) {
            if (heldByPause.remove(id)) playbacks[id]?.resume()
            return false
        }
        val pb = playbacks[id]
        if (pb != null && !ac.isPaused && heldByPause.add(id)) pb.hold()
        return true
    }

    /** The loading screen freezes a new scene as a pause does; it must not lower the music kept from the last one. */
    private fun updatePauseFade(running: Boolean, paused: Boolean) {
        if (!running) {
            if (kept.isEmpty) pauseFade = 0f
            return
        }
        if (!paused) sceneHasRun = true
        if (!sceneHasRun) return
        val step = frameDt / PAUSE_FADE_SECONDS
        pauseFade = (if (paused) pauseFade + step else pauseFade - step).coerceIn(0f, 1f)
    }

    private fun pauseGain(ac: AudioComponent): Float =
        if (ac.bus == BusId.UI || !ac.playsWhilePaused) 1f else 1f + (ac.pausedVolume.coerceIn(0f, 1f) - 1f) * pauseFade

    /** The sound kept from the last scene that [ac] takes over when it plays, if any. */
    private fun keptFor(ac: AudioComponent): Playback? {
        if (kept.isEmpty || !ac.keepAcrossScenes) return null
        return kept.find(ac.clips.ifEmpty { listOf(ac.soundFilePath) }.map(localPath), ac.is3D)
    }

    private fun showKeptPositions() = audioSources.forEach { go ->
        val ac = go.getComponent<AudioComponent>() ?: return@forEach
        keptFor(ac)?.let { ac.heardPosition = it.position(audioEngine).toFloat() }
    }

    private fun keepVoices() {
        playbacks.filterValues { it.isKept }.forEach { (id, pb) ->
            playbacks.remove(id)
            audioEngine.voices.release(id)
            if (id in heldByPause || id in heldByReplay) pb.resume()
            kept.add(pb)
        }
    }

    private fun stopAll() {
        heldByPause.clear()
        wasPaused = false
        kept.close()
        playbacks.keys.toList().forEach { releasePlayback(it) }
        releaseEngineSounds()
        audioSources.forEach { go ->
            go.getComponent<AudioComponent>()?.apply {
                awoken = false
                isPlaying = false
                isPaused = false
                playRequested = false
                seekRequested = null
            }
        }
    }

    private fun updateListener() {
        if (!audioEngine.isInitialized) return
        audioEngine.ensureContextCurrent()

        val listenerObject = listeners.entities
            .firstOrNull { it.getComponent<AudioListener>()?.enabled == true && !isInactiveCamera(it) }
        val pos: Vector3f
        val forward: Vector3f
        val up: Vector3f
        if (listenerObject != null) {
            val rotation = listenerObject.worldRotation
            pos = listenerObject.worldPosition
            forward = rotation.transform(Vector3f(0f, 0f, -1f)).normalize()
            up = rotation.transform(Vector3f(WORLD_UP)).normalize()
        } else {
            val camera = cameraManager.camera
            pos = cameraManager.transform.worldMatrix.getTranslation(Vector3f())
            forward = Vector3f(camera.camForward)
            up = Vector3f(camera.camRight).cross(forward).normalize()
        }
        val body = listenerObject?.getComponent<RigidBody3D>()?.takeIf { it.rawBody != null }
        val velocity = body?.let { Vector3f(it.linearVelocity) } ?: Vector3f()

        listenerPos.set(pos)
        listenerVel.set(velocity)
        listenerForward.set(forward)
        listenerUp.set(up)
        audioEngine.setListenerPosition(pos.x, pos.y, pos.z)
        audioEngine.setListenerOrientation(
            floatArrayOf(forward.x, forward.y, forward.z),
            floatArrayOf(up.x, up.y, up.z)
        )
        audioEngine.setListenerVelocity(velocity.x, velocity.y, velocity.z)
    }

    private fun isInactiveCamera(go: GameObject): Boolean {
        val active = cameraManager.camera.gameObject ?: return false
        return go !== active && go.getComponent<CameraComponent>() != null
    }

    private fun motionVelocity(key: Int, pos: Vector3f, body: RigidBody3D?): Vector3f {
        val previous = previousPositions.put(key, Vector3f(pos))
        if (body != null && body.rawBody != null) return Vector3f(body.linearVelocity)
        return if (previous == null) Vector3f() else SpatialAudio.velocityFromMotion(previous, pos, frameDt)
    }

    private var zoneSend = 0f
    private var zoneLowPass = 1f

    private fun updateReverbZone() {
        val zones = reverbZones.entities.mapNotNull { go ->
            val z = go.getComponent<ReverbZone>()?.takeIf { it.enabled } ?: return@mapNotNull null
            if (go.getComponent<Transform>() == null) return@mapNotNull null
            val pos = go.worldPosition
            ZoneShape(go.uId, pos, z.radius, z.priority, z.preset.params, z.sendLevel, z.lowPassGainHF)
        }
        val active = ReverbZoneResolver.resolve(listenerPos, zones)
        zoneSend = active?.sendLevel ?: 0f
        zoneLowPass = active?.lowPassGainHF ?: 1f
        audioEngine.effects.setReverb(active?.params ?: UnderwaterFilter.REVERB.takeIf { audioEngine.mixer.underwater > 0f })
    }

    private val underwaterProbe = UnderwaterProbe()

    var listenerUnderwater = false
        private set

    /** Every bus but UI fades to the underwater low-pass. */
    private fun updateUnderwater(dt: Float) {
        val environment = scene.getComponent<EnvironmentComponent>()
        val t = environment?.runtime?.renderTime() ?: 0f
        listenerUnderwater = underwaterProbe.isUnderwater(scene, listenerPos.x, listenerPos.y, listenerPos.z, t, environment)
        audioEngine.mixer.updateUnderwater(listenerUnderwater, dt)
    }

    private class SpatialState(val gain: Float, val pitch: Float, val position: Vector3f, val velocity: Vector3f)

    private fun computeSpatial(gameObject: GameObject, ac: AudioComponent): SpatialState {
        val base = audioEngine.mixer.sourceGain(ac.bus, ac.volume) * pauseGain(ac)
        val transform = gameObject.getComponent<Transform>()
        if (transform == null || !ac.is3D) return SpatialState(base, 1f, Vector3f(), Vector3f())
        val worldPos = gameObject.worldPosition
        val vel = motionVelocity(gameObject.uId, worldPos, gameObject.getComponent<RigidBody3D>())
        val attenuation = SpatialAudio.attenuation(
            ac.attenuationModel, worldPos.distance(listenerPos), ac.minDistance, ac.maxDistance, ac.rolloff
        )
        val pitch = SpatialAudio.dopplerPitch(listenerPos, listenerVel, worldPos, vel, effectiveDoppler(ac))
        return SpatialState(base * attenuation, pitch, worldPos, vel)
    }

    /** Music is never Doppler-shifted, whatever its own factor. */
    private fun effectiveDoppler(ac: AudioComponent) = if (ac.bus == BusId.MUSIC) 0f else ac.dopplerFactor

    private fun applyParams(pb: Playback, ac: AudioComponent, sp: SpatialState) {
        pb.stream?.looping = ac.loops
        pb.stream?.reserveBuffers = if (ac.keepAcrossScenes) SCENE_LOAD_BUFFERS else 0
        if (pb.stream == null) pb.source.setLooping(ac.loops)
        pb.source.setRelative(!ac.is3D)
        pb.source.setPosition(sp.position.x, sp.position.y, sp.position.z)
        pb.source.setVelocity(sp.velocity.x, sp.velocity.y, sp.velocity.z)
        pb.source.setVolume(sp.gain)
        pb.source.setPitch(sp.pitch * ac.pitch)
        val bus = audioEngine.mixer.bus(ac.bus)
        audioEngine.effects.applySource(
            pb.source.sourceId,
            bus.effectiveLowPassGainHF * zoneLowPass,
            audioEngine.mixer.reverbSend(ac.bus, zoneSend)
        )
    }

    private fun updateAudioSources(running: Boolean, paused: Boolean) {
        val currentEntities = mutableSetOf<Int>()

        audioSources.forEach { gameObject ->
            val ac = gameObject.getComponent<AudioComponent>() ?: return@forEach
            val id = gameObject.uId
            currentEntities.add(id)
            if (playbacks[id] == null) ac.heardPosition = keptFor(ac)?.position(audioEngine)?.toFloat() ?: 0f
            if (isHeldByPause(id, ac, paused)) return@forEach
            ac.stepFade(frameDt.coerceAtMost(MAX_FADE_STEP))
            val spatial = computeSpatial(gameObject, ac)

            if (running && !paused) awaken(ac)
            applyRequests(id, gameObject, ac, spatial)
            followPlayback(id, ac, spatial)
        }

        (playbacks.keys - currentEntities).forEach { id ->
            releasePlayback(id)
            previousPositions.remove(id)
            clipPicker.forget(id)
        }
    }

    private fun awaken(ac: AudioComponent) {
        if (!ac.playOnAwake || ac.awoken) return
        ac.awoken = true
        ac.play()
    }

    private fun applyRequests(id: Int, gameObject: GameObject, ac: AudioComponent, spatial: SpatialState) {
        if (ac.stopRequested) {
            ac.stopRequested = false
            releasePlayback(id)
        }
        if (ac.pauseRequested) {
            ac.pauseRequested = false
            playbacks[id]?.let {
                it.hold()
                ac.isPaused = true
            }
        }
        if (ac.playRequested) {
            ac.playRequested = false
            startPlayback(id, ac, spatial)
        } else if (ac.seekRequested != null && playbacks[id] != null) {
            val wasPaused = ac.isPaused
            startPlayback(id, ac, spatial)
            if (wasPaused) {
                playbacks[id]?.hold()
                ac.isPaused = true
            }
        }
        playbacks[id]?.entity = gameObject
    }

    private fun followPlayback(id: Int, ac: AudioComponent, spatial: SpatialState) {
        val pb = playbacks[id]
        if (pb == null) {
            ac.isPlaying = false
            ac.isPaused = false
            return
        }
        pb.isKept = ac.keepAcrossScenes && !ac.isPaused
        applyParams(pb, ac, spatial)
        if (!refill(pb)) {
            releasePlayback(id)
            ac.isPlaying = false
            return
        }
        audioEngine.voices.updateAudibility(id, spatial.gain)
        val finished = !ac.isPaused && (pb.stream?.isFinished ?: !pb.source.isPlaying())
        ac.heardPosition = if (finished) 0f else pb.position(audioEngine).toFloat()
        if (finished) releasePlayback(id)
        ac.isPlaying = !finished && !ac.isPaused
    }

    private fun releasePlayback(id: Int) {
        heldByPause.remove(id)
        playbacks.remove(id)?.let {
            audioEngine.effects.release(it.source.sourceId)
            it.close()
        }
        audioEngine.voices.release(id)
    }

    private fun startPlayback(id: Int, ac: AudioComponent, spatial: SpatialState) {
        val from = ac.seekRequested
        ac.seekRequested = null
        val existing = playbacks[id]
        if (existing != null && ac.isPaused && from == null) {
            existing.resume()
            ac.isPaused = false
            return
        }
        if (existing == null && from == null && takeOverKept(id, ac, spatial)) return

        val sameClip = existing?.clip?.takeIf { from != null }
        val clip = sameClip ?: localPath(clipPicker.pick(id, ac.soundFilePath, ac.clips))
        if (!isPlayable(clip)) return

        releasePlayback(id)
        if (!requestVoice(id, ac, spatial)) return

        try {
            val playback = createPlayback(clip, ac)
            playback.voiceId = ++nextVoiceId
            playbacks[id] = playback
            applyParams(playback, ac, spatial)
            ac.isPaused = false
            playback.startAt(from ?: 0f, ac.loops)
        } catch (e: Exception) {
            releasePlayback(id)
            failedClips.add(clip)
            logger.log("AudioSystem: Cannot play '$clip' - ${e.message}", LogLevel.ERROR)
        }
    }

    private fun isPlayable(clip: String): Boolean {
        if (clip.isBlank() || clip in failedClips) return false
        val exists = File(clip).isFile
        if (!exists && missingClips.add(clip)) {
            logger.log("AudioSystem: Sound file not found '$clip' - not played", LogLevel.WARN)
        }
        return exists
    }

    private fun requestVoice(id: Int, ac: AudioComponent, spatial: SpatialState): Boolean {
        val result = audioEngine.voices.request(id, ac.priority, spatial.gain)
        if (result is VoiceManager.Result.Denied) return false
        (result as VoiceManager.Result.Granted<*>).stolen?.let { releaseVoice(it as Int) }
        return true
    }

    private fun takeOverKept(id: Int, ac: AudioComponent, spatial: SpatialState): Boolean {
        val playback = keptFor(ac)
        if (playback == null || !requestVoice(id, ac, spatial)) return false
        kept.take(playback)
        playbacks[id] = playback
        ac.isPaused = false
        return true
    }

    private fun Playback.startAt(seconds: Float, loops: Boolean) {
        if (stream != null) {
            stream.start((seconds.toDouble() * stream.sampleRate).toLong())
            return
        }
        val frames = bufferFrames
        if (seconds > 0f && frames > 0) {
            val frame = (seconds.toDouble() * sampleRate).toLong()
            source.setSampleOffset((if (loops) frame % frames else minOf(frame, frames - 1)).toInt())
        }
        source.play()
    }

    /** Refills a streamed source; false when its decoder failed (logged once per clip). */
    private fun refill(pb: Playback): Boolean {
        val stream = pb.stream ?: return true
        return runCatching { stream.update() }.onFailure { e ->
            if (failedClips.add(pb.clip)) logger.log("AudioSystem: Stopped '${pb.clip}' - ${e.message}", LogLevel.ERROR)
        }.isSuccess
    }

    private fun createPlayback(clip: String, ac: AudioComponent): Playback {
        val settings = soundSettings(clip)
        val mode = if (ac.streamMode == StreamMode.AUTO) settings.streamMode else ac.streamMode
        val stream = StreamPolicy.shouldStream(clip, ac.bus, mode, File(clip).length())
        val source = audioEngine.createSource(!stream && ac.loops, !ac.is3D)
        try {
            if (stream) {
                val decoder = PlatformDecoders.audio.openStream(clip, mono = ac.is3D)
                val region = settings.loopFrames(decoder.sampleRate, null)
                val player = StreamingPlayer(decoder, source.asStreamSink(), ac.loops, loopRegion = region)
                return Playback(clip, source, player, ac.is3D)
            }
            val buffer = assetsManager.getSound(clip)
            if (buffer.bufferId == -1) throw IllegalStateException("sound buffer not loaded")
            applyLoopPoints(clip, buffer.bufferId, settings)
            source.setBuffer(buffer.bufferId)
            return Playback(clip, source, null, ac.is3D).also {
                it.sampleRate = bufferRate(buffer.bufferId)
                it.bufferFrames = audioEngine.audioDevice.info(buffer.bufferId)?.frames ?: 0L
            }
        } catch (e: Exception) {
            source.close()
            throw e
        }
    }

    /**
     * OpenAL refuses to change a buffer's loop points while another source holds it; it is tried again on the next play.
     */
    private fun applyLoopPoints(clip: String, bufferId: Int, settings: SoundImportSettings) {
        val applied = bufferLoops[bufferId]
        if (!settings.hasLoopRegion && applied == null) return
        val buffers = audioEngine.audioDevice
        val info = buffers.info(bufferId) ?: return
        val wanted = settings.loopFrames(info.sampleRate, info.frames)?.let { it.start to it.end }
        if (wanted == applied) return
        val (start, end) = wanted ?: (0L to info.frames)
        if (!buffers.setLoopPoints(bufferId, start, end)) {
            if (loopPointWarnings.add(clip)) logger.log("AudioSystem: Loop points not applied to '$clip' (unsupported or in use)", LogLevel.WARN)
            return
        }
        if (wanted == null) bufferLoops.remove(bufferId) else bufferLoops[bufferId] = wanted
    }

    /** A stolen voice: an entity's ([AudioComponent]) or an engine water or surface sound's (negative key). */
    private fun releaseVoice(key: Int) = if (key >= 0) releasePlayback(key) else releaseEngineSound(key)

    private enum class EngineSoundKind(val oneShot: Boolean, val water: Boolean, val surface: Boolean = false) {
        SPLASH(true, true), AMBIENCE(false, true), SURFACE_ONE_SHOT(true, false, true), SURFACE_LOOP(false, false, true),
        DESTRUCTION(true, false), SWIM(true, false), SWIM_LOOP(false, false),
        VEHICLE_ENGINE(false, false), WEAPON(true, false);

        val swim: Boolean get() = this == SWIM || this == SWIM_LOOP
    }

    /** [clip] is the reference it was started with, so an ambience restarts when its water's clip is edited. */
    private class EngineSound(
        val playback: Playback,
        val position: Vector3f,
        val volume: Float,
        val kind: EngineSoundKind,
        val clip: String,
        val minDistance: Float,
        val maxDistance: Float,
    )

    private val waterCenter = Vector3f()

    private fun updateEngineSounds(running: Boolean) {
        updateWater(running)
        updateSurfaces(running)
        updateVehicleEngines(running)
        updateDestruction(running)
        updateWeapons(running)
        updateSwim(running)
        engineSounds.entries.filter { it.value.kind.oneShot }.forEach { (key, ws) ->
            if (!ws.playback.source.isPlaying()) {
                releaseEngineSound(key)
                return@forEach
            }
            applyEngineSound(key, ws, splashGain(ws.position, ws.volume, ws.minDistance, ws.maxDistance))
        }
    }

    private fun updateWater(running: Boolean) {
        val config = waterAudio
        if (!running || !config.enabled) {
            pendingSplashes.clear()
            if (engineSounds.values.any { it.kind.water }) releaseWater()
            return
        }
        startSplashes(config)
        updateAmbience(config)
    }

    private fun splashGain(position: Vector3f, volume: Float, minDistance: Float, maxDistance: Float): Float =
        audioEngine.mixer.sourceGain(BusId.SFX, volume) * SpatialAudio.attenuation(
            AttenuationModel.INVERSE_CLAMPED, position.distance(listenerPos), minDistance, maxDistance, 1f,
        )

    private fun startSplashes(defaults: WaterAudioConfig) {
        var started = 0
        while (true) {
            val event = pendingSplashes.poll() ?: break
            if (started >= defaults.maxSplashesPerFrame) continue
            if (!splashCooldown.tryStart(event.body.uId, clock, defaults.splashCooldown)) continue
            val position = event.body.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: continue
            val config = defaults.forWater(event.water.getComponent<WaterComponent>())
            val body = event.body.getComponent<RigidBody3D>()?.takeIf { it.rawBody != null }
            val volume = config.splashVolume * WaterAudio.splashGain(body?.linearVelocity ?: Vector3f())
            val clip = splashPicker.pick(SPLASH_PICKER_OWNER, "", config.splashClips)
            val key = nextSplashKey
            nextSplashKey = if (nextSplashKey <= Int.MIN_VALUE + 2) -1 else nextSplashKey - 2
            val gain = splashGain(position, volume, config.splashMinDistance, config.splashMaxDistance)
            val sound = startEngineSound(key, clip, looping = false, config.splashPriority, gain) ?: continue
            EngineSound(
                sound, position, volume, EngineSoundKind.SPLASH, clip, config.splashMinDistance, config.splashMaxDistance,
            ).also {
                engineSounds[key] = it
                applyEngineSound(key, it, gain)
            }
            sound.source.play()
            started++
        }
    }

    /** Settings are read every frame, so an inspector edit is heard at once and an edited clip restarts the loop. */
    private fun updateAmbience(defaults: WaterAudioConfig) {
        val seen = mutableSetOf<Int>()
        waters.forEach { go ->
            val water = go.getComponent<WaterComponent>()?.takeIf { it.enabled } ?: return@forEach
            val config = defaults.forWater(water)
            if (config.ambienceClip.isBlank()) return@forEach
            if (go.getComponent<Transform>()?.enabled != true) return@forEach
            val m = Matrix4f().translation(go.worldPosition).rotate(go.worldRotation)
            waterCenter.set(m.m30(), m.m31(), m.m32())
            val key = ambienceKey(go.uId)
            var existing = engineSounds[key]
            if (existing != null && existing.clip != config.ambienceClip) {
                releaseEngineSound(key)
                existing = null
            }
            val point = WaterAudio.nearestSurfacePoint(
                waterCenter, atan2(m.m20(), m.m22()), water.sizeX, water.sizeZ, listenerPos, existing?.position ?: Vector3f()
            )
            val distance = point.distance(listenerPos)
            val reach = if (existing == null) config.ambienceMaxDistance else config.ambienceMaxDistance * 1.1f
            if (distance > reach) return@forEach
            val gain = audioEngine.mixer.sourceGain(BusId.SFX, config.ambienceVolume) * SpatialAudio.attenuation(
                AttenuationModel.LINEAR_CLAMPED, distance, config.ambienceMinDistance, config.ambienceMaxDistance, 1f,
            )
            val ws = existing ?: run {
                val sound = startEngineSound(key, config.ambienceClip, looping = true, config.ambiencePriority, gain)
                    ?: return@forEach
                EngineSound(
                    sound, point, config.ambienceVolume, EngineSoundKind.AMBIENCE, config.ambienceClip,
                    config.ambienceMinDistance, config.ambienceMaxDistance,
                ).also {
                    engineSounds[key] = it
                    applyEngineSound(key, it, gain)
                    sound.source.play()
                }
            }
            seen += key
            applyEngineSound(key, ws, gain)
        }
        engineSounds.filter { it.value.kind == EngineSoundKind.AMBIENCE && it.key !in seen }.keys.forEach { releaseEngineSound(it) }
    }

    private fun WaterAudioConfig.forWater(water: WaterComponent?): WaterAudioConfig = if (water == null) this else withOverrides(
        ambienceClip = water.ambienceClip,
        ambienceVolume = water.ambienceVolume,
        ambienceMinDistance = water.ambienceMinDistance,
        ambienceMaxDistance = water.ambienceMaxDistance,
        splashClips = water.splashClips,
        splashVolume = water.splashVolume,
        splashMinDistance = water.splashMinDistance,
        splashMaxDistance = water.splashMaxDistance,
    )

    private fun applyEngineSound(key: Int, ws: EngineSound, gain: Float) {
        val source = ws.playback.source
        source.setPosition(ws.position.x, ws.position.y, ws.position.z)
        source.setVolume(gain)
        val bus = audioEngine.mixer.bus(BusId.SFX)
        audioEngine.effects.applySource(source.sourceId, bus.effectiveLowPassGainHF * zoneLowPass, audioEngine.mixer.reverbSend(BusId.SFX, zoneSend))
        audioEngine.voices.updateAudibility(key, gain)
    }

    /** Not yet playing; null when the clip is missing, fails to load or no voice is free. */
    private fun startEngineSound(key: Int, reference: String, looping: Boolean, priority: Int, gain: Float): Playback? {
        val clip = localPath(reference)
        if (!isPlayable(clip)) return null
        val result = audioEngine.voices.request(key, priority, gain)
        if (result is VoiceManager.Result.Denied) return null
        (result as VoiceManager.Result.Granted<*>).stolen?.let { releaseVoice(it as Int) }
        val source = audioEngine.createSource(looping, false)
        return try {
            val buffer = assetsManager.getSound(clip)
            if (buffer.bufferId == -1) throw IllegalStateException("sound buffer not loaded")
            applyLoopPoints(clip, buffer.bufferId, soundSettings(clip))
            source.setBuffer(buffer.bufferId)
            source.setLooping(looping)
            source.setRelative(false)
            Playback(clip, source, null).also {
                it.voiceId = ++nextVoiceId
                it.sampleRate = bufferRate(buffer.bufferId)
            }
        } catch (e: Exception) {
            source.close()
            audioEngine.voices.release(key)
            failedClips.add(clip)
            logger.log("AudioSystem: Cannot play '$clip' - ${e.message}", LogLevel.ERROR)
            null
        }
    }

    private fun bufferRate(bufferId: Int): Int = audioEngine.audioDevice.info(bufferId)?.sampleRate ?: 0

    private var nextVoiceId = 0

    /** Records what this system plays; add it to the replay recorder's tracks (`addReplay(tracks = ...)`). */
    val replayTrack: AudioReplayTrack by lazy {
        AudioReplayTrack(AudioReplaySource(::captureAudio), audioEngine.voices.maxVoices)
    }

    /** Silences the live output until the hold is closed (a replay export, whose audio is rendered offline). */
    fun muteOutput(): AutoCloseable = audioEngine.muteOutput()

    /** The live listener, reverb and every voice heard, for [replayTrack]. */
    fun captureAudio(frame: AudioReplayFrame, entityIndex: (GameObject) -> Int) {
        frame.listenerPosition.set(listenerPos)
        frame.listenerForward.set(listenerForward)
        frame.listenerUp.set(listenerUp)
        frame.reverb = audioEngine.effects.reverb
        (playbacks.values + kept.playbacks).forEach { captureVoice(frame, it, entityIndex) }
        engineSounds.values.forEach { captureVoice(frame, it.playback, entityIndex) }
    }

    private fun captureVoice(frame: AudioReplayFrame, pb: Playback, entityIndex: (GameObject) -> Int) {
        val stream = pb.stream
        val heard = if (stream != null) !stream.paused && !stream.isFinished else pb.source.isPlaying()
        val id = pb.source.sourceId
        val params = audioEngine.sources.paramsOf(id)
        val v = if (heard && pb.voiceId != 0 && params != null) frame.add() else null
        if (v == null || params == null) return
        v.id = pb.voiceId
        v.clip = pb.clip
        v.entity = pb.entity?.let(entityIndex) ?: -1
        v.looping = stream?.looping ?: params.looping
        v.relative = params.relative
        v.position.set(params.position)
        v.gain = params.gain
        v.pitch = params.pitch
        v.lowPass = audioEngine.effects.lowPassOf(id)
        v.send = audioEngine.effects.sendOf(id)
        v.offset = pb.position(audioEngine)
    }

    private var replayPlayer: ReplayVoicePlayer? = null
    private val heldByReplay = mutableSetOf<Int>()
    private val heldEngineByReplay = mutableSetOf<Int>()
    private var lastReplayTime = Double.NaN

    /** Replay mode: the live voices are held and [replayTrack]'s voices play at the replayed time and speed. */
    private fun updateReplay(replay: ReplayPlayback, dt: Float) {
        val player = replayPlayer ?: enterReplay()
        audioEngine.ensureContextCurrent()
        if (replay.reverse) {
            player.stopAll()
            lastReplayTime = Double.NaN
            return
        }
        if (!replay.playing) {
            player.pause()
            return
        }
        val expected = lastReplayTime + dt.toDouble() * replay.speed
        val jumped = lastReplayTime.isNaN() || abs(replay.time - expected) > REPLAY_JUMP_SECONDS
        lastReplayTime = replay.time
        player.sync(replayTrack.current, replay.speed, restart = jumped)
    }

    private fun enterReplay(): ReplayVoicePlayer {
        kept.close()
        heldByReplay.clear()
        playbacks.forEach { (id, pb) ->
            if (!pb.source.isPlaying()) return@forEach
            pb.hold()
            heldByReplay += id
        }
        heldEngineByReplay.clear()
        engineSounds.forEach { (key, ws) ->
            if (!ws.playback.source.isPlaying()) return@forEach
            ws.playback.source.pause()
            heldEngineByReplay += key
        }
        lastReplayTime = Double.NaN
        return ReplayVoicePlayer(audioEngine, logger, soundSettings = soundSettings).also { replayPlayer = it }
    }

    private fun leaveReplay() {
        closeReplayPlayer()
        audioEngine.ensureContextCurrent()
        heldByReplay.forEach { playbacks[it]?.resume() }
        heldByReplay.clear()
        heldEngineByReplay.forEach { engineSounds[it]?.playback?.source?.play() }
        heldEngineByReplay.clear()
    }

    private fun closeReplayPlayer() {
        val player = replayPlayer ?: return
        replayPlayer = null
        if (audioEngine.isInitialized) audioEngine.ensureContextCurrent()
        player.close()
    }

    private fun surfaceFor(id: String?, x: Float, z: Float): SurfaceType =
        id?.let(OverlaySurfaces::resolve) ?: surfaceQueries?.surfaceAt(x, z) ?: SurfaceTypes.DEFAULT

    private fun collectSurfaceZones() {
        activeZones.clear()
        var i = 0
        surfaceZones.forEach { go ->
            val zone = go.getComponent<SurfaceZone>()?.takeIf { it.enabled } ?: return@forEach
            if (go.getComponent<Transform>() == null) return@forEach
            val v = zoneVolumes.getOrNull(i) ?: SurfaceZoneVolume().also { zoneVolumes += it }
            i++
            val m = go.worldMatrix()
            m.getTranslation(v.center)
            m.getUnnormalizedRotation(v.inverseRotation).normalize().conjugate()
            m.getScale(v.halfExtents)
            v.shape = zone.shape
            v.surface = OverlaySurfaces.resolve(zone.surface)
            v.mode = zone.mode
            v.falloff = zone.falloff
            v.priority = zone.priority
            activeZones += v
        }
    }

    private fun zonesAt(point: Vector3f, config: SurfaceAudioConfig): SurfaceZoneResult? {
        val reach = config.maxDistance * config.maxDistance
        if (activeZones.isEmpty() || point.distanceSquared(listenerPos) > reach) return null
        return SurfaceZones.resolve(point, activeZones, zoneResult).takeUnless { it.isEmpty }
    }

    private fun takeSurfaceKey(): Int = nextSurfaceKey.also {
        nextSurfaceKey = if (nextSurfaceKey <= Int.MIN_VALUE + 4) -2 else nextSurfaceKey - 4
    }

    private fun updateSurfaces(running: Boolean) {
        val config = surfaceAudio
        if (!running || !config.enabled) {
            val heard = surfaceBodies.isNotEmpty() || vehicleTyres.isNotEmpty()
            if (heard || engineSounds.values.any { it.kind.surface }) releaseSurfaces()
            pendingSurfaceHits.clear()
            pendingContacts.clear()
            walkers.clear()
            return
        }
        if (config.characterFootsteps) updateCharacters(config) else walkers.clear()
        collectSurfaceZones()
        startSurfaceHits(config)
        while (true) {
            val c = pendingContacts.poll() ?: break
            val body = surfaceBodies.getOrPut(c.body.uId) { SurfaceBody() }
            body.position.set(c.point)
            body.rollSpeed = c.rollSpeed
            body.slideSpeed = c.slideSpeed
            body.grindSpeed = c.grindSpeed
            body.grounded = c.grounded
            body.surface = c.surface
            body.lastSeen = clock
        }
        val it = surfaceBodies.entries.iterator()
        while (it.hasNext()) {
            val body = it.next().value
            updateSurfaceBody(body, config)
            if (clock - body.lastSeen > config.contactTimeout && body.isSilent) it.remove()
        }
        updateVehicles(config)
    }

    private fun updateVehicles(config: SurfaceAudioConfig) {
        vehicles.forEach { go ->
            val vehicle = go.getComponent<VehicleComponent>()?.takeIf { it.enabled } ?: return@forEach
            val tyres = vehicleTyres.getOrPut(go.uId) { VehicleTyres() }
            tyres.seen = true
            val body = go.getComponent<RigidBody3D>()
            val chassisSpeed = if (body?.rawBody != null) body.linearVelocity.length() else 0f
            val wheels = vehicle.wheels
            val radius = { i: Int -> wheels.getOrNull(i)?.radius ?: 0f }
            val c = TyreAudio.aggregate(vehicle.wheelStates, radius, chassisSpeed, wheelSurface, tyres.contact)
            tyres.position.set(if (c.grounded) c.position else go.worldPosition)
        }
        val it = vehicleTyres.values.iterator()
        while (it.hasNext()) {
            val tyres = it.next()
            if (!tyres.seen) tyres.contact.grounded = false
            updateVehicleTyres(tyres, config)
            if (!tyres.seen && tyres.isSilent) it.remove()
            tyres.seen = false
        }
    }

    private fun updateVehicleTyres(tyres: VehicleTyres, config: SurfaceAudioConfig) {
        val c = tyres.contact
        if (!c.grounded) {
            tyres.tyre.silence()
            tyres.skid.silence()
        } else {
            val tyreLevel = config.tyreVolume * SurfaceSounds.speedLevel(c.speed, config.fullTyreSpeed)
            tyres.tyre.setTargets(c.first, c.firstWeight, c.second, c.secondWeight, tyreLevel)
            val skidLevel = config.skidVolume * TyreAudio.skidLevel(c, config)
            tyres.skid.setTargets(c.first, c.firstWeight, c.second, c.secondWeight, skidLevel)
            zonesAt(tyres.position, config)?.let { zones ->
                zones.applyTo(tyres.tyre, tyreLevel)
                zones.applyTo(tyres.skid, skidLevel)
            }
        }
        tyres.tyre.step(frameDt, config.fadePerSecond)
        tyres.skid.step(frameDt, config.fadePerSecond)
        playLoopLayers(tyres.tyre, SurfaceSoundKind.TYRE, tyres.position, TyreAudio.pitch(c.speed, config), config)
        playLoopLayers(tyres.skid, SurfaceSoundKind.SKID, tyres.position, 1f, config)
    }

    private fun updateVehicleEngines(running: Boolean) {
        val config = vehicleEngineAudio
        if (!running || !config.enabled) {
            releaseVehicleEngines()
            return
        }
        vehicles.forEach { go ->
            val vehicle = go.getComponent<VehicleComponent>()?.takeIf { it.enabled } ?: return@forEach
            val position = go.worldPosition
            if (position.distance(listenerPos) > config.maxDistance) return@forEach
            val engine = vehicleEngines.getOrPut(go.uId) { VehicleEngineAudio() }
            engine.seen = true
            engine.position.set(position)
            engine.update(vehicle, config, frameDt)
        }
        val it = vehicleEngines.values.iterator()
        while (it.hasNext()) {
            val engine = it.next()
            if (!engine.seen) engine.fadeOut(config, frameDt)
            playVehicleEngine(engine, config)
            if (!engine.seen && engine.isSilent) it.remove()
            engine.seen = false
        }
    }

    /** Silent voices are released before new ones start, so an engine never holds more than its share. */
    private fun playVehicleEngine(engine: VehicleEngineAudio, config: VehicleEngineAudioConfig) {
        releaseSilentVoices(engine)
        for (voice in engine.voices) {
            if (voice.gain <= 0f) continue
            val gain = splashGain(engine.position, voice.gain, config.minDistance, config.maxDistance)
            val sound = engineSounds[voice.key]
            if (sound == null) {
                if (!startVehicleEngine(voice, engine.position, gain, config) && !voice.looping) engine.endShift()
                continue
            }
            sound.position.set(engine.position)
            applyEngineSound(voice.key, sound, gain)
            sound.playback.source.setPitch(voice.pitch)
        }
    }

    private fun releaseSilentVoices(engine: VehicleEngineAudio) {
        for (voice in engine.voices) {
            val sound = engineSounds[voice.key]
            val ended = sound != null && !voice.looping && !sound.playback.source.isPlaying()
            if (ended) engine.endShift()
            if (sound != null && (voice.gain <= 0f || sound.clip != voice.clip)) releaseEngineSound(voice.key)
            if (voice.key !in engineSounds) voice.key = 0
        }
    }

    private fun startVehicleEngine(
        voice: VehicleEngineAudio.Voice,
        position: Vector3f,
        gain: Float,
        config: VehicleEngineAudioConfig,
    ): Boolean {
        val key = takeSurfaceKey()
        val priority = if (voice.looping) config.loopPriority else config.cuePriority
        val playback = startEngineSound(key, voice.clip, voice.looping, priority, gain) ?: return false
        val sound = EngineSound(
            playback, Vector3f(position), voice.gain, EngineSoundKind.VEHICLE_ENGINE, voice.clip, config.minDistance,
            config.maxDistance,
        )
        engineSounds[key] = sound
        voice.key = key
        applyEngineSound(key, sound, gain)
        playback.source.setPitch(voice.pitch)
        playback.source.play()
        return true
    }

    private fun releaseVehicleEngines() {
        if (vehicleEngines.isEmpty()) return
        engineSounds.filterValues { it.kind == EngineSoundKind.VEHICLE_ENGINE }.keys.forEach { releaseEngineSound(it) }
        vehicleEngines.clear()
    }

    private fun startSurfaceHits(config: SurfaceAudioConfig) {
        var started = 0
        while (true) {
            val hit = pendingSurfaceHits.poll() ?: break
            if (started >= config.maxOneShotsPerFrame) continue
            val owner = hit.character?.let(::groundOwner)
            if (owner != null) walkers.getOrPut(owner.uId) { Walker() }.cadence.marker()
            val position = owner?.worldPosition ?: hit.position
            val surfaceId = owner?.getComponent<GroundStateComponent>()?.groundSurface ?: hit.surface
            val ground = surfaceFor(surfaceId, position.x, position.z)
            val volume = oneShotVolume(hit, owner, config)
            started += playSurfaceHit(ground, hit.kind, position, volume, config.maxOneShotsPerFrame - started)
        }
    }

    private fun playSurfaceHit(
        ground: SurfaceType, kind: SurfaceSoundKind, position: Vector3f, volume: Float, budget: Int,
    ): Int {
        val config = surfaceAudio
        val zones = zonesAt(position, config)
        val surface = zones?.oneShotSurface(ground) ?: ground
        var started = if (playSurfaceOneShot(surface, kind, position, volume, config)) 1 else 0
        if (zones != null && started < budget) {
            val layer = zones.layerOver(surface)
            val layerVolume = volume * zones.layerWeight
            if (layer != null && playSurfaceOneShot(layer, kind, position, layerVolume, config)) started++
        }
        return started
    }

    private fun playSurfaceOneShot(
        surface: SurfaceType, kind: SurfaceSoundKind, position: Vector3f, volume: Float, config: SurfaceAudioConfig,
    ): Boolean {
        val clips = config.clips(surface, kind)
        if (clips.isEmpty()) return false
        val clip = surfacePicker.pick(SurfaceSounds.setName(surface, kind).hashCode(), "", clips)
        val key = takeSurfaceKey()
        val gain = splashGain(position, volume, config.minDistance, config.maxDistance)
        val sound = startEngineSound(key, clip, looping = false, config.oneShotPriority, gain)
        if (sound != null) {
            EngineSound(
                sound, position, volume, EngineSoundKind.SURFACE_ONE_SHOT, clip, config.minDistance, config.maxDistance,
            ).also {
                engineSounds[key] = it
                applyEngineSound(key, it, gain)
            }
            sound.source.play()
        }
        return sound != null
    }

    /**
     * Steps and landings of every character standing on its own feet ([FootstepCadence]), queued as surface hits on
     * the ground probe's surface (null: the terrain at the character).
     */
    private fun updateCharacters(config: SurfaceAudioConfig) {
        characters.forEach { go ->
            val ground = go.getComponent<GroundStateComponent>()?.takeIf { it.enabled } ?: return@forEach
            val body = CharacterBodies.of(go)?.takeIf { CharacterBodies.inWorld(it) } ?: return@forEach
            seenCharacters += go.uId
            val walker = walkers.getOrPut(go.uId) { Walker() }
            val cadence = walker.cadence
            val v = CharacterBodies.velocity(body)
            val footing = when {
                !canStep(go) -> FootstepCadence.Footing.OFF_FEET
                ground.isGrounded -> FootstepCadence.Footing.STANDING
                else -> FootstepCadence.Footing.AIRBORNE
            }
            val standing = footing == FootstepCadence.Footing.STANDING
            val footDown = if (standing) walker.feet.update(go, v, frameDt, clock) else null
            val kind = cadence.update(frameDt, footing, v, config, footDown) ?: return@forEach
            val volume = if (kind == SurfaceSoundKind.LAND) {
                cadence.impactSpeed
            } else {
                FootstepCadence.footstepGain(horizontalSpeed(v), config)
            }
            pendingSurfaceHits.add(SurfaceHit(Vector3f(go.worldPosition), ground.groundSurface, kind, volume))
        }
        walkers.keys.retainAll(seenCharacters)
        seenCharacters.clear()
    }

    /** Riding a board or vehicle, or swimming: the feet are not on the ground. */
    private fun canStep(go: GameObject): Boolean {
        val mounted = go.getComponent<MountRiderComponent>()?.takeIf { it.enabled }?.mounted == true
        val swim = go.getComponent<SwimComponent>()?.takeIf { it.enabled }
        val swimming = swim != null && swim.state != SwimState.NONE
        return !mounted && !swimming
    }

    /** The marker's object or its nearest ancestor with a ground probe. */
    private fun groundOwner(go: GameObject): GameObject? {
        var at: GameObject? = go
        while (at != null) {
            if (at.getComponent<GroundStateComponent>() != null) return at
            at = at.parent
        }
        return null
    }

    /** A marker footstep on a character scales with its speed; full volume for a character without a body. */
    private fun oneShotVolume(hit: SurfaceHit, owner: GameObject?, config: SurfaceAudioConfig): Float =
        when (hit.kind) {
            SurfaceSoundKind.LAND -> config.landVolume * SurfaceSounds.landGain(hit.volume, config.fullLandSpeed)
            else -> config.footstepVolume * (owner?.let { speedGain(it, config) } ?: hit.volume)
        }

    /** Null without a body in the world. */
    private fun speedGain(character: GameObject, config: SurfaceAudioConfig): Float? {
        val body = CharacterBodies.of(character)?.takeIf { CharacterBodies.inWorld(it) } ?: return null
        return FootstepCadence.footstepGain(horizontalSpeed(CharacterBodies.velocity(body)), config)
    }

    private fun horizontalSpeed(v: Vector3f): Float = sqrt(v.x * v.x + v.z * v.z)

    private fun updateSurfaceBody(body: SurfaceBody, config: SurfaceAudioConfig) {
        val p = body.position
        val heard = body.grounded && clock - body.lastSeen <= config.contactTimeout
        if (!heard) {
            body.roll.silence()
            body.slide.silence()
            body.grind.silence()
        } else {
            val fixed = body.surface?.let(OverlaySurfaces::resolve)
            val blend = surfaceBlend
            if (fixed != null) {
                blend.first = fixed; blend.firstWeight = 1f; blend.second = fixed; blend.secondWeight = 0f
            } else {
                val queries = surfaceQueries
                if (queries != null) queries.blendAt(p.x, p.z, blend) else {
                    blend.first = SurfaceTypes.DEFAULT; blend.firstWeight = 1f
                    blend.second = SurfaceTypes.DEFAULT; blend.secondWeight = 0f
                }
            }
            val rollLevel = config.rollVolume * SurfaceSounds.speedLevel(body.rollSpeed, config.fullRollSpeed)
            body.roll.setTargets(blend.first, blend.firstWeight, blend.second, blend.secondWeight, rollLevel)
            val slideLevel = config.slideVolume * SurfaceSounds.speedLevel(body.slideSpeed, config.fullSlideSpeed)
            body.slide.setTargets(blend.first, 1f, blend.first, 0f, slideLevel)
            val grindLevel = config.grindVolume * SurfaceSounds.speedLevel(body.grindSpeed, config.fullGrindSpeed)
            body.grind.setTargets(blend.first, 1f, blend.first, 0f, grindLevel)
            zonesAt(p, config)?.let { zones ->
                zones.applyTo(body.roll, rollLevel)
                zones.applyTo(body.slide, slideLevel)
                zones.applyTo(body.grind, grindLevel)
            }
        }
        val dt = frameDt
        body.roll.step(dt, config.fadePerSecond)
        body.slide.step(dt, config.fadePerSecond)
        body.grind.step(dt, config.fadePerSecond)
        val pitch = SurfaceSounds.rollPitch(body.rollSpeed, config)
        playLoopLayers(body.roll, SurfaceSoundKind.ROLL, p, pitch, config)
        playLoopLayers(body.slide, SurfaceSoundKind.SLIDE, p, 1f, config)
        playLoopLayers(body.grind, SurfaceSoundKind.GRIND, p, SurfaceSounds.grindPitch(body.grindSpeed, config), config)
    }

    /** Vehicle tyres and skids carry to [SurfaceAudioConfig.vehicleMaxDistance], the rest to its `maxDistance`. */
    private fun playLoopLayers(mix: SurfaceLoopMix, kind: SurfaceSoundKind, position: Vector3f, pitch: Float, config: SurfaceAudioConfig) {
        val maxDistance = if (TyreSounds.isTyreKind(kind)) config.vehicleMaxDistance else config.maxDistance
        mix.removeSilent { layer -> if (layer.voiceKey != 0) releaseEngineSound(layer.voiceKey) }
        for (layer in mix.layers) {
            if (layer.voiceKey != 0 && layer.voiceKey !in engineSounds) layer.voiceKey = 0
            if (layer.gain <= 0f) continue
            val gain = splashGain(position, layer.gain, config.minDistance, maxDistance)
            var ws = engineSounds[layer.voiceKey]
            if (ws == null) {
                val clip = config.clips(layer.surface, kind).firstOrNull { it.isNotBlank() } ?: continue
                val key = takeSurfaceKey()
                val sound = startEngineSound(key, clip, looping = true, config.loopPriority, gain) ?: continue
                ws = EngineSound(
                    sound, Vector3f(position), layer.gain, EngineSoundKind.SURFACE_LOOP, clip, config.minDistance,
                    maxDistance,
                )
                engineSounds[key] = ws
                layer.voiceKey = key
                applyEngineSound(key, ws, gain)
                sound.source.setPitch(pitch)
                sound.source.play()
                continue
            }
            ws.position.set(position)
            applyEngineSound(layer.voiceKey, ws, gain)
            ws.playback.source.setPitch(pitch)
        }
    }

    /** Capped per frame; cracks also once per prop per cooldown. */
    private fun updateDestruction(running: Boolean) {
        val config = destructionAudio
        if (!running || !config.enabled) {
            pendingDestruction.clear()
            if (engineSounds.values.any { it.kind == EngineSoundKind.DESTRUCTION }) releaseDestruction()
            return
        }
        var breaks = 0
        var cracks = 0
        while (true) {
            val hit = pendingDestruction.poll() ?: break
            val volume = when (hit.kind) {
                DestructionSoundKind.BREAK -> {
                    if (breaks >= config.maxBreaksPerFrame) continue
                    config.breakVolume * DestructionSounds.breakGain(hit.strength, config.fullBreakImpulse)
                }
                DestructionSoundKind.CRACK -> {
                    if (cracks >= config.maxCracksPerFrame || hit.strength < config.crackMinDamage) continue
                    if (!crackCooldown.tryStart(hit.target, clock, config.crackCooldown)) continue
                    config.crackVolume * DestructionSounds.crackGain(hit.strength, config.fullCrackDamage)
                }
            }
            val clips = config.clips(hit.surface, hit.kind)
            if (clips.isEmpty()) continue
            val clip = surfacePicker.pick(DestructionSounds.setName(hit.surface, hit.kind).hashCode(), "", clips)
            val key = takeSurfaceKey()
            val gain = splashGain(hit.position, volume, config.minDistance, config.maxDistance)
            val priority = if (hit.kind == DestructionSoundKind.BREAK) config.breakPriority else config.crackPriority
            val sound = startEngineSound(key, clip, looping = false, priority, gain) ?: continue
            EngineSound(sound, hit.position, volume, EngineSoundKind.DESTRUCTION, clip, config.minDistance, config.maxDistance).also {
                engineSounds[key] = it
                applyEngineSound(key, it, gain)
            }
            sound.source.play()
            if (hit.kind == DestructionSoundKind.BREAK) breaks++ else cracks++
        }
    }

    private fun updateWeapons(running: Boolean) {
        val config = weaponAudio
        if (!running || !config.enabled) {
            if (!weaponSounds.isIdle) releaseWeapons()
            return
        }
        weaponSounds.followHolders()
        weaponSounds.drain(config, listenerPos).forEach { startWeaponSound(it, config) }
    }

    private fun startWeaponSound(cue: WeaponCue, config: WeaponAudioConfig) {
        val level = config.level(cue.kind)
        val gain = splashGain(cue.position, level.volume, level.minDistance, level.maxDistance)
        val room = weaponSounds.room(cue, config, gain) { key ->
            engineSounds[key]?.let { splashGain(it.position, it.volume, it.minDistance, it.maxDistance) } ?: 0f
        }
        val clip = weaponSounds.clip(cue)
        if (clip.isBlank() || !room.granted) return
        room.victim?.let(::releaseEngineSound)
        val key = takeSurfaceKey()
        val sound = startEngineSound(key, clip, looping = false, level.priority, gain) ?: return
        weaponSounds.started(key, cue)
        EngineSound(
            sound, cue.position, level.volume, EngineSoundKind.WEAPON, clip, level.minDistance, level.maxDistance,
        ).also {
            engineSounds[key] = it
            applyEngineSound(key, it, gain)
        }
        sound.source.setPitch(1f + config.pitchVariation * (2f * Random.nextFloat() - 1f))
        sound.source.play()
    }

    private fun releaseWeapons() {
        weaponSounds.voices.toList().forEach(::releaseEngineSound)
        weaponSounds.clear()
    }

    private fun updateSwim(running: Boolean) {
        val config = swimAudio
        if (!running || !config.enabled) {
            if (pendingSwim.isNotEmpty() || swimBreaths.isNotEmpty() || engineSounds.values.any { it.kind.swim }) releaseSwim()
            return
        }
        while (true) {
            when (val event = pendingSwim.poll() ?: break) {
                is SwimEvent.Stroke -> playSwimOneShot(event.position, config.strokeClips, config.strokeVolume,
                    config.strokeMinDistance, config.strokeMaxDistance, config.strokePriority)
                is SwimEvent.Breath -> {
                    swimBodies[event.body.uId] = event.body
                    swimBreaths.getOrPut(event.body.uId) { SwimBreath() }.breathChanged(event.fraction, event.warning)
                }
                is SwimEvent.Surfaced -> {
                    val gasp = swimBreaths[event.body.uId]?.surfaced() == true
                    val position = event.body.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
                    if (gasp && position != null) playSwimOneShot(position, config.gaspClips, config.gaspVolume,
                        config.breathMinDistance, config.breathMaxDistance, config.gaspPriority)
                }
            }
        }
        updateHeartbeats(config)
        updateUnderwaterAmbience(config)
    }

    private fun playSwimOneShot(position: Vector3f, clips: List<String>, volume: Float, minDistance: Float, maxDistance: Float, priority: Int) {
        if (clips.isEmpty()) return
        val clip = swimPicker.pick(clips.hashCode(), "", clips)
        val key = takeSurfaceKey()
        val gain = splashGain(position, volume, minDistance, maxDistance)
        val sound = startEngineSound(key, clip, looping = false, priority, gain) ?: return
        EngineSound(sound, position, volume, EngineSoundKind.SWIM, clip, minDistance, maxDistance).also {
            engineSounds[key] = it
            applyEngineSound(key, it, gain)
        }
        sound.source.play()
    }

    private fun updateHeartbeats(config: SwimAudioConfig) {
        val gone = swimBodies.filterValues { it.parent == null && it !is Scene }.keys
        gone.forEach { swimBodies.remove(it); swimBreaths.remove(it) }
        for ((id, breath) in swimBreaths) {
            val position = swimBodies[id]?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
            val held = heartbeats[id]
            if (!breath.heartbeat || position == null || config.heartbeatClip.isBlank()) {
                held?.let { releaseEngineSound(it); heartbeats.remove(id) }
                continue
            }
            val gain = splashGain(position, config.heartbeatVolume, config.breathMinDistance, config.breathMaxDistance)
            val existing = held?.let { engineSounds[it] }
            if (held == null || existing == null) {
                val key = takeSurfaceKey()
                val sound = startEngineSound(key, config.heartbeatClip, looping = true, config.heartbeatPriority, gain) ?: continue
                EngineSound(
                    sound, position, config.heartbeatVolume, EngineSoundKind.SWIM_LOOP, config.heartbeatClip,
                    config.breathMinDistance, config.breathMaxDistance,
                ).also { engineSounds[key] = it; heartbeats[id] = key; applyEngineSound(key, it, gain) }
                sound.source.play()
            } else {
                existing.position.set(position)
                applyEngineSound(held, existing, gain)
            }
        }
        heartbeats.keys.filter { it !in swimBreaths }.forEach { id -> heartbeats.remove(id)?.let { releaseEngineSound(it) } }
    }

    /** As loud as the underwater filter has faded in; released once it has faded out. */
    private fun updateUnderwaterAmbience(config: SwimAudioConfig) {
        val mixer = audioEngine.mixer
        val amount = if (mixer.underwaterEnabled) mixer.underwater else if (listenerUnderwater) 1f else 0f
        var existing = engineSounds[underwaterAmbienceKey]
        if (existing != null && (amount <= 0f || existing.clip != config.underwaterAmbienceClip)) {
            releaseEngineSound(underwaterAmbienceKey)
            existing = null
        }
        if (amount <= 0f || config.underwaterAmbienceClip.isBlank()) return
        val gain = mixer.sourceGain(BusId.SFX, config.underwaterAmbienceVolume * amount)
        if (existing == null) {
            val key = takeSurfaceKey().also { underwaterAmbienceKey = it }
            val sound = startEngineSound(key, config.underwaterAmbienceClip, looping = true, config.underwaterAmbiencePriority, gain) ?: return
            existing = EngineSound(
                sound, Vector3f(listenerPos), config.underwaterAmbienceVolume, EngineSoundKind.SWIM_LOOP,
                config.underwaterAmbienceClip, 0f, 0f,
            ).also { engineSounds[key] = it }
            sound.source.play()
        }
        existing.position.set(listenerPos)
        applyEngineSound(underwaterAmbienceKey, existing, gain)
    }

    private fun releaseSwim() {
        engineSounds.filterValues { it.kind.swim }.keys.forEach { releaseEngineSound(it) }
        pendingSwim.clear()
        swimBreaths.clear()
        swimBodies.clear()
        heartbeats.clear()
    }

    private fun releaseDestruction() {
        engineSounds.filterValues { it.kind == EngineSoundKind.DESTRUCTION }.keys.forEach { releaseEngineSound(it) }
        pendingDestruction.clear()
        crackCooldown.clear()
    }

    private fun releaseSurfaces() {
        engineSounds.filterValues { it.kind.surface }.keys.forEach { releaseEngineSound(it) }
        surfaceBodies.clear()
        vehicleTyres.clear()
        pendingSurfaceHits.clear()
        pendingContacts.clear()
    }

    private fun releaseEngineSound(key: Int) {
        engineSounds.remove(key)?.let {
            audioEngine.effects.release(it.playback.source.sourceId)
            it.playback.close()
        }
        heldEngine.remove(key)
        weaponSounds.ended(key)
        audioEngine.voices.release(key)
    }

    /** Surface sounds keep playing. */
    private fun releaseWater() {
        engineSounds.filterValues { it.kind.water }.keys.forEach { releaseEngineSound(it) }
        pendingSplashes.clear()
        splashCooldown.clear()
    }

    private fun releaseEngineSounds() {
        engineSounds.keys.toList().forEach { releaseEngineSound(it) }
        heldEngine.clear()
        pendingSplashes.clear()
        splashCooldown.clear()
        releaseSurfaces()
        releaseVehicleEngines()
        releaseDestruction()
        releaseWeapons()
        releaseSwim()
    }

    override fun destroy() {
        isInitialized = false
        releaseEngineSounds()
        kept.close()
        playbacks.values.forEach { it.close() }
        playbacks.clear()
        audioEngine.voices.clear()
    }
}

private const val SPLASH_PICKER_OWNER = -1

private const val PAUSE_FADE_SECONDS = 0.25f

/** A scene load can make one frame last seconds; fades must not jump over it. */
private const val MAX_FADE_STEP = 0.1f

/** Stream buffers queued ahead for a scene load, about 11 s of 48 kHz stereo and 2 MB. */
private const val SCENE_LOAD_BUFFERS = 28

/** A replay time this far from where playback should be is a seek: the replay voices restart at their offsets. */
private const val REPLAY_JUMP_SECONDS = 0.1

/**
 * Negative voice keys of engine sounds, never colliding: ambiences are multiples of -4, splashes odd, surface and
 * destruction sounds -2 modulo 4 ([nextSurfaceKey]); entities use their (positive) ids.
 */
private fun ambienceKey(waterId: Int) = -4 * (waterId + 1)
