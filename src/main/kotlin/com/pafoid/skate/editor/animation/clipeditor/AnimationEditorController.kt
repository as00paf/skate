package com.pafoid.skate.editor.animation.clipeditor

import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.animation.ClipEditCommand
import com.pafoid.skate.editor.commands.animation.CreateAnimationClipCommand
import com.pafoid.skate.editor.commands.animation.SaveAnimationClipCommand
import com.pafoid.skate.engine.animation.edit.ClipEditing
import com.pafoid.skate.engine.animation.edit.ClipEvaluator
import com.pafoid.skate.engine.animation.edit.ClipMirror
import com.pafoid.skate.engine.animation.edit.ClipRig
import com.pafoid.skate.engine.animation.edit.CopiedKeys
import com.pafoid.skate.engine.animation.edit.CurveEditing
import com.pafoid.skate.engine.animation.edit.CurveTangent
import com.pafoid.skate.engine.animation.edit.Filters
import com.pafoid.skate.engine.animation.edit.FootLock
import com.pafoid.skate.engine.animation.edit.HandleSide
import com.pafoid.skate.engine.animation.edit.IkCurveEditing
import com.pafoid.skate.engine.animation.edit.KeyEditing
import com.pafoid.skate.engine.animation.edit.KeyRef
import com.pafoid.skate.engine.animation.edit.LegChain
import com.pafoid.skate.engine.animation.edit.LoopSeam
import com.pafoid.skate.engine.animation.edit.Reduction
import com.pafoid.skate.engine.animation.edit.ReductionTolerance
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.edit.SkWarpWindow
import com.pafoid.skate.engine.animation.edit.WarpEditing
import com.pafoid.skate.engine.animation.edit.SkEvent
import com.pafoid.skate.engine.animation.edit.SkIkCurve
import com.pafoid.skate.engine.animation.edit.SkTrack
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import org.joml.Matrix4f
import org.joml.Vector3f
import java.io.File
import kotlin.math.abs

/** Smoothing filters of the cleanup tools. */
enum class SmoothFilter { GAUSSIAN, ONE_EURO }

/**
 * A number with as many digits as [lastFrame], all 8s: the frame indicator reserves the width of this number so it
 * keeps its position while the playhead moves (9 → 10 no longer shifts the toolbar; ANI-27).
 */
fun widestFrameNumber(lastFrame: Int): Int {
    val digits = lastFrame.coerceAtLeast(0).toString().length
    return "8".repeat(digits).toInt()
}

/**
 * State and actions of the Animation editor window (ANI-14, ANI-12 §2.1): one open `.skanim` clip, the playhead,
 * playback, key and event selection, the curve editor and the cleanup tools (ANI-15), and every edit as a
 * [ClipEditCommand] through [execute] (so Undo/Redo and the Command History see them). Drags preview live on the document and commit one command on release.
 * No ImGui here: the window is a thin view and this class is unit-tested.
 */
