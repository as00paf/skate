package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.ClipMark
import com.pafoid.skate.engine.animation.Knee
import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.PoseFade
import com.pafoid.skate.engine.animation.RootAxes
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.WarpRun
import com.pafoid.skate.engine.animation.WarpWindow
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.BoneMask
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.FittedMotion
import com.pafoid.skate.engine.animation.graph.Motion
import com.pafoid.skate.engine.animation.graph.MountPose
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.graph.PoseMirror
import com.pafoid.skate.engine.animation.graph.PoseTurn
import com.pafoid.skate.engine.animation.graph.RestMotion
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.animation.hold.WeaponHold
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.ik.IkRig
import com.pafoid.skate.engine.animation.procedural.HumanoidPoseBuilder
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.BoneMirrorUtil
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.BoneNameMapper
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.io.File
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

@Serializable
data class Animator(
    val animations: MutableList<Animation> = mutableListOf(),
    @Transient var currentAnimation: Animation? = null,
    @Transient var previousAnimation: Animation? = null,
    @Transient
    var currentTime: Float = 0f,
    /** Saved on purpose: the authored "plays on load" flag of the default animated characters. */
    var isPlaying: Boolean = false,
    @Transient
    var blendTime: Float = 0f,
    @Transient
    var blendDuration: Float = 0.2f,
    @Transient
    var previousTime: Float = 0f
) : Component() {

    @Transient
    var stateMachine: AnimationStateMachine? = null

    /** False until the running game shows this Animator's first pose; what comes before it is never faded from. */
    @Transient
    var started: Boolean = false
        private set

    /** True during the update that shows the first pose: IK and a carried board do not fade in then. */
    @Transient
    var starting: Boolean = false
        private set

    /** Gameplay follows the clip: it is updated every frame, also far away and off screen. */
    @Transient
    var everyFrame: Boolean = false

    /** False in a frame in which the level of detail left the pose as it was. */
    @Transient
    internal var posed: Boolean = false

    /** Called by `AnimationSystem` before each update of the running game, skipped or not. */
    fun beginUpdate() {
        posed = false
        starting = !started
        if (!starting) return
        started = true
        blendTime = 0f
        previousAnimation = null
        fade?.forget()
    }

    /** Null until a clip played without a controller is shown. */
    @Transient
    private var fade: PoseFade? = null

    /** Rate of the single clip played without a controller. */
    @Transient
    var playbackSpeed: Float = 1f

    /** Seconds into [currentAnimation], set by gameplay that times the clip; NaN lets it play on. */
    @Transient
    var clipTime: Float = Float.NaN

    /** The part of [currentAnimation]'s root movement the body makes itself; the pose leaves it out. */
    @Transient
    var bodyMoves: RootAxes = RootAxes.NONE

    /** [currentAnimation] is shown with left and right swapped, until the next clip. Without a controller only. */
    @Transient
    internal var mirrored: Boolean = false

    @Transient
    private var mirror: PoseMirror? = null

    @Transient
    private var previousHeld: Boolean = false

    /** Advances the single clip and the one it fades from, which stays on its last frame if gameplay timed it. */
    fun advanceClips(dt: Float) {
        if (clipTime.isNaN()) currentTime += dt * playbackSpeed else currentTime = clipTime
        if (blendTime > 0f && previousAnimation != null && !previousHeld) previousTime += dt
        blendTime = maxOf(0f, blendTime - dt)
        turnWait -= dt
        if (turnWait <= 0f) turnToCome = 0f
    }

    /** Fixes where the timed clip stands off the body, which is drawn at [world] this frame. */
    fun placePose(world: Matrix4f) {
        seeTurn(MotionMath.yawOfRotation(world.getUnnormalizedRotation(Quaternionf()).normalize()))
        val faced = if (turnToCome == 0f) world else Matrix4f(world).rotateY(turnToCome)
        bodyMoves = bodyMoves.drawnAt(faced)
        stateMachine?.bodyMoves?.replaceAll { _, moves -> moves.drawnAt(faced) }
    }

    /**
     * Gameplay turned the body by [yaw] radians at once, because a clip that turned the character in the hips makes way
     * for one that does not. Call it in the frame the next clip is asked for. He does not turn on screen: until the
     * turn is drawn the next clip shows it, and its fade goes on through it. Does nothing while a controller
     * plays: its `turnAround` follows the body by itself.
     */
    fun bodyTurned(yaw: Float) {
        if (stateMachine != null) return
        turnToCome = MotionMath.wrapAngle(turnToCome + yaw)
        turnWait = TURN_WAIT_SECONDS
    }

    /** Radians of [bodyTurned] the body is not drawn with yet. */
    @Transient
    private var turnToCome = 0f

    /** Seconds until a turn that was never drawn is forgotten. */
    @Transient
    private var turnWait = 0f

    @Transient
    private var drawnYaw = Float.NaN

    private fun seeTurn(yaw: Float) {
        val turned = MotionMath.wrapAngle(yaw - drawnYaw)
        drawnYaw = yaw
        if (turned.isNaN() || turned == 0f) return
        stateMachine?.bodyTurned(turned)
        if (turnToCome == 0f) return
        val root = gameObject?.getComponent<SkeletonComponent>()?.let { rootBone(it.pose.skeleton) }
        root?.let { fade?.bodyTurned(it, turned) }
        turnToCome = MotionMath.wrapAngle(turnToCome - turned).takeIf { abs(it) > TURN_DRAWN } ?: 0f
    }

    /** The clip's own pose, without what the body does while it plays. */
    fun poseCurrent(skeleton: Skeleton) {
        val clip = currentAnimation ?: return
        clip.update(currentTime, skeleton)
        if (mirrored) {
            val swaps = mirror?.takeIf { it.isOf(skeleton) } ?: PoseMirror(skeleton).also { mirror = it }
            swaps.applyToBones()
        }
        val root = if (bodyMoves.any || turnToCome != 0f) rootBone(skeleton) else null
        val bone = root?.let { skeleton.bones.getOrNull(it.index) } ?: return
        RootMotion.pin(bone.localTransform, root, bodyMoves)
        if (turnToCome != 0f) bone.localTransform.mulLocal(root.turnedBy(turnToCome))
    }

    /** [pose] holds the clip's own bones; during a fade, gets what to show instead. IK comes after. */
    fun fadeClip(pose: Array<Matrix4f>, dt: Float) {
        val clip = currentAnimation ?: return
        val fading = fade?.takeIf { it.boneCount == pose.size } ?: PoseFade(pose.size).also { fade = it }
        fading.show(pose, clip, dt, blendTime)
    }

    /** He steps into [currentAnimation]: no knee bends backward in its fade. Before the fade is first shown. */
    internal fun keepKnees(skeleton: Skeleton) {
        fade?.knees = Knee.of(skeleton)
    }

    /** See [PoseFade.movement]. */
    internal val movement: PoseFade.Movement? get() = fade?.movement

    /** The clip is paused and its pose stays. */
    fun holdPose() {
        fade?.hold()
    }

    /** Saved with the scene; the state machine is rebuilt from it on load. */
    var controllerPath: String? = null

    /** Bones the controller drives; the rest keep the base pose. */
    var mask: AnimatorMaskDef = AnimatorMaskDef()

    var lod: AnimationLodSettings = AnimationLodSettings()

    /**
     * Off by default, so clips play as authored. When on, the root bone's movement leaves the pose and waits in
     * [consumeRootMotion] for gameplay to move the object.
     */
    var rootMotion: RootMotionSettings = RootMotionSettings()

    @Transient
    private val pendingRoot = RootDelta()

    @Transient
    private var rootCache: Triple<String, Skeleton, RootBone?>? = null

    @Transient
    private val rootTracks = IdentityHashMap<Animation, RootTrack?>()

    @Transient
    private val rootPart = RootDelta()

    /** Cached; falls back to the humanoid hips. */
    fun rootBone(skeleton: Skeleton): RootBone? {
        rootCache?.let { (name, sk, bone) -> if (name == rootMotion.rootBone && sk === skeleton) return bone }
        rootTracks.clear()
        return RootBone.resolve(skeleton, rootMotion.rootBone).also { rootCache = Triple(rootMotion.rootBone, skeleton, it) }
    }

    /**
     * Movement gathered since the last call; starts a new one. Translation is in model units in the frame the object
     * faced when the movement started; yaw is radians about +Y.
     */
    fun consumeRootMotion(out: RootDelta = RootDelta()): RootDelta {
        out.set(pendingRoot)
        pendingRoot.clear()
        return out
    }

    fun addRootMotion(delta: RootDelta) {
        pendingRoot.append(delta)
    }

    /** From [from] to [to] seconds; the clip loops. */
    fun clipRootMotion(clip: Animation, root: RootBone, from: Float, to: Float, out: RootDelta): RootDelta {
        val track = rootTracks.getOrPut(clip) { RootTrack.of(clip, root.name) } ?: return out.clear()
        return RootMotion.extract(track, root, rootMotion, from, to, loop = true, out)
    }

    @Transient
    private val warpTargets = HashMap<String, WarpPoint>()

    @Transient
    private val warpRuns = HashMap<Pair<String, Int>, WarpRun>()

    @Transient
    private var warpSource: Any? = null

    @Transient
    var warpLimits: WarpLimits = WarpLimits()

    /** True when the last warp could not reach its target within [warpLimits]. */
    @Transient
    var lastWarpClamped: Boolean = false
        private set

    /** A scene `WarpTarget` is used once per window. */
    @Transient
    val landedWarps: MutableSet<String> = HashSet()

    /**
     * The object must stand at world [position], facing [yaw] radians about +Y, when window [name] ends. Needs
     * [rootMotion] on. A window that starts without a target plays as authored.
     */
    fun setWarpTarget(name: String, position: Vector3f, yaw: Float = 0f) {
        warpTargets[name] = WarpPoint(0f, Vector3f(position), yaw)
    }

    fun clearWarpTarget(name: String) { warpTargets.remove(name) }
    fun clearWarpTargets() { warpTargets.clear(); warpRuns.clear() }
    fun warpTarget(name: String): WarpPoint? = warpTargets[name]

    val isWarping: Boolean get() = warpRuns.isNotEmpty()

    /**
     * Times are clip seconds, unrolled when [loop]. Null when no warp acts on the span: the caller keeps its own
     * movement.
     */
    fun warpedRootMotion(
        source: Any, windows: List<WarpWindow>, duration: Float, loop: Boolean, from: Float, to: Float,
        authored: (Float, Float, RootDelta) -> RootDelta,
        objectPosition: Vector3f, objectYaw: Float, objectScale: Vector3f, out: RootDelta,
    ): RootDelta? {
        if (source !== warpSource) { warpRuns.clear(); warpSource = source }
        if (windows.isEmpty() || duration <= 0f || to <= from) return null
        if (warpTargets.isEmpty() && warpRuns.isEmpty()) return null
        val k0 = if (loop) floor(from / duration).toInt() else 0
        val k1 = if (loop) floor(to / duration).toInt() else 0
        val instances = (k0..k1).flatMap { k -> windows.map { w -> Triple(w, k, k * duration) } }
            .filter { (w, _, o) -> o + w.end > from && o + w.start < to }
            .sortedBy { (w, _, o) -> o + w.start }
        if (instances.isEmpty()) return null
        out.clear()
        val part = RootDelta()
        var cursor = from
        var warped = false
        for ((w, k, offset) in instances) {
            val s = offset + w.start
            val e = offset + w.end
            if (cursor < s) { out.append(authored(cursor, minOf(s, to), part)); cursor = minOf(s, to) }
            if (cursor >= to || cursor >= e) continue
            val key = w.name to k
            val run = warpRuns[key] ?: warpTargets[w.name]?.let { target ->
                val c = cos(objectYaw)
                val sn = sin(objectYaw)
                val moved = Vector3f(out.translation).mul(objectScale)
                val pos = Vector3f(objectPosition).add(moved.x * c + moved.z * sn, moved.y, -moved.x * sn + moved.z * c)
                val yaw = objectYaw + out.yaw
                val d = Vector3f(target.position).sub(pos)
                val cy = cos(yaw)
                val sy = sin(yaw)
                val local = Vector3f(d.x * cy - d.z * sy, d.y, d.x * sy + d.z * cy).div(objectScale)
                val end = authored(cursor, e, RootDelta())
                val axes = w.copy(horizontal = w.horizontal && rootMotion.horizontal, vertical = w.vertical && rootMotion.vertical, yaw = w.yaw && rootMotion.yaw)
                val error = MotionWarp.error(axes, WarpPoint(cursor, Vector3f()), WarpPoint(e, Vector3f(end.translation), end.yaw),
                    WarpPoint(e, local, MotionWarp.wrap(target.yaw - yaw)), warpLimits)
                lastWarpClamped = error.clamped
                WarpRun(w, cursor, cursor, e, error, authored).also { warpRuns[key] = it }
            }
            val segEnd = minOf(e, to)
            if (run == null) { out.append(authored(cursor, segEnd, part)); cursor = segEnd; continue }
            out.append(run.step(cursor, segEnd, part))
            warped = true
            cursor = segEnd
            if (cursor >= e - 1e-6f) {
                warpRuns.remove(key)
                warpTargets.remove(w.name)
                landedWarps += w.name
            }
        }
        if (cursor < to) out.append(authored(cursor, to, part))
        return if (warped) out else null
    }

    /** Blended with the previous clip by [blendAlpha] while a [play] crossfade runs. */
    fun gatherClipRootMotion(root: RootBone, dt: Float, blendAlpha: Float, objectPosition: Vector3f = Vector3f(), objectYaw: Float = 0f, objectScale: Vector3f = Vector3f(1f)) {
        val clip = currentAnimation ?: return
        val warped = warpedRootMotion(clip, clip.warpWindows, clip.duration, true, currentTime - dt, currentTime,
            { a, b, o -> clipRootMotion(clip, root, a, b, o) }, objectPosition, objectYaw, objectScale, RootDelta())
        if (warped != null) { addRootMotion(warped); return }
        val total = RootDelta()
        total.addScaled(clipRootMotion(clip, root, currentTime - dt, currentTime, rootPart), blendAlpha)
        val prev = previousAnimation
        if (prev != null && blendAlpha < 1f) total.addScaled(clipRootMotion(prev, root, previousTime - dt, previousTime, rootPart), 1f - blendAlpha)
        addRootMotion(total)
    }

    @Transient
    private var maskCache: Triple<AnimatorMaskDef, Skeleton, BoneMask?>? = null

    /** Null when the controller drives every bone. */
    fun boneMask(skeleton: Skeleton): BoneMask? {
        maskCache?.let { (def, sk, m) -> if (def == mask && sk === skeleton) return m }
        return mask.build(skeleton).also { maskCache = Triple(mask, skeleton, it) }
    }

    /** Pure apart from advancing [currentTime]. */
    fun evaluateBasePose(skeleton: Skeleton, dt: Float, out: Pose) {
        val clip = currentAnimation
        if (clip != null && isPlaying) {
            currentTime += dt
            clip.update(currentTime, skeleton)
            out.setBones(skeleton)
        } else {
            out.setBones(skeleton, bind = true)
        }
    }

    /** Inspector Play outside play mode: the scene view animates this Animator. */
    @Transient
    var editPreview: Boolean = false

    /**
     * While set, the controller is not advanced: what gameplay writes meanwhile only waits in it, and it takes over
     * again when this is cleared.
     */
    @Transient
    var inspectorClip: Animation? = null

    @Transient
    var inspectorTime: Float = 0f

    @Transient
    var controllerPaused: Boolean = false

    /**
     * Multiplied into the chain's `IkSetup` weight. Whatever [applyPose] shows decides: the inspector clip, else the
     * controller, else the selected clip, faded in with its pose. 1 when nothing has a say.
     */
    fun ikWeight(chain: String): Float {
        inspectorClip?.let { return it.ikWeight(chain, inspectorTime) ?: 1f }
        stateMachine?.let { return it.ikWeight(chain) }
        val own = currentAnimation?.ikWeight(chainInClip(chain), currentTime) ?: 1f
        if (!started || blendTime <= 0f || blendDuration <= 0f) return own
        val from = fadedIkWeights[chain] ?: 1f
        return own + (from - own) * (blendTime / blendDuration).coerceIn(0f, 1f)
    }

    /** What [ikWeight] gave when the running fade started; a chain that is missing had 1. */
    @Transient
    private val fadedIkWeights = HashMap<String, Float>()

    private fun chainInClip(chain: String) = if (mirrored) BoneMirrorUtil.getMirroredBoneName(chain) else chain

    private fun keepIkWeights() {
        currentAnimation?.ikWeights?.keys?.forEach { fadedIkWeights.putIfAbsent(chainInClip(it), 1f) }
        fadedIkWeights.entries.forEach { it.setValue(ikWeight(it.key)) }
    }

    /** Rebuilds the skin matrices too, so the view updates at once (scrub, reset). */
    fun applyPose(skeleton: SkeletonComponent) {
        fade?.forget()
        val pose = skeleton.pose
        val machine = stateMachine
        val override = inspectorClip
        if (override != null) {
            override.update(inspectorTime, pose.skeleton)
            for (bone in pose.skeleton.getAllBones()) {
                if (bone.index in pose.localTransforms.indices) pose.localTransforms[bone.index].set(bone.localTransform)
            }
        } else if (machine != null) {
            for (i in 0 until minOf(machine.pose.boneCount, pose.localTransforms.size)) machine.pose.toMatrix(i, pose.localTransforms[i])
        } else {
            val clip = currentAnimation
            clip?.update(currentTime, pose.skeleton)
            for (bone in pose.skeleton.getAllBones()) {
                if (bone.index in pose.localTransforms.indices) {
                    pose.localTransforms[bone.index].set(if (clip != null) bone.localTransform else bone.bindLocalTransform)
                }
            }
        }
        SkeletonMath.buildSkinMatrices(pose, skeleton.matrixPalette)
        skeleton.markPaletteDirty()
    }

    val parameters: AnimParameters?
        get() = stateMachine?.parameters

    @Transient
    val ik: IkRig = IkRig()

    /** Not saved: the controller file lists them and [resolveController] reloads them. */
    @Transient
    var controllerClips: List<Animation> = emptyList()
        private set

    @Transient
    private var clipLoader: ((String) -> Animation?)? = null

    /** What the arms hold, written by `WeaponPoseSystem`; solved after the clips and before [ik]. */
    @Transient
    var weaponHold: WeaponHold? = null

    /** 0..1, faded by `AnimationSystem`. */
    @Transient
    var carryWeight: Float = 0f

    /** Kept while [carryWeight] fades out. */
    @Transient
    var carrySide: CarrySide = CarrySide.RIGHT

    @Transient
    var requestedState: String? = null
        private set

    /** Where the controller's clips have what this character rides. Returns how much they move it, 0..1. */
    fun mountPose(out: MountPose): Float = stateMachine?.mountPose(out) ?: 0f

    /** Of the clip that controller state [state] plays. */
    fun marksOf(state: String): List<ClipMark> = stateMachine?.marksOf(state).orEmpty()

    /** A real clip wins over a procedural pose of the same name. */
    fun useController(
        asset: AnimationControllerAsset,
        skeleton: Skeleton,
        extraMotions: Map<String, Motion> = emptyMap(),
    ): AnimationStateMachine {
        val clips = (controllerClips + animations).associate { clip ->
            val motion: Motion = ClipMotion.of(clip, skeleton)
            clip.name to (asset.clipFits[clip.name]?.let { FittedMotion.of(motion, it, skeleton) } ?: motion)
        } + extraMotions
        val missingPoses = asset.poses.filterKeys { it !in clips }
        val poses = if (missingPoses.isEmpty()) emptyMap() else HumanoidPoseBuilder(skeleton).let { builder ->
            missingPoses.mapValues { (name, def) -> def.build(name, builder) as Motion }
        }
        val sources = clips + poses
        val trees = asset.motions.mapValues { (_, def) -> def.build { sources[it] } }
        val motions = sources + trees + ("" to RestMotion.of(skeleton))
        requestedState = null
        val layerMasks = asset.layers.map { it.mask.build(skeleton) }
        val mirrors = asset.turnAround != null ||
            (asset.states + asset.layers.flatMap { it.states }).any { it.mirrorBy.isNotEmpty() }
        return AnimationStateMachine(asset, motions, skeleton.boneCount, layerMasks = layerMasks).also {
            if (mirrors) it.mirror = PoseMirror(skeleton)
            it.turnAround = asset.turnAround?.let { turn -> PoseTurn(skeleton, turn.bone) }
            stateMachine = it
        }
    }

    /**
     * Problems are logged and leave no state machine, so single-clip playback still works. The file system and
     * bundled resources are tried after [read].
     */
    fun resolveController(
        logger: LoggerService,
        skeleton: Skeleton? = gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton,
        read: (String) -> String? = { null },
        loadClip: ((String) -> Animation?)? = clipLoader,
    ): Boolean {
        val path = controllerPath ?: return false
        stateMachine = null
        skeleton ?: return false.also { logger.log("Controller '$path': no skeleton on this object", LogLevel.ERROR) }
        val text = read(path) ?: readController(path)
        if (text == null) {
            logger.log("Controller file not found: $path", LogLevel.ERROR)
            return false
        }
        return try {
            val asset = animationControllerFromJson(text)
            controllerClips = loadControllerClips(asset, path, logger, loadClip)
            val have = (animations + controllerClips).map { it.name }.toSet()
            val unloaded = if (loadClip != null) emptyList() else asset.clips.map { File(it).nameWithoutExtension }.filter { it !in have && it !in asset.poses }
            val problems = asset.issues(have + unloaded)
            if (problems.isNotEmpty()) {
                problems.forEach { logger.log("Controller '$path': $it", LogLevel.ERROR) }
                false
            } else {
                if (unloaded.isNotEmpty()) logger.log("Controller '$path': clips not loaded, their states play the rest pose: ${unloaded.joinToString()}", LogLevel.WARN)
                val rest = RestMotion.of(skeleton)
                useController(asset, skeleton, unloaded.associateWith { rest })
                true
            }
        } catch (e: Exception) {
            logger.log("Failed to load controller '$path': ${e.message}", LogLevel.ERROR)
            false
        }
    }

    private fun loadControllerClips(asset: AnimationControllerAsset, path: String, logger: LoggerService, loadClip: ((String) -> Animation?)?): List<Animation> {
        if (asset.clips.isEmpty()) return emptyList()
        if (loadClip == null) {
            logger.log("Controller '$path' lists clips but no clip loader is available", LogLevel.WARN)
            return emptyList()
        }
        val have = animations.map { it.name }.toSet()
        return asset.clips.mapNotNull { clipPath ->
            val clip = try { loadClip(clipPath) } catch (e: Exception) { null }
            if (clip == null) logger.log("Controller '$path': clip not found: $clipPath", LogLevel.ERROR)
            clip?.takeIf { it.name !in have }
        }
    }

    /** An `engine:` reference reads the engine's own file; its project override goes through [resolveController]'s `read`. */
    private fun readController(path: String): String? {
        if (EngineDefaults.isReference(path)) return engineDefaults.resolve(path)?.takeIf { it.isFile }?.readText()
        val file = File(path)
        if (file.isFile) return file.readText()
        return Animator::class.java.classLoader.getResourceAsStream(path.replace('\\', '/').trimStart('/'))
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** [loadClip] loads the clips the controller lists. */
    fun loadController(
        path: String,
        logger: LoggerService,
        loadClip: ((String) -> Animation?)? = clipLoader,
    ): Boolean {
        controllerPath = path
        return resolveController(logger, loadClip = loadClip)
    }

    fun clearController() {
        controllerPath = null
        stateMachine = null
        fade = null
        controllerClips = emptyList()
    }

    val normalizedTime: Float
        get() {
            val anim = currentAnimation ?: return 0f
            return (currentTime % anim.duration) / anim.duration
        }

    fun addAnimation(animation: Animation): Boolean {
        val skeleton = gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return false
        val isValid = validateSkeletonCompatibility(skeleton, animation)
        val alreadyHasAnimation = animations.any { it.name == animation.name }

        if (!isValid || alreadyHasAnimation) return false
        animations.add(animation)
        return true
    }

    /** The listed clips whose files cannot be read, at their place in the saved list. */
    @Transient
    private var unloadedClips: List<IndexedValue<Animation>> = emptyList()

    private fun allClips(): MutableList<Animation> = animations.toMutableList().also { all ->
        unloadedClips.forEach { (index, clip) -> all.add(index.coerceAtMost(all.size), clip) }
    }

    /** With the clips that could not be loaded, so saving does not lose them. */
    override fun savedForm(): Component {
        if (unloadedClips.isEmpty()) return this
        val saved = copy(animations = allClips())
        saved.controllerPath = controllerPath
        saved.mask = mask
        saved.lod = lod
        saved.rootMotion = rootMotion
        saved.enabled = enabled
        saved.name = name
        return saved
    }

    /** Called by SceneSerializer after deserialization. */
    fun resolveAnimationsFromPaths(assetsManager: AssetsManager, logger: LoggerService) {
        clipLoader = { assetsManager.loadAnimationSync(it) }
        val clips = allClips()
        val unloaded = ArrayList<IndexedValue<Animation>>()
        animations.clear()
        currentAnimation = null

        clips.forEachIndexed { index, clip ->
            val path = clip.path
            if (!File(path).isFile && !assetsManager.paths.isThere(assetsManager.paths.localPath(path))) {
                logger.log("Animation clip not found: $path", LogLevel.WARN)
                unloaded += IndexedValue(index, clip)
                return@forEachIndexed
            }
            try {
                animations.add(assetsManager.loadAnimationSync(path, clip.name))
            } catch (e: Exception) {
                logger.log("Failed to load animation from path: $path - ${e.message}", LogLevel.ERROR)
                unloaded += IndexedValue(index, clip)
            }
        }
        unloadedClips = unloaded

        if (animations.isNotEmpty()) {
            currentAnimation = animations.first()
        }
    }

    /** [blend] is the crossfade in seconds. */
    fun play(animation: Animation, blend: Float = 0.2f) {
        if (currentAnimation == animation) return

        keepIkWeights()
        previousAnimation = currentAnimation
        previousTime = currentTime
        previousHeld = !clipTime.isNaN()
        bodyMoves = RootAxes.NONE
        mirrored = false
        fade?.knees = emptyList()
        clipTime = Float.NaN
        blendTime = blend
        blendDuration = blend
        fade?.start()

        currentAnimation = animation
        currentTime = 0f
        isPlaying = true
    }

    /** The clip [play] shows for [name]; null without one, or when the controller blends several. */
    internal fun clipFor(name: String): Animation? {
        val machine = stateMachine ?: return animations.find { it.name.contains(name, ignoreCase = true) }
        val state = machine.controller.states.find { it.name == name }
        return (animations + controllerClips).find { it.name == state?.motion }
    }

    /** Plays [by] from now on where [clip] played, from the same share of it. */
    internal fun replaceClip(clip: Animation, by: Animation) {
        fun timed(seconds: Float) = if (clip.duration > 0f) seconds / clip.duration * by.duration else seconds
        animations.replaceAll { if (it === clip) by else it }
        controllerClips = controllerClips.map { if (it === clip) by else it }
        if (currentAnimation === clip) {
            currentAnimation = by
            currentTime = timed(currentTime)
        }
        if (previousAnimation === clip) {
            previousAnimation = by
            previousTime = timed(previousTime)
        }
        val skeleton = gameObject?.getComponent<SkeletonComponent>()?.pose?.skeleton ?: return
        stateMachine?.replaceMotion(by.name, ClipMotion.of(by, skeleton))
    }

    /**
     * With a controller active, [name] is a request instead: its bool parameter is set (and the previous one cleared)
     * so the controller's transitions decide how to get there.
     */
    fun play(name: String, blend: Float = 1f) {
        val machine = stateMachine
        if (machine != null) {
            requestedState?.let { machine.parameters.setBool(it, false) }
            machine.parameters.setBool(name, true)
            requestedState = name
            return
        }
        val anim = animations.find { it.name.contains(name, ignoreCase = true) } ?: return
        play(anim, blend)
    }

    fun validateSkeletonCompatibility(skeleton: Skeleton?, animation: Animation): Boolean {
        skeleton ?: return false
        return missingBones(skeleton, animation).none(::isCriticalBone)
    }

    /** The bones [animation] moves and [skeleton] lacks. Playing it leaves their tracks out. */
    fun missingBones(skeleton: Skeleton, animation: Animation): List<String> =
        animation.channels.map { BoneNameMapper.map(it.targetNodeName) }.distinct()
            .filter { skeleton.getBoneByName(it) == null }

    private fun isCriticalBone(boneName: String): Boolean {
        val criticalBonePatterns = listOf(
            "hip", "hips", "pelvis", "spine", "chest", "neck", "head",
            "leftupperarm", "rightupperarm", "leftlowerarm", "rightlowerarm",
            "lefthand", "righthand", "leftthigh", "rightthigh",
            "leftcalf", "rightcalf", "leftfoot", "rightfoot"
        )

        val lowerName = boneName.lowercase()
        return criticalBonePatterns.any { lowerName.contains(it) }
    }

    companion object {
        const val CARRY_FADE_SECONDS = 0.25f

        private const val TURN_WAIT_SECONDS = 0.25f

        /** Radians. */
        private const val TURN_DRAWN = 0.1f
    }
}

private val engineDefaults by lazy { EngineDefaultResolver() }
