package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.ik.CarryArm
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.RootDelta
import com.pafoid.skate.engine.animation.RootMotion
import com.pafoid.skate.engine.animation.RootMotionSettings
import com.pafoid.skate.engine.animation.RootTrack
import com.pafoid.skate.engine.animation.MotionWarp
import com.pafoid.skate.engine.animation.WarpLimits
import com.pafoid.skate.engine.animation.WarpPoint
import com.pafoid.skate.engine.animation.WarpRun
import com.pafoid.skate.engine.animation.WarpWindow
import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import com.pafoid.skate.engine.animation.graph.AnimParameters
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.ik.IkRig
import com.pafoid.skate.engine.animation.procedural.HumanoidPoseBuilder
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.BoneMask
import com.pafoid.skate.engine.animation.graph.ClipMotion
import com.pafoid.skate.engine.animation.graph.Pose
import com.pafoid.skate.engine.animation.graph.FittedMotion
import com.pafoid.skate.engine.animation.graph.Motion
import com.pafoid.skate.engine.animation.graph.RestMotion
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loaders.BoneNameMapper
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.SkeletonMath
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import java.io.File
import java.util.IdentityHashMap

@Serializable
data class Animator(
    val animations: MutableList<Animation> = mutableListOf(),
    @Transient var currentAnimation: Animation? = null,
    @Transient var previousAnimation: Animation? = null,
    @Transient
    var currentTime: Float = 0f,
    /**
     * Whether the selected clip plays. Saved on purpose: it is the authored "plays on load" flag of objects
     * such as the default animated characters; the inspector shows it read-only.
     */
    var isPlaying: Boolean = false,
    @Transient
    var blendTime: Float = 0f,
    @Transient
    var blendDuration: Float = 0.2f,
    @Transient
    var previousTime: Float = 0f
) : Component() {

    /** Optional state machine; when set, it drives the pose instead of the single-clip playback. */
    @Transient
    var stateMachine: AnimationStateMachine? = null

    /** Path to an [AnimationControllerAsset] JSON file. Saved with the scene; the state machine is rebuilt from it on load. */
    var controllerPath: String? = null

    /** Bones the controller drives; the rest keep the base pose (see [AnimatorMaskDef]). Saved with the scene. */
    var mask: AnimatorMaskDef = AnimatorMaskDef()

    /** How often this object animates by camera distance and visibility. Saved with the scene. */
    var lod: AnimationLodSettings = AnimationLodSettings()

    /**
     * Root motion (ANI-45). Off by default, so clips play as authored. When on, the root bone's movement on the chosen
     * axes leaves the pose (the character plays in place) and waits in [consumeRootMotion] for gameplay to move the
     * object. Saved with the scene. Traversal turns it on only while a move plays (ANI-33 §9 Q2).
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

    /** [rootMotion]'s root bone on [skeleton] (cached): the named bone, else the humanoid hips; null when not found. */
    fun rootBone(skeleton: Skeleton): RootBone? {
        rootCache?.let { (name, sk, bone) -> if (name == rootMotion.rootBone && sk === skeleton) return bone }
        rootTracks.clear()
        return RootBone.resolve(skeleton, rootMotion.rootBone).also { rootCache = Triple(rootMotion.rootBone, skeleton, it) }
    }

    /**
     * The root movement gathered since the last call, into [out], and starts a new one. Translation is in model units
     * in the frame the object faced when the movement started; yaw is radians about +Y (`rotateY(yaw)`). Zero while
     * [rootMotion] is off.
     */
    fun consumeRootMotion(out: RootDelta = RootDelta()): RootDelta {
        out.set(pendingRoot)
        pendingRoot.clear()
        return out
    }

    /** Adds the movement of the next span (from the animation system). */
    fun addRootMotion(delta: RootDelta) {
        pendingRoot.append(delta)
    }

    /** The selected clip's root movement from [from] to [to] seconds (the clip loops), into [out]. */
    fun clipRootMotion(clip: Animation, root: RootBone, from: Float, to: Float, out: RootDelta): RootDelta {
        val track = rootTracks.getOrPut(clip) { RootTrack.of(clip, root.name) } ?: return out.clear()
        return RootMotion.extract(track, root, rootMotion, from, to, loop = true, out)
    }

    // ---- motion warping (ANI-47) ------------------------------------------------------------------------------

    @Transient
    private val warpTargets = HashMap<String, WarpPoint>()

    @Transient
    private val warpRuns = HashMap<Pair<String, Int>, WarpRun>()

    @Transient
    private var warpSource: Any? = null

    /** How far a warp may bend a clip (not saved). */
    @Transient
    var warpLimits: WarpLimits = WarpLimits()

    /** True when the last warp that started could not reach its target within [warpLimits] (it went as far as allowed). */
    @Transient
    var lastWarpClamped: Boolean = false
        private set

    /** Windows that landed on their target since the object loaded (a scene `WarpTarget` is used once per window). */
    @Transient
    val landedWarps: MutableSet<String> = HashSet()

    /**
     * Where the window [name] of the playing clip must land: the object at world [position], facing [yaw] radians about
     * +Y, when the window ends. Needs [rootMotion] on. The target is used up when its window lands; a window that starts
     * without one plays as authored.
     */
    fun setWarpTarget(name: String, position: Vector3f, yaw: Float = 0f) {
        warpTargets[name] = WarpPoint(0f, Vector3f(position), yaw)
    }

    fun clearWarpTarget(name: String) { warpTargets.remove(name) }
    fun clearWarpTargets() { warpTargets.clear(); warpRuns.clear() }
    fun warpTarget(name: String): WarpPoint? = warpTargets[name]

    /** Whether a warp is bending the root motion now. */
    val isWarping: Boolean get() = warpRuns.isNotEmpty()

    /**
     * Root motion of a clip [source] with [windows] over [from]..[to] (clip seconds, unrolled when [loop]; [duration]
     * is one cycle), bent by the warp targets, into [out]. [authored] gives the clip's own movement between two times.
     * The object is at world [objectPosition], facing [objectYaw] radians, scaled by [objectScale] at [from]. Null when
     * no warp acts on the span: the caller keeps its own movement.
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
                // The object where it stands at the cursor: its pose at [from] plus the movement so far.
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
                // A window bends only what root motion takes out of the pose.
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

    /**
     * Root movement of single-clip playback over the last step: the selected clip from [currentTime] − [dt], blended
     * with the previous clip by [blendAlpha] while a [play] crossfade runs. Added to the pending movement.
     */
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

    /** The resolved [mask] for [skeleton] (cached), or null when the controller drives every bone. */
    fun boneMask(skeleton: Skeleton): BoneMask? {
        maskCache?.let { (def, sk, m) -> if (def == mask && sk === skeleton) return m }
        return mask.build(skeleton).also { maskCache = Triple(mask, skeleton, it) }
    }

    /**
     * Base pose under a partial mask: the selected clip advanced by [dt] while [isPlaying], else the bind pose.
     * Pure apart from advancing [currentTime].
     */
    fun evaluateBasePose(skeleton: Skeleton, dt: Float, out: Pose) {
        val clip = currentAnimation
        if (clip != null && isPlaying) {
            currentTime += dt
            clip.update(currentTime, skeleton)
            for (bone in skeleton.getAllBones()) if (bone.index < out.boneCount) out.setBone(bone.index, bone.localTransform)
        } else {
            for (bone in skeleton.getAllBones()) if (bone.index < out.boneCount) out.setBone(bone.index, bone.bindLocalTransform)
        }
    }

    /**
     * Inspector Play while the game is not running: the AnimationSystem animates this Animator in the scene
     * view (its controller, else the selected clip). Not saved.
     */
    @Transient
    var editPreview: Boolean = false

    /**
     * A clip the inspector plays in place of the controller. While set it drives the pose; the controller
     * is not advanced, so what gameplay writes meanwhile (parameters, `play(state)` requests) only waits in it, and
     * it takes over again when this is cleared (inspector Stop or Reset). Not saved.
     */
    @Transient
    var inspectorClip: Animation? = null

    /** Playback time of [inspectorClip], in seconds. */
    @Transient
    var inspectorTime: Float = 0f

    /** Inspector Pause while the game runs: the controller holds its pose. Not saved. */
    @Transient
    var controllerPaused: Boolean = false

    /**
     * Animation's IK weight for [chain] (multiplied into the chain's `IkSetup` weight): what [applyPose] shows decides,
     * the inspector's clip's IK curve at [inspectorTime], else the controller's ([AnimationStateMachine.ikWeight]: state
     * weight times its clip's curve), else the selected clip's curve at [currentTime]. 1 when nothing has a say (ANI-32).
     */
    fun ikWeight(chain: String): Float {
        inspectorClip?.let { return it.ikWeight(chain, inspectorTime) ?: 1f }
        stateMachine?.let { return it.ikWeight(chain) }
        return currentAnimation?.ikWeight(chain, currentTime) ?: 1f
    }

    /**
     * Writes the current pose into [skeleton] and rebuilds its skin matrices, so the view updates at once (scrub,
     * reset): the inspector's clip ([inspectorClip]), else the controller's pose, else the selected clip at [currentTime], else the bind pose.
     */
    fun applyPose(skeleton: SkeletonComponent) {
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

    /** Parameters of the active state machine (gameplay writes floats/bools/triggers here), or null without a controller. */
    val parameters: AnimParameters?
        get() = stateMachine?.parameters

    /** Foot/hand/look-at IK applied after the pose is evaluated. */
    @Transient
    val ik: IkRig = IkRig()

    /**
     * Clips loaded from the controller's own `clips` list. Not saved with the scene: the controller
     * file lists them and [resolveController] reloads them.
     */
    @Transient
    var controllerClips: List<Animation> = emptyList()
        private set

    /** Loads a clip by asset path; remembered by [resolveAnimationsFromPaths] for the controller's own clips. */
    @Transient
    private var clipLoader: ((String) -> Animation?)? = null

    /** How much the carry arm ([CarryArm], ANI-54) holds a carried mount now, 0..1; faded by `AnimationSystem`. */
    @Transient
    var carryWeight: Float = 0f

    /** The arm holding the carried mount (kept while [carryWeight] fades out). */
    @Transient
    var carrySide: CarrySide = CarrySide.RIGHT

    /** The bool parameter set by the last [play] while a controller is active. */
    @Transient
    var requestedState: String? = null
        private set

    /**
     * Builds a runtime state machine from [asset], resolving motions by name from [animations] (clips),
     * [extraMotions] and the asset's procedural [AnimationControllerAsset.poses] (a real clip with the same name wins).
     */
    fun useController(
        asset: AnimationControllerAsset,
        skeleton: Skeleton,
        extraMotions: Map<String, Motion> = emptyMap(),
    ): AnimationStateMachine {
        // Clips the controller brings come first so a clip of the same name on the Animator wins.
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
        return AnimationStateMachine(asset, motions, skeleton.boneCount, layerMasks = layerMasks).also { stateMachine = it }
    }

    /**
     * Loads [controllerPath] and builds the state machine from the clips in [animations]. Problems are logged and
     * leave no state machine (so the legacy single-clip playback still works). Returns true when a controller is active.
     * [read] loads project-relative or packed controllers (`AssetsManager.readText`); the file system and
     * bundled resources are tried after it. [loadClip] loads the clip files the controller lists; by
     * default the loader of the last [resolveAnimationsFromPaths].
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
            // No clip loader yet (an object built before its scene opens): the listed clips, named after their files,
            // play the rest pose until the scene's resolve loads them (ANI-53). A clip the loader cannot find still fails.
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

    /**
     * A project file at [path], else a bundled classpath resource. An `engine:` reference
     * (`engine:Animations/skater.controller.json`) reads the engine's own file; its project override is read through
     * the `read` of [resolveController] (the scene's asset paths).
     */
    private fun readController(path: String): String? {
        if (EngineDefaults.isReference(path)) return engineDefaults.resolve(path)?.takeIf { it.isFile }?.readText()
        val file = File(path)
        if (file.isFile) return file.readText()
        return Animator::class.java.classLoader.getResourceAsStream(path.replace('\\', '/').trimStart('/'))
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    /** Points this animator at a controller file and builds it now. */
    fun loadController(path: String, logger: LoggerService): Boolean {
        controllerPath = path
        return resolveController(logger)
    }

    /** Drops the controller; single-clip playback takes over again. */
    fun clearController() {
        controllerPath = null
        stateMachine = null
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

    /**
     * Rebuilds the animations list from serialized file paths, read from disk or from the exported game's pack.
     * Called by SceneSerializer after scene deserialization.
     */
    fun resolveAnimationsFromPaths(assetsManager: AssetsManager, logger: LoggerService) {
        clipLoader = { assetsManager.loadAnimationSync(it) }
        val animationPaths = animations.map { it.path }
        animations.clear()
        currentAnimation = null

        for (path in animationPaths) {
            // AssetPaths.localPath covers every form: absolute (editor), project-relative and packed clips of
            // an exported game (extracted from the pack). A clip found nowhere is dropped with a warning.
            if (!File(path).isFile && !File(assetsManager.paths.localPath(path)).isFile) {
                logger.log("Animation clip not found, dropped: $path", LogLevel.WARN)
                continue
            }
            try {
                animations.add(assetsManager.loadAnimationSync(path))
            } catch (e: Exception) {
                logger.log("Failed to load animation from path: $path - ${e.message}", LogLevel.ERROR)
            }
        }

        if (animations.isNotEmpty()) {
            currentAnimation = animations.first()
        }
    }

    /**
     * Starts playing a new animation with an optional [blend] time for smooth transitions.
     *
     * @param animation The animation to play.
     * @param blend Transition duration in seconds.
     */
    fun play(animation: Animation, blend: Float = 0.2f) {
        if (currentAnimation == animation) return

        previousAnimation = currentAnimation
        previousTime = currentTime
        blendTime = blend
        blendDuration = blend

        currentAnimation = animation
        currentTime = 0f
        isPlaying = true
    }

    /**
     * Plays the clip whose name contains [name]. With a controller active, [name] is a request instead: its bool
     * parameter is set (and the previous request's cleared) so the controller's transitions decide how to get there.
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

    override fun update(dt: Float) {

    }

    fun validateSkeletonCompatibility(skeleton: Skeleton?, animation: Animation): Boolean {
        skeleton ?: return false
        // Check if all animation channels target bones that exist in the skeleton
        val missingBones = mutableListOf<String>()
        for (channel in animation.channels) {
            val boneName = BoneNameMapper.map(channel.targetNodeName)
            val bone = skeleton.getBoneByName(boneName)
            if (bone == null) {
                missingBones.add(boneName)
            }
        }

        if (missingBones.isNotEmpty()) {
            // Check if the missing bones are critical or just extra detail bones
            val criticalBones = missingBones.filter { isCriticalBone(it) }

            if (criticalBones.isNotEmpty()) {
                return false
            }
        }

        // Check if the skeleton has significantly more bones than the animation targets
        //val skeletonBoneNames = skeleton.getAllBones().map { it.name }.toSet()
        //val animationBoneNames = animation.channels.map { BoneNameMapper.map(it.targetNodeName) }.toSet()
        //val extraSkeletonBones = skeletonBoneNames - animationBoneNames

        // Only warn if there are many extra bones (indicating a major topology mismatch)
        //if (extraSkeletonBones.size > skeletonBoneNames.size * 0.5) { // More than 50% of bones unused
        //Skeleton has many bones not targeted by animation. This may indicate a topology mismatch.
        //}

        return true
    }

    private fun isCriticalBone(boneName: String): Boolean {
        // Define critical bones that are essential for basic animation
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
        /** Seconds the carry arm takes to reach or leave the grip. */
        const val CARRY_FADE_SECONDS = 0.25f
    }
}

/** Resolves `engine:` controller references outside a project. */
private val engineDefaults by lazy { EngineDefaultResolver() }