class AnimationEditorController(
    private val execute: (Command) -> Unit,
    private val rigFor: (TargetRig) -> Skeleton?,
    /** Reads an imported clip (FBX, glTF, ...) for "Edit a copy". */
    private val loadAnimationFile: (File) -> Animation = { error("Cannot read ${it.name}") },
) {
    /** Open documents by file, so reopening a clip keeps its undo history coherent. */
    private val documents = HashMap<String, ClipDocument>()

    var document: ClipDocument? = null; private set
    val clip: SkClip? get() = document?.clip

    /** Playhead in seconds. */
    var time = 0f; private set
    var playing = false; private set
    /** Playback speed multiplier (preview only, not saved). */
    var speed = 1f
        set(value) { field = value.coerceIn(0.05f, 4f) }
    /** Snap the playhead and key moves to the clip's frames. */
    var snap = true
    var rig = TargetRig.SKATER
        set(value) { if (field != value) { field = value; rigCache = null } }

    var selection: Set<KeyRef> = emptySet(); private set
    var selectedBones: Set<String> = emptySet(); private set
    var selectedEvent: Int? = null; private set
    /** Last problem, for the window (open/save errors). */
    var error: String? = null; private set

    private var clipboard: CopiedKeys? = null
    val canPaste: Boolean get() = clipboard?.keys?.isNotEmpty() == true

    // ---- open ------------------------------------------------------------------------------------------------

    /** Opens a `.skanim` clip. Any other animation file opens as an editable copy next to it ([editCopy]). */
    fun open(file: File): Boolean {
        error = null
        if (!SkAnimFormat.isSkAnim(file.path)) return editCopy(file)
        val key = file.absoluteFile.normalize().path
        val doc = documents[key] ?: try {
            ClipDocument(file.absoluteFile, SkAnimFormat.decode(file.readText())).also { documents[key] = it }
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            return false
        }
        show(doc)
        return true
    }

    /**
     * Imported clips stay read-only (ANI-12 §2.2): this writes a `.skanim` copy next to [source] and opens it.
     */
    fun editCopy(source: File): Boolean {
        val animation = try { loadAnimationFile(source) } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            return false
        }
        val base = animation.name.ifBlank { source.nameWithoutExtension }
        val target = CreateAnimationClipCommand.freeFile(source.absoluteFile.parentFile, base)
        val copy = SkAnimFormat.fromAnimation(animation).copy(name = target.nameWithoutExtension)
        execute(CreateAnimationClipCommand(copy, target))
        return target.isFile && open(target)
    }

    fun close() {
        document = null
        playing = false
        clearSelection()
    }

    private fun show(doc: ClipDocument) {
        if (document !== doc) {
            document = doc
            time = 0f
            playing = false
            clearSelection()
            range = null
            curveTrack = null
        }
    }

    // ---- playback --------------------------------------------------------------------------------------------

    fun seek(t: Float) {
        val c = clip ?: return
        val clamped = t.coerceIn(0f, c.duration)
        time = if (snap) ClipEditing.snap(clamped, c.fps).coerceIn(0f, c.duration) else clamped
    }

    /** Frame under the playhead and the clip's last frame, for the toolbar's frame indicator. */
    val currentFrame: Int get() = clip?.let { Math.round(time * it.fps) } ?: 0
    val lastFrame: Int get() = clip?.let { Math.round(it.duration * it.fps) } ?: 0

    fun stepFrames(frames: Int) {
        val c = clip ?: return
        playing = false
        val frame = Math.round(time * c.fps) + frames
        time = (frame / c.fps).coerceIn(0f, c.duration)
    }

    fun toStart() { playing = false; time = 0f }
    fun toEnd() { playing = false; time = clip?.duration ?: 0f }

    fun togglePlay() {
        val c = clip ?: return
        if (!playing && !c.loop && time >= c.duration) time = 0f
        playing = !playing
    }

    /** Advances playback by [dt] seconds of real time; looping clips wrap, others stop at the end. */
    fun tick(dt: Float) {
        val c = clip ?: return
        if (!playing) return
        time += dt * speed
        if (time >= c.duration) {
            if (c.loop) time %= c.duration else { time = c.duration; playing = false }
        }
    }

    // ---- selection -------------------------------------------------------------------------------------------

    fun clearSelection() { selection = emptySet(); selectedBones = emptySet(); selectedEvent = null; selectedWarp = null }

    fun selectKey(ref: KeyRef, additive: Boolean = false) {
        selection = if (additive) (if (ref in selection) selection - ref else selection + ref) else setOf(ref)
        selectedEvent = null; selectedWarp = null
    }

    /** Box selection over the given track rows between two times. */
    fun selectBox(tracks: Collection<Pair<String, AnimationPath>>, t0: Float, t1: Float, additive: Boolean = false) {
        val c = clip ?: return
        val hit = ClipEditing.keysIn(c, tracks, t0, t1)
        selection = if (additive) selection + hit else hit
        selectedEvent = null; selectedWarp = null
    }

    /** Selects [refs] (a box in the curve editor). */
    fun selectKeys(refs: Set<KeyRef>, additive: Boolean = false) {
        selection = if (additive) selection + refs else refs
        selectedEvent = null; selectedWarp = null
    }

    fun selectAllKeys() { clip?.let { selection = ClipEditing.refsOf(it).toSet() } }

    /** Selects a bone (track tree or a joint in the preview) and all its keys. */
    fun selectBone(bone: String, additive: Boolean = false) {
        val c = clip ?: return
        selectedBones = if (additive) (if (bone in selectedBones) selectedBones - bone else selectedBones + bone) else setOf(bone)
        val refs = c.tracks.filter { it.bone == bone }.flatMap { t -> t.keys.map { KeyRef(t.bone, t.path, it.time) } }
        selection = if (additive) selection + refs else refs.toSet()
        selectedEvent = null; selectedWarp = null
    }

    fun selectEvent(index: Int?) { selectedEvent = index; if (index != null) selectedWarp = null; if (index != null) selection = emptySet() }

    /** The selected key when exactly one is selected (the key inspector). */
    val singleKey: KeyRef? get() = selection.singleOrNull()?.takeIf { ref -> clip?.let { c -> ClipEditing.resolve(c, setOf(ref)).isNotEmpty() } == true }

    // ---- key edits -------------------------------------------------------------------------------------------

    /** "Key selected bones": keys the selected bones with the pose they have at the playhead. */
    fun keySelectedBones() {
        val c = clip ?: return
        if (selectedBones.isEmpty()) return
        val (next, keyed) = ClipEditing.keyBones(c, selectedBones, time)
        commit(c, next, "key_bones")
        selection = keyed
    }

    fun deleteSelectedKeys() {
        val c = clip ?: return
        if (selection.isEmpty()) return
        commit(c, ClipEditing.deleteKeys(c, selection), "delete_keys")
        selection = emptySet()
    }

    /** Sets the value of a key (rotations as a quaternion `[x, y, z, w]`, normalized here). */
    fun setKeyValue(ref: KeyRef, value: FloatArray) {
        val c = clip ?: return
        commit(c, ClipEditing.setKeyValue(c, ref, value), "set_key")
    }

    /** Moves the single selected key to [newTime] (the inspector's Time field). */
    fun setKeyTime(ref: KeyRef, newTime: Float) {
        val c = clip ?: return
        val (next, moved) = ClipEditing.moveKeys(c, setOf(ref), snapped(newTime) - ref.time)
        commit(c, next, "move_keys")
        selection = moved
    }

    /** Scales the selected keys' times by [factor] around the first selected key. */
    fun scaleSelection(factor: Float) {
        val c = clip ?: return
        if (selection.size < 2 || factor <= 0f) return
        val (next, scaled) = ClipEditing.scaleKeys(c, selection, selection.minOf { it.time }, factor)
        commit(c, next, "scale_keys")
        selection = scaled
    }

    fun copySelection() { clip?.let { clipboard = ClipEditing.copy(it, selection) } }

    fun cutSelection() { copySelection(); deleteSelectedKeys() }

    fun paste() {
        val c = clip ?: return
        val copied = clipboard ?: return
        val (next, pasted) = ClipEditing.paste(c, copied, time)
        commit(c, next, "paste_keys")
        selection = pasted
    }

    // ---- drags (one command per gesture) ----------------------------------------------------------------------

    private var dragBase: SkClip? = null
    private var dragSelection: Set<KeyRef> = emptySet()
    private var dragEvent: Int = -1
    val dragging: Boolean get() = dragBase != null

    fun beginKeyDrag() {
        val c = clip ?: return
        if (selection.isEmpty()) return
        dragBase = c; dragSelection = selection; dragEvent = -1; dragCurve = null; dragIk = null
    }

    /** Moves the dragged keys [dt] seconds from where the drag started. */
    fun dragKeys(dt: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        val step = if (snap) ClipEditing.snap(dt, base.fps) else dt
        val (next, moved) = ClipEditing.moveKeys(base, dragSelection, step)
        doc.replace(next)
        selection = moved
    }

    fun beginEventDrag(index: Int) {
        val c = clip ?: return
        if (index !in c.events.indices) return
        dragBase = c; dragEvent = index; selectedEvent = index; selection = emptySet(); dragCurve = null; dragIk = null; selectedWarp = null
    }

    fun dragEventTo(t: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        if (dragEvent < 0) return
        val name = base.events[dragEvent]
        val next = KeyEditing.moveEvent(base, dragEvent, snapped(t))
        doc.replace(next)
        selectedEvent = next.events.indexOfFirst { it.name == name.name && abs(it.time - snapped(t).coerceIn(0f, base.duration)) < 1e-4f }
            .takeIf { it >= 0 }
    }

    /** Ends a drag: one undo step for the whole gesture (nothing when the drag moved nothing). */
    fun endDrag() {
        val base = dragBase ?: return
        val doc = document ?: return
        dragBase = null
        val action = when {
            dragWarp != null -> if (dragWarp!!.mode == WarpDragMode.CREATE) "add_warp" else "move_warp"
            dragIk != null -> "move_ik_key"
            dragEvent >= 0 -> "move_event"
            dragCurve?.handle != null -> "set_tangent"
            dragCurve != null -> "curve_keys"
            else -> "move_keys"
        }
        dragCurve = null
        dragIk = null
        dragWarp = null
        val result = doc.clip
        if (result == base) return
        doc.replace(base)
        commit(base, result, action)
    }

    fun cancelDrag() {
        val base = dragBase ?: return
        dragBase = null
        dragCurve = null
        dragIk?.let { ikKeyTime = it.second }
        dragIk = null
        dragWarp?.let { if (it.mode == WarpDragMode.CREATE) selectedWarp = null }
        dragWarp = null
        document?.replace(base)
        selection = dragSelection
    }

    // ---- events ----------------------------------------------------------------------------------------------

    fun addEvent(name: String) {
        val c = clip ?: return
        val clean = name.trim().ifEmpty { return }
        val next = KeyEditing.addEvent(c, SkEvent(time, clean))
        commit(c, next, "add_event")
        selectedEvent = next.events.indexOfFirst { it.name == clean && abs(it.time - time) < 1e-4f }.takeIf { it >= 0 }
    }

    fun renameEvent(index: Int, name: String) {
        val c = clip ?: return
        val clean = name.trim()
        if (index !in c.events.indices || clean.isEmpty() || c.events[index].name == clean) return
        commit(c, c.copy(events = c.events.toMutableList().also { it[index] = it[index].copy(name = clean) }), "rename_event")
    }

    fun deleteEvent(index: Int) {
        val c = clip ?: return
        if (index !in c.events.indices) return
        commit(c, KeyEditing.removeEvent(c, index), "delete_event")
        selectedEvent = null
    }

    // ---- clip properties -------------------------------------------------------------------------------------

    fun setLoop(loop: Boolean) { clip?.let { if (it.loop != loop) commit(it, it.copy(loop = loop), "set_loop") } }

    fun setFps(fps: Float) {
        val c = clip ?: return
        if (fps <= 0f || fps == c.fps) return
        commit(c, c.copy(fps = fps), "set_fps")
    }

    /** Retimes the whole clip to [seconds]: every key and event is stretched (slower or faster motion). */
    fun retimeClip(seconds: Float) {
        val c = clip ?: return
        if (seconds <= 0f || abs(seconds - c.duration) < 1e-5f) return
        val f = seconds / c.duration
        commit(c, ClipEditing.retimeClip(c, seconds), "retime_clip")
        selection = selection.map { it.copy(time = it.time * f) }.toSet()
        time = (time * f).coerceIn(0f, seconds)
    }

    /** Trims or extends the clip to [seconds] without moving keys; keys past the end are dropped. */
    fun setDuration(seconds: Float) {
        val c = clip ?: return
        if (seconds <= 0f || abs(seconds - c.duration) < 1e-5f) return
        commit(c, ClipEditing.setDuration(c, seconds), "set_duration")
        selection = selection.filter { it.time <= seconds + 1e-4f }.toSet()
        time = time.coerceAtMost(seconds)
    }

    // ---- curve editor (ANI-15) -------------------------------------------------------------------------------

    /** The track the curve editor shows (bone and path); null picks [curveTracks]' first. */
    var curveTrack: Pair<String, AnimationPath>? = null

    /** Tracks the curve editor offers: those of the selected bones, else those holding selected keys, else all. */
    fun curveTracks(): List<Pair<String, AnimationPath>> {
        val c = clip ?: return emptyList()
        val all = c.tracks.map { it.bone to it.path }
        val byBone = all.filter { it.first in selectedBones }
        if (byBone.isNotEmpty()) return byBone
        val byKey = all.filter { t -> selection.any { it.bone == t.first && it.path == t.second } }
        return byKey.ifEmpty { all }
    }

    /** The track shown in the curve editor, or null when the clip has none. */
    fun shownCurveTrack(): SkTrack? {
        val c = clip ?: return null
        val offered = curveTracks()
        val pick = curveTrack?.takeIf { it in offered } ?: offered.firstOrNull() ?: return null
        return c.track(pick.first, pick.second)
    }

    /** Selected keys of [track], as key indices. */
    fun selectedIndices(track: SkTrack): Set<Int> {
        val c = clip ?: return emptySet()
        val ti = c.tracks.indexOfFirst { it.bone == track.bone && it.path == track.path }
        return ClipEditing.resolve(c, selection)[ti].orEmpty()
    }

    /** Applies a tangent mode to the selected keys (every track they are on). STEP switches whole tracks. */
    fun setTangent(tangent: CurveTangent) {
        val c = clip ?: return
        val hit = ClipEditing.resolve(c, selection)
        if (hit.isEmpty()) return
        val next = c.copy(tracks = c.tracks.mapIndexed { i, t -> hit[i]?.let { CurveEditing.setTangent(t, it, tangent) } ?: t })
        commit(c, next, "set_tangent")
    }

    private class CurveDrag(val bone: String, val path: AnimationPath, val component: Int, val handle: HandleSide?, val keyIndex: Int)
    private var dragCurve: CurveDrag? = null

    /**
     * Starts dragging keys in the curve editor on [component] of the shown track: [dragCurveKeys] then moves the
     * selected keys in time and, on that track, in value.
     */
    fun beginCurveDrag(component: Int) {
        val track = shownCurveTrack() ?: return
        if (selection.isEmpty()) return
        dragBase = clip; dragSelection = selection; dragEvent = -1
        dragCurve = CurveDrag(track.bone, track.path, component, null, -1)
    }

    /** [dt] seconds and [dValue] (component units: metres, degrees, scale) from where the drag started. */
    fun dragCurveKeys(dt: Float, dValue: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        val drag = dragCurve?.takeIf { it.handle == null } ?: return
        var next = base
        val ti = base.tracks.indexOfFirst { it.bone == drag.bone && it.path == drag.path }
        val indices = ClipEditing.resolve(base, dragSelection)[ti]
        if (ti >= 0 && indices != null && dValue != 0f) {
            next = next.withTrack(CurveEditing.offsetKeys(base.tracks[ti], indices, drag.component, dValue))
        }
        val step = if (snap) ClipEditing.snap(dt, base.fps) else dt
        val (moved, sel) = ClipEditing.moveKeys(next, dragSelection, step)
        doc.replace(moved)
        selection = sel
    }

    /** Starts dragging one tangent handle of key [keyIndex] on [component] of the shown track (translation or scale). */
    fun beginHandleDrag(keyIndex: Int, component: Int, side: HandleSide) {
        val track = shownCurveTrack() ?: return
        if (track.path == AnimationPath.ROTATION || keyIndex !in track.keys.indices) return
        dragBase = clip; dragSelection = selection; dragEvent = -1
        dragCurve = CurveDrag(track.bone, track.path, component, side, keyIndex)
    }

    /** Sets the dragged handle's slope (value per second). */
    fun dragHandle(slope: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        val drag = dragCurve ?: return
        val side = drag.handle ?: return
        val track = base.track(drag.bone, drag.path) ?: return
        doc.replace(base.withTrack(CurveEditing.setHandle(track, drag.keyIndex, drag.component, side, slope)))
    }

    // ---- IK weight curves (ANI-32) ---------------------------------------------------------------------------

    /** The chain whose IK weight curve the IK weights tab shows; null picks the clip's first curve. */
    var ikCurveChain: String? = null

    /** Time of the selected key on the shown IK curve, or null. */
    var ikKeyTime: Float? = null; private set

    /** The IK curve shown in the IK weights tab, or null when the clip has none. */
    fun shownIkCurve(): SkIkCurve? {
        val c = clip ?: return null
        return ikCurveChain?.let(c::ikCurve) ?: c.ikCurves.firstOrNull()
    }

    /** The selected key's index on [shownIkCurve], or null (also when it no longer exists). */
    val selectedIkKey: Int? get() {
        val t = ikKeyTime ?: return null
        return shownIkCurve()?.keys?.indexOfFirst { abs(it.time - t) <= KeyEditing.TIME_EPSILON }?.takeIf { it >= 0 }
    }

    /** Chain names to offer for a new curve: the IK presets' chains the clip has no curve for yet. */
    fun ikChainSuggestions(): List<String> {
        val c = clip ?: return emptyList()
        return IkPreset.entries.flatMap { p -> p.chains.map { it.name } }.distinct().filter { c.ikCurve(it) == null }
    }

    /** Adds a curve for [chain] (one key of weight 1 at the playhead) and shows it. */
    fun addIkCurve(chain: String) {
        val c = clip ?: return
        val next = IkCurveEditing.addCurve(c, chain, snapped(time))
        if (next == c) return
        commit(c, next, "add_ik_curve")
        ikCurveChain = chain.trim()
        ikKeyTime = next.ikCurve(chain.trim())?.keys?.firstOrNull()?.time
    }

    fun removeIkCurve(chain: String) {
        val c = clip ?: return
        commit(c, IkCurveEditing.removeCurve(c, chain), "remove_ik_curve")
        if (ikCurveChain == chain) ikCurveChain = null
        ikKeyTime = null
    }

    /** Whether [renameIkCurve] would rename [from] to [to]: not blank, not unchanged, not another curve's name. */
    fun canRenameIkCurve(from: String, to: String): Boolean {
        val c = clip ?: return false
        return IkCurveEditing.renameCurve(c, from, to) != c
    }

    fun renameIkCurve(from: String, to: String) {
        val c = clip ?: return
        val next = IkCurveEditing.renameCurve(c, from, to)
        if (next == c) return
        commit(c, next, "rename_ik_curve")
        ikCurveChain = to.trim()
    }

    fun setIkCurveSmooth(chain: String, smooth: Boolean) {
        val c = clip ?: return
        commit(c, IkCurveEditing.setSmooth(c, chain, smooth), "set_ik_smooth")
    }

    /** Keys [chain] at the playhead with [weight] (default: what the curve plays there) and selects the key. */
    fun keyIkWeight(chain: String, weight: Float? = null) {
        val c = clip ?: return
        val curve = c.ikCurve(chain) ?: return
        val t = snapped(time).coerceIn(0f, c.duration)
        commit(c, IkCurveEditing.setKey(c, chain, t, weight ?: curve.sample(t)), "key_ik_weight")
        ikKeyTime = t
    }

    fun selectIkKey(time: Float?) { ikKeyTime = time }

    /** Sets the key at [from] on [chain] to [time] (snapped) and [weight]. */
    fun setIkKey(chain: String, from: Float, time: Float, weight: Float) {
        val c = clip ?: return
        val t = snapped(time).coerceIn(0f, c.duration)
        commit(c, IkCurveEditing.moveKey(c, chain, from, t, weight), "set_ik_key")
        if (c.ikCurve(chain)?.keys?.any { abs(it.time - from) <= KeyEditing.TIME_EPSILON } == true) ikKeyTime = t
    }

    fun deleteIkKey(chain: String, time: Float) {
        val c = clip ?: return
        commit(c, IkCurveEditing.removeKey(c, chain, time), "delete_ik_key")
        ikKeyTime = null
    }

    // Chain and start time of the IK key being dragged.
    private var dragIk: Pair<String, Float>? = null

    /** Starts dragging the key at [time] on [chain]: [dragIkKeyTo] moves it, [endDrag] makes it one undo step. */
    fun beginIkKeyDrag(chain: String, time: Float) {
        val c = clip ?: return
        if (c.ikCurve(chain)?.keys?.none { abs(it.time - time) <= KeyEditing.TIME_EPSILON } != false) return
        dragBase = c; dragSelection = selection; dragEvent = -1; dragCurve = null
        dragIk = chain to time
        ikKeyTime = time
    }

    /** Moves the dragged IK key to [time] (snapped, clamped to the clip) and [weight] (clamped to 0..1). */
    fun dragIkKeyTo(time: Float, weight: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        val (chain, from) = dragIk ?: return
        val t = snapped(time).coerceIn(0f, base.duration)
        doc.replace(IkCurveEditing.moveKey(base, chain, from, t, weight))
        ikKeyTime = t
    }

    // ---- warp windows (ANI-47) -------------------------------------------------------------------------------

    /** The selected warp window's name, or null. */
    var selectedWarp: String? = null; private set

    /** Preview target of the selected window: metres from its authored landing (x side, y up, z forward). Not saved. */
    val warpPreviewOffset = Vector3f(0f, 0f, 0.3f)

    /** Preview turn of the selected window's target, in degrees. Not saved. */
    var warpPreviewTurn = 0f

    fun selectWarp(name: String?) {
        selectedWarp = name
        if (name != null) { selection = emptySet(); selectedEvent = null }
    }

    fun selectedWarpWindow(): SkWarpWindow? = selectedWarp?.let { clip?.warpWindow(it) }

    /** Adds a window over [start]..[end] (default: from the playhead, a quarter of the clip) with a free name. */
    fun addWarpWindow(start: Float = time, end: Float = time + (clip?.duration ?: 0f) / 4f, name: String = "") {
        val c = clip ?: return
        val n = if (name.isBlank()) WarpEditing.freeName(c) else name.trim()
        val next = WarpEditing.add(c, n, snapped(start), snapped(end))
        if (next === c) return
        commit(c, next, "add_warp")
        selectWarp(n)
    }

    fun removeWarpWindow(name: String) {
        val c = clip ?: return
        commit(c, WarpEditing.remove(c, name), "remove_warp")
        if (selectedWarp == name) selectedWarp = null
    }

    fun renameWarpWindow(from: String, to: String) {
        val c = clip ?: return
        val next = WarpEditing.rename(c, from, to)
        if (next === c) return
        // Before the commit, which drops a selection the clip no longer has.
        if (selectedWarp == from) selectedWarp = to.trim()
        commit(c, next, "rename_warp")
    }

    /** Sets the window's ends in seconds (snapped, ordered, clamped). */
    fun setWarpRange(name: String, start: Float, end: Float) {
        val c = clip ?: return
        commit(c, WarpEditing.setRange(c, name, snapped(start), snapped(end)), "set_warp_range")
    }

    fun setWarpAxes(name: String, horizontal: Boolean, vertical: Boolean, yaw: Boolean) {
        val c = clip ?: return
        commit(c, WarpEditing.setAxes(c, name, horizontal, vertical, yaw), "set_warp_axes")
    }

    enum class WarpDragMode { CREATE, MOVE, START, END }
    private data class WarpDrag(val name: String, val mode: WarpDragMode, val anchor: Float)
    private var dragWarp: WarpDrag? = null

    /**
     * Starts a gesture on the Warp row at [time]: [WarpDragMode.CREATE] drags out a new window, the others move the
     * window [name] or one of its ends. [dragWarpTo] follows the mouse; [endDrag] makes it one undo step.
     */
    fun beginWarpDrag(mode: WarpDragMode, time: Float, name: String? = null) {
        val c = clip ?: return
        val n = if (mode == WarpDragMode.CREATE) WarpEditing.freeName(c) else (name?.takeIf { c.warpWindow(it) != null } ?: return)
        dragBase = c; dragSelection = selection; dragEvent = -1; dragCurve = null; dragIk = null
        dragWarp = WarpDrag(n, mode, snapped(time).coerceIn(0f, c.duration))
        selectWarp(if (mode == WarpDragMode.CREATE) null else n)
    }

    fun dragWarpTo(time: Float) {
        val base = dragBase ?: return
        val doc = document ?: return
        val drag = dragWarp ?: return
        val t = snapped(time).coerceIn(0f, base.duration)
        val w = base.warpWindow(drag.name)
        val next = when (drag.mode) {
            WarpDragMode.CREATE -> if (abs(t - drag.anchor) < WarpEditing.MIN_LENGTH) base else WarpEditing.add(base, drag.name, drag.anchor, t)
            WarpDragMode.MOVE -> w?.let {
                val shift = (t - drag.anchor).coerceIn(-it.start, base.duration - it.end)
                WarpEditing.setRange(base, drag.name, it.start + shift, it.end + shift)
            } ?: base
            WarpDragMode.START -> w?.let { WarpEditing.setRange(base, drag.name, minOf(t, it.end - WarpEditing.MIN_LENGTH), it.end) } ?: base
            WarpDragMode.END -> w?.let { WarpEditing.setRange(base, drag.name, it.start, maxOf(t, it.start + WarpEditing.MIN_LENGTH)) } ?: base
        }
        doc.replace(next)
        if (drag.mode == WarpDragMode.CREATE) selectedWarp = drag.name.takeIf { next.warpWindow(it) != null }
    }

    private var pathCache: Pair<List<Any?>, RootPathPreview?>? = null

    /** The root path for the preview while a window is selected (cached until the clip, rig or preview target change). */
    fun warpPath(): RootPathPreview? {
        val doc = document ?: return null
        val w = selectedWarpWindow() ?: return null
        val skeleton = runCatching { rigFor(rig) }.getOrNull() ?: return null
        val key = listOf(doc, doc.revision, skeleton, w, Vector3f(warpPreviewOffset), warpPreviewTurn)
        pathCache?.let { (k, v) -> if (k == key) return v }
        return WarpPreviewPath.compute(doc.clip, skeleton, w, warpPreviewOffset, warpPreviewTurn).also { pathCache = key to it }
    }

    // ---- cleanup tools (ANI-15) ------------------------------------------------------------------------------

    /** Time range the range tools (foot lock, trim, smoothing) work on; null is the whole clip. */
    var range: ClosedFloatingPointRange<Float>? = null; private set

    /** The tool range, defaulting to the whole clip. */
    fun toolRange(): ClosedFloatingPointRange<Float> {
        val c = clip ?: return 0f..0f
        val r = range ?: return 0f..c.duration
        return r.start.coerceIn(0f, c.duration)..r.endInclusive.coerceIn(0f, c.duration)
    }

    fun setRange(start: Float, end: Float) {
        val c = clip ?: return
        val a = snapped(minOf(start, end)).coerceIn(0f, c.duration)
        val b = snapped(maxOf(start, end)).coerceIn(0f, c.duration)
        range = if (a <= 0f && b >= c.duration) null else a..b
    }

    fun setRangeStartAtPlayhead() { val r = toolRange(); setRange(time, maxOf(time, r.endInclusive)) }
    fun setRangeEndAtPlayhead() { val r = toolRange(); setRange(minOf(time, r.start), time) }
    /** The range spanned by the selected keys. */
    fun setRangeFromSelection() { if (selection.isNotEmpty()) setRange(selection.minOf { it.time }, selection.maxOf { it.time }) }
    fun clearRange() { range = null }

    /** The tracks a per-track tool works on: the selected bones' tracks, or every track. */
    private fun toolScope(): (SkTrack) -> Boolean =
        if (selectedBones.isEmpty()) { _ -> true } else { t -> t.bone in selectedBones }

    /** Resamples every track at [fps] keys per second and makes it the clip's frame rate. */
    fun resample(fps: Float) {
        val c = clip ?: return
        if (fps <= 0f) return
        commit(c, Filters.resample(c, fps), "resample")
    }

    /** Removes keys that the curve reproduces within [tolerance] (selected bones, or the whole clip). */
    fun reduceKeys(tolerance: ReductionTolerance) {
        val c = clip ?: return
        val inScope = toolScope()
        commit(c, c.mapTracks { if (inScope(it)) Reduction.reduce(it, tolerance.of(it.path)) else it }, "reduce_keys")
    }

    /**
     * Smooths the selected bones' tracks (or all) over the tool range. [strength] is the Gaussian width in frames, or
     * the One-Euro minimum cutoff in Hz (lower is smoother).
     */
    fun smooth(filter: SmoothFilter, strength: Float) {
        val c = clip ?: return
        if (strength <= 0f) return
        val r = toolRange()
        val inScope = toolScope()
        val next = c.mapTracks { t ->
            if (!inScope(t)) return@mapTracks t
            val filtered = when (filter) {
                SmoothFilter.GAUSSIAN -> Filters.gaussian(t, strength / c.fps)
                SmoothFilter.ONE_EURO -> Filters.oneEuro(t, minCutoffHz = strength)
            }
            // Only keys inside the range take the filtered values.
            t.copy(keys = t.keys.mapIndexed { i, k -> if (k.time >= r.start - 1e-4f && k.time <= r.endInclusive + 1e-4f) filtered.keys[i] else k })
        }
        commit(c, next, "smooth")
    }

    /** The leg chains of the preview rig, if it is a humanoid. */
    fun legChain(left: Boolean): LegChain? = previewRig()?.let { LegChain.detect(it.names.asList(), left) }

    /**
     * Plants the left or right foot over the tool range, easing in and out over [blendFrames]. Does nothing without a
     * humanoid preview rig (the window disables the button, see [legChain]).
     */
    fun footLock(left: Boolean, blendFrames: Float) {
        val c = clip ?: return
        val skeleton = runCatching { rigFor(rig) }.getOrNull() ?: return
        val leg = legChain(left) ?: return
        val r = toolRange()
        commit(c, FootLock.apply(c, skeleton, leg, r.start, r.endInclusive, blendFrames.coerceAtLeast(0f) / c.fps), "foot_lock")
    }

    /** Whether the open clip is mirrored (the Mirror toggle's state; Undo restores it with the tracks). */
    val mirrored: Boolean get() = clip?.mirrored == true

    /**
     * Mirror toggle: mirrors the clip left ↔ right on the preview rig and flips [mirrored], so a mirrored clip mirrors
     * back (nothing without a rig, see [previewRig]).
     */
    fun mirror() {
        val c = clip ?: return
        val skeleton = runCatching { rigFor(rig) }.getOrNull() ?: return
        commit(c, ClipMirror.apply(c, skeleton).copy(mirrored = !c.mirrored), "mirror")
        selection = emptySet()
    }

    /** Keeps only the tool range and moves it to time 0. */
    fun trimToRange() {
        val c = clip ?: return
        val r = toolRange()
        if (r.endInclusive - r.start < 1f / c.fps * 0.5f) return
        val playhead = (time - r.start).coerceIn(0f, r.endInclusive - r.start)
        commit(c, ClipEditing.trim(c, r.start, r.endInclusive), "trim_range")
        selection = emptySet()
        range = null
        time = playhead
    }

    /** Blends the last [blendFrames] frames so the clip's end matches its start (a seamless loop). */
    fun loopSeam(blendFrames: Float) {
        val c = clip ?: return
        if (blendFrames <= 0f) return
        commit(c, LoopSeam.apply(c, blendFrames / c.fps), "loop_seam")
    }

    fun save() {
        val doc = document ?: return
        save(doc)
    }

    /** Saves [doc] (open or not), e.g. from the editor's close prompt (EDT-82). */
    fun save(doc: ClipDocument) {
        val command = SaveAnimationClipCommand(doc)
        execute(command)
        error = command.getFailureReason()
    }

    /** Clips with unsaved changes, open in the window or not (EDT-82). */
    fun unsavedDocuments(): List<ClipDocument> = documents.values.filter { it.dirty }

    /** Forgets [doc] and its unsaved changes (the file is untouched); reopening reads the file again. */
    fun discard(doc: ClipDocument) {
        documents.values.remove(doc)
        if (document === doc) close()
    }

    // ---- preview ---------------------------------------------------------------------------------------------

    private var rigCache: Pair<Skeleton, ClipRig>? = null
    private var evaluatorCache: Triple<ClipDocument, Long, ClipEvaluator>? = null

    /** The preview rig, or null when the chosen rig is not available (no selected skeleton). */
    fun previewRig(): ClipRig? {
        val skeleton = runCatching { rigFor(rig) }.getOrNull() ?: return null
        rigCache?.let { (s, r) -> if (s === skeleton) return r }
        return ClipRig(skeleton).also { rigCache = skeleton to it }
    }

    /** Bone locals of the clip at the playhead on [previewRig] (the runtime composition, ANI-13). */
    fun pose(): Pair<ClipRig, Array<Matrix4f>>? {
        val doc = document ?: return null
        val rigNow = previewRig() ?: return null
        val cached = evaluatorCache
        val evaluator = if (cached != null && cached.first === doc && cached.second == doc.revision && rigCache?.second === rigNow) cached.third
        else ClipEvaluator(doc.clip, rigNow).also { evaluatorCache = Triple(doc, doc.revision, it) }
        return rigNow to evaluator.locals(time)
    }

    // ---- helpers ---------------------------------------------------------------------------------------------

    private fun snapped(t: Float): Float = clip?.let { if (snap) ClipEditing.snap(t, it.fps) else t } ?: t

    private fun commit(before: SkClip, after: SkClip, action: String) {
        val doc = document ?: return
        if (before == after) return
        execute(ClipEditCommand(doc, before, after, action))
        pruneSelection()
    }

    private var seenRevision = -1L

    /**
     * Drops selected keys and events that no longer exist and keeps the playhead inside the clip. The window calls it
     * every frame: Undo/Redo change the clip from outside this class. Cheap when nothing changed.
     */
    fun refresh() {
        val doc = document ?: return
        if (doc.revision == seenRevision) return
        pruneSelection()
    }

    private fun pruneSelection() {
        val doc = document ?: return
        seenRevision = doc.revision
        val c = doc.clip
        if (selection.isNotEmpty()) {
            val valid = ClipEditing.refsOf(c)
            selection = selection.mapNotNull { r -> valid.firstOrNull { it.bone == r.bone && it.path == r.path && abs(it.time - r.time) <= 1e-4f } }.toSet()
        }
        if (selectedEvent != null && selectedEvent !in c.events.indices) selectedEvent = null
        if (!dragging && selectedWarp != null && c.warpWindow(selectedWarp!!) == null) selectedWarp = null
        if (ikCurveChain != null && c.ikCurve(ikCurveChain!!) == null) ikCurveChain = null
        if (!dragging && selectedIkKey == null) ikKeyTime = null
        time = time.coerceIn(0f, c.duration)
        range?.let { if (it.endInclusive > c.duration) range = null }
    }
}
