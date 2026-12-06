package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.WaterWaveSettings
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.editor.events.WaterAction
import com.pafoid.skate.editor.imgui.EnumLabels
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.ui.windows.assetBrowser.FileListTab
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.ecs.components.WaterPreset
import com.pafoid.skate.engine.ecs.components.getCachedFields
import com.pafoid.skate.engine.environment.GerstnerWave
import com.pafoid.skate.engine.environment.WaterWaves
import com.pafoid.skate.engine.getComponent
import imgui.ImGui
import java.util.IdentityHashMap
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.engine.assets.AssetFolder
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.core.StringManager
import imgui.flag.ImGuiTreeNodeFlags
import java.io.File

/**
 * Open per-wave gestures (EDT-90), free of ImGui so it can be tested: the water's waves, flow and material from before
 * the first change of a drag, kept until the drag ends and becomes one [WaterAction.EditWaves].
 */
internal class WaterWaveGestures {
    private val open = IdentityHashMap<WaterComponent, WaterWaveSettings>()

    /** A widget changed [water]; [before] is its state at the start of this frame (kept only for the first change). */
    fun changed(water: WaterComponent, before: WaterWaveSettings) {
        open.putIfAbsent(water, before)
    }

    fun isOpen(water: WaterComponent): Boolean = water in open

    /** Ends [water]'s gesture: the edit to publish, or null when none was open. */
    fun finish(water: WaterComponent): WaterAction.EditWaves? =
        open.remove(water)?.let { WaterAction.EditWaves(water, it, WaterWaveSettings.of(water)) }

    companion object {
        val shared = WaterWaveGestures()
    }
}

private const val KEY = "component.WaterComponent"
private val SURFACE_FIELDS = setOf("sizeX", "sizeZ", "depth", "quadSize", "receiveShadows", "cutsOcean")
private val WAVE_FIELDS = setOf("windDrivenWaves")
private val FLOW_FIELDS = setOf("flowVelocity")
private val BUOYANCY_FIELDS = setOf("density", "linearDrag", "angularDrag")

/** A new wave for "Add wave": a small, gentle ripple. */
internal fun newWave() = GerstnerWave(directionDeg = 45f, wavelength = 4f, amplitude = 0.03f, steepness = 0.3f)

/**
 * Water inspector (EDT-90, REN-29 §9): surface size and depth, wave presets and a per-wave editor, Freeze time (the
 * scene's `EnvironmentComponent.animateInEditor`), flow and a material picker, and the buoyancy fields (PHY-16).
 * Plain fields go through the shared edit tracker; waves, presets and the material go through undoable commands.
 */
fun WaterComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val events = engine.eventSystem
    val gestures = WaterWaveGestures.shared
    ImGui.pushID(System.identityHashCode(this))

    sectionHeader(strings.getString("$KEY.section.surface"))
    reflectedOnly(engine, SURFACE_FIELDS)

    sectionHeader(strings.getString("$KEY.waves"))
    Tooltips.showIfPresent(strings, "$KEY.waves${Tooltips.SUFFIX}")
    presetCombo(engine)
    reflectedOnly(engine, WAVE_FIELDS)
    freezeTime(engine)
    waveList(engine, gestures)

    sectionHeader(strings.getString("$KEY.section.flow"))
    reflectedOnly(engine, FLOW_FIELDS)
    materialPicker(engine)

    sectionHeader(strings.getString("$KEY.section.buoyancy"))
    reflectedOnly(engine, BUOYANCY_FIELDS)

    audioSection(engine)

    // A drag that ended without a deactivation (inspector collapsed, selection changed) still becomes one edit
    if (gestures.isOpen(this) && !ImGui.isAnyItemActive()) gestures.finish(this)?.let(events::publish)
    ImGui.popID()
}

/** The generic inspector rows of [only] (in declaration order), so field rows keep the shared look and edit tracking. */
private fun Component.reflectedOnly(engine: Engine, only: Set<String>) {
    val skip = getCachedFields(javaClass).map { it.name }.filter { it !in only }.toSet()
    reflectedImgui(engine, skip)
}

internal fun WaterComponent.presetCombo(engine: Engine) {
    val strings = engine.stringManager
    val presets = WaterPreset.entries
    val labels = EnumLabels.all(strings, presets)
    val settings = WaterWaveSettings.of(this)
    val current = presets.indexOfFirst { settings == presetSettings(it) }
    val preview = if (current >= 0) labels[current] else strings.getString("$KEY.preset.custom")
    inspectorRow(strings, "water.preset", "$KEY.preset") {
        if (ImGui.beginCombo("##water.preset", preview)) {
            presets.forEachIndexed { i, preset ->
                if (ImGui.selectable(labels[i], i == current)) {
                    engine.eventSystem.publish(WaterAction.EditWaves(this, settings, presetSettings(preset)))
                }
            }
            ImGui.endCombo()
        }
    }
}

/** Each preset's waves, flow and material, built once (read-only: commands copy what they apply). */
private val PRESET_SETTINGS: Map<WaterPreset, WaterWaveSettings> by lazy {
    WaterPreset.entries.associateWith { WaterWaveSettings.of(WaterComponent().apply { applyPreset(it) }) }
}

internal fun presetSettings(preset: WaterPreset): WaterWaveSettings = PRESET_SETTINGS.getValue(preset)

/** True when the water's waves, flow and material are exactly [preset]'s. */
internal fun WaterComponent.matches(preset: WaterPreset): Boolean = WaterWaveSettings.of(this) == presetSettings(preset)

internal fun freezeTime(engine: Engine) {
    val strings = engine.stringManager
    val environment = engine.sceneManager.currentScene?.getComponent<EnvironmentComponent>()
    if (environment == null) {
        wrappedHint("${Icons.INFO} ${strings.getString("$KEY.freezeTime.none")}")
        return
    }
    val frozen = !environment.animateInEditor
    inspectorRow(strings, "water.freezeTime", "$KEY.freezeTime") {
        if (ImGui.checkbox("##water.freezeTime", frozen)) {
            engine.eventSystem.publish(ComponentFieldAction.Set(environment, ANIMATE_IN_EDITOR, frozen))
        }
    }
}

private val ANIMATE_IN_EDITOR = EnvironmentComponent::class.java.getDeclaredField("animateInEditor").apply { isAccessible = true }
private val MATERIAL = WaterComponent::class.java.getDeclaredField("material").apply { isAccessible = true }

internal fun WaterComponent.waveList(engine: Engine, gestures: WaterWaveGestures = WaterWaveGestures.shared) {
    val strings = engine.stringManager
    val start = WaterWaveSettings.of(this)
    var removeAt = -1
    waves.forEachIndexed { i, wave ->
        ImGui.pushID(i)
        MImGui.textDisabled(strings.getString("$KEY.wave.title", i + 1))
        MImGui.sameLineIfFits(ImGui.calcTextSize(Icons.TRASH).x + ImGui.getStyle().framePaddingX * 2f)
        if (strings.tipped(ImGui.smallButton(Icons.TRASH), "$KEY.wave.remove")) removeAt = i
        waveField(engine, gestures, start, "direction", wave.directionDeg, -180f, 180f, 1f) { wave.directionDeg = it }
        waveField(engine, gestures, start, "wavelength", wave.wavelength, WaterWaveSettings.MIN_WAVELENGTH, 200f, 0.1f) { wave.wavelength = it }
        waveField(engine, gestures, start, "amplitude", wave.amplitude, 0f, 5f, 0.005f) { wave.amplitude = it }
        waveField(engine, gestures, start, "steepness", wave.steepness, 0f, 1f, 0.01f) { wave.steepness = it }
        ImGui.popID()
    }
    if (removeAt >= 0) {
        val after = start.copy(waves = start.waves.filterIndexed { i, _ -> i != removeAt })
        engine.eventSystem.publish(WaterAction.EditWaves(this, start, after))
    }
    val full = waves.size >= WaterWaves.MAX_WAVES
    if (full) ImGui.beginDisabled()
    if (strings.tipped(MImGui.fitButton(strings.label("$KEY.wave.add", "${Icons.PLUS} ")), "$KEY.wave.add")) {
        engine.eventSystem.publish(WaterAction.EditWaves(this, start, start.copy(waves = start.waves + newWave())))
    }
    if (full) ImGui.endDisabled()
}

/** One wave value: written live for the preview, published as one edit when the drag ends. */
private inline fun WaterComponent.waveField(
    engine: Engine,
    gestures: WaterWaveGestures,
    start: WaterWaveSettings,
    name: String,
    value: Float,
    min: Float,
    max: Float,
    speed: Float,
    crossinline write: (Float) -> Unit,
) {
    val strings = engine.stringManager
    val buffer = floatArrayOf(value)
    inspectorRow(strings, "water.wave.$name", "$KEY.wave.$name") {
        if (ImGui.dragFloat("##water.wave.$name", buffer, speed, min, max)) {
            gestures.changed(this, start)
            write(buffer[0].coerceIn(min, max))
        }
        if (ImGui.isItemDeactivatedAfterEdit()) gestures.finish(this)?.let(engine.eventSystem::publish)
    }
}

internal fun WaterComponent.materialPicker(engine: Engine) {
    val strings = engine.stringManager
    val bundled = WaterMaterials.ALL
    val names = bundled.map { strings.getString("$KEY.material.${it.substringAfterLast('/').substringBefore(".skmat").removePrefix("water_")}") }
    val current = bundled.indexOf(material)
    val preview = if (current >= 0) names[current] else strings.getString("$KEY.material.custom", material.substringAfterLast('/'))
    inspectorRow(strings, "water.material", "$KEY.material") {
        if (ImGui.beginCombo("##water.material", preview)) {
            bundled.forEachIndexed { i, reference ->
                if (ImGui.selectable(names[i], i == current) && reference != material) setMaterial(engine, reference)
            }
            ImGui.endCombo()
        }
        // A water .skmat dragged from the Asset Browser
        if (ImGui.beginDragDropTarget()) {
            ImGui.acceptDragDropPayload<String>(FileListTab.PAYLOAD)?.let { path ->
                if (isWaterMaterialPath(path) && path != material) setMaterial(engine, path)
            }
            ImGui.endDragDropTarget()
        }
    }
    wrappedHint(strings.getString("$KEY.material.drop"))
}

/** Only `.skmat` files can be water materials (their schema is checked when the renderer loads them). */
internal fun isWaterMaterialPath(path: String): Boolean = path.endsWith(".skmat", ignoreCase = true)

private fun WaterComponent.setMaterial(engine: Engine, reference: String) {
    engine.eventSystem.publish(ComponentFieldAction.Set(this, MATERIAL, reference))
}

// ── Audio (REN-52, AUD-15) ──────────────────────────────────────────────────────────────────────────────────────

/**
 * One nullable float of the water's sounds (REN-52, AUD-15): null uses the engine default ([WaterAudioConfig]).
 * Distances keep min <= max: [range] gets the other bound of the pair.
 */
internal enum class WaterAudioValue(val fieldName: String, val step: Float) {
    AMBIENCE_VOLUME("ambienceVolume", 0.01f),
    AMBIENCE_MIN_DISTANCE("ambienceMinDistance", 0.1f),
    AMBIENCE_MAX_DISTANCE("ambienceMaxDistance", 0.1f),
    SPLASH_VOLUME("splashVolume", 0.01f),
    SPLASH_MIN_DISTANCE("splashMinDistance", 0.1f),
    SPLASH_MAX_DISTANCE("splashMaxDistance", 0.1f);

    val labelKey: String get() = "$KEY.$fieldName"

    fun get(w: WaterComponent): Float? = when (this) {
        AMBIENCE_VOLUME -> w.ambienceVolume
        AMBIENCE_MIN_DISTANCE -> w.ambienceMinDistance
        AMBIENCE_MAX_DISTANCE -> w.ambienceMaxDistance
        SPLASH_VOLUME -> w.splashVolume
        SPLASH_MIN_DISTANCE -> w.splashMinDistance
        SPLASH_MAX_DISTANCE -> w.splashMaxDistance
    }

    fun set(w: WaterComponent, value: Float?) {
        when (this) {
            AMBIENCE_VOLUME -> w.ambienceVolume = value
            AMBIENCE_MIN_DISTANCE -> w.ambienceMinDistance = value
            AMBIENCE_MAX_DISTANCE -> w.ambienceMaxDistance = value
            SPLASH_VOLUME -> w.splashVolume = value
            SPLASH_MIN_DISTANCE -> w.splashMinDistance = value
            SPLASH_MAX_DISTANCE -> w.splashMaxDistance = value
        }
    }

    fun default(d: WaterAudioConfig): Float = when (this) {
        AMBIENCE_VOLUME -> d.ambienceVolume
        AMBIENCE_MIN_DISTANCE -> d.ambienceMinDistance
        AMBIENCE_MAX_DISTANCE -> d.ambienceMaxDistance
        SPLASH_VOLUME -> d.splashVolume
        SPLASH_MIN_DISTANCE -> d.splashMinDistance
        SPLASH_MAX_DISTANCE -> d.splashMaxDistance
    }

    /** What the water plays with: its own value, else the default. */
    fun effective(w: WaterComponent, d: WaterAudioConfig): Float = get(w) ?: default(d)

    /** The allowed range for this value on [w]: volumes 0..1, distances 0..[MAX_DISTANCE] with min <= max. */
    fun range(w: WaterComponent, d: WaterAudioConfig): ClosedFloatingPointRange<Float> = when (this) {
        AMBIENCE_VOLUME, SPLASH_VOLUME -> 0f..1f
        AMBIENCE_MIN_DISTANCE -> 0f..AMBIENCE_MAX_DISTANCE.effective(w, d)
        AMBIENCE_MAX_DISTANCE -> AMBIENCE_MIN_DISTANCE.effective(w, d)..MAX_DISTANCE
        SPLASH_MIN_DISTANCE -> 0f..SPLASH_MAX_DISTANCE.effective(w, d)
        SPLASH_MAX_DISTANCE -> SPLASH_MIN_DISTANCE.effective(w, d)..MAX_DISTANCE
    }

    /** Ticks (seeded with the current default, so nothing changes on screen) or unticks (back to the default). */
    fun setCustom(w: WaterComponent, custom: Boolean, d: WaterAudioConfig) = set(w, if (custom) effective(w, d) else null)

    companion object {
        const val MAX_DISTANCE = 500f
    }
}

/** Splash clip list edits (REN-52): a new list each time, so the edit tracker sees one before/after value. */
internal object WaterSplashClips {
    fun add(w: WaterComponent, clip: String, d: WaterAudioConfig) {
        val current = w.splashClips ?: d.splashClips
        if (clip !in current) w.splashClips = current + clip
    }

    fun remove(w: WaterComponent, index: Int) {
        val current = w.splashClips ?: return
        w.splashClips = current.filterIndexed { i, _ -> i != index }
    }

    fun setCustom(w: WaterComponent, custom: Boolean, d: WaterAudioConfig) {
        w.splashClips = if (custom) (w.splashClips ?: d.splashClips) else null
    }
}

/** Ambience clip (REN-52): null = default; "" = silent (a custom ambience with no clip). */
internal object WaterAmbienceClip {
    fun setCustom(w: WaterComponent, custom: Boolean, d: WaterAudioConfig) {
        w.ambienceClip = if (custom) (w.ambienceClip ?: d.ambienceClip) else null
    }

    fun pick(w: WaterComponent, clip: String?) {
        w.ambienceClip = clip.orEmpty()
    }
}

private val DEFAULTS = WaterAudioConfig()

/**
 * The water's sounds (REN-52, AUD-15), in a collapsible Audio section: the looping ambience heard near the edge and
 * the splash played when a body enters. Every value starts on the engine default; ticking Custom gives this water its
 * own value. Values are written straight into the component (the ambience follows them the next frame) and the
 * shared inspector edit tracker makes each finished gesture one undo step.
 */
internal fun WaterComponent.audioSection(engine: Engine, defaults: WaterAudioConfig = DEFAULTS) {
    val strings = engine.stringManager
    ImGui.spacing()
    if (!ImGui.collapsingHeader(strings.label("$KEY.section.audio"), ImGuiTreeNodeFlags.DefaultOpen)) return
    Tooltips.showIfPresent(strings, "$KEY.section.audio${Tooltips.SUFFIX}")
    ImGui.pushID("water.audio")

    sectionHeader(strings.getString("$KEY.audio.ambience"))
    ambienceClipRow(engine, defaults)
    valueRow(strings, WaterAudioValue.AMBIENCE_VOLUME, defaults)
    valueRow(strings, WaterAudioValue.AMBIENCE_MIN_DISTANCE, defaults)
    valueRow(strings, WaterAudioValue.AMBIENCE_MAX_DISTANCE, defaults)

    sectionHeader(strings.getString("$KEY.audio.splash"))
    splashClipsRows(engine, defaults)
    valueRow(strings, WaterAudioValue.SPLASH_VOLUME, defaults)
    valueRow(strings, WaterAudioValue.SPLASH_MIN_DISTANCE, defaults)
    valueRow(strings, WaterAudioValue.SPLASH_MAX_DISTANCE, defaults)

    ImGui.popID()
}

/** The Custom box in front of a value: its tooltip says that unticked uses the engine default. */
private fun customBox(strings: StringManager, id: String, custom: Boolean): Boolean {
    val clicked = ImGui.checkbox("##$id.custom", custom)
    Tooltips.text(strings.getString("$KEY.audio.custom${Tooltips.SUFFIX}"))
    ImGui.sameLine()
    return clicked
}

private fun WaterComponent.valueRow(strings: StringManager, value: WaterAudioValue, defaults: WaterAudioConfig) {
    val id = "water.audio.${value.fieldName}"
    inspectorRow(strings, id, value.labelKey) {
        val custom = value.get(this) != null
        if (customBox(strings, id, custom)) value.setCustom(this, !custom, defaults)
        val range = value.range(this, defaults)
        if (!custom) ImGui.beginDisabled()
        val buffer = floatArrayOf(value.effective(this, defaults))
        ImGui.setNextItemWidth(-1f)
        if (ImGui.dragFloat("##$id", buffer, value.step, range.start, range.endInclusive, "%.2f") && custom) {
            value.set(this, buffer[0].coerceIn(range.start, range.endInclusive))
        }
        if (!custom) ImGui.endDisabled()
    }
}

/** [text] cut with an ellipsis to the width left on the line minus [reserve] (file names cannot wrap). */
private fun fitted(text: String, reserve: Float = 0f): String =
    InspectorLayout.fit(text, ImGui.getContentRegionAvailX() - reserve) { ImGui.calcTextSize(it).x }

private fun clipName(strings: StringManager, clip: String): String =
    if (clip.isBlank()) strings.getString("$KEY.audio.silent") else File(clip.substringAfter(':')).name

private fun WaterComponent.ambienceClipRow(engine: Engine, defaults: WaterAudioConfig) {
    val strings = engine.stringManager
    val id = "water.audio.ambienceClip"
    val custom = ambienceClip != null
    inspectorRow(strings, id, "$KEY.ambienceClip") {
        if (customBox(strings, id, custom)) WaterAmbienceClip.setCustom(this, !custom, defaults)
        val shown = ambienceClip ?: defaults.ambienceClip
        val name = clipName(strings, shown)
        val full = if (custom) name else strings.getString("$KEY.audio.default", name)
        ImGui.alignTextToFramePadding()
        ImGui.textUnformatted(fitted(full))
        Tooltips.always(shown.ifBlank { full })
    }
    if (custom) {
        val current = ambienceClip?.takeIf { it.isNotBlank() }
        AssetRefPicker.combo(engine, "$id.${System.identityHashCode(this)}", current, AssetFolder.SOUNDS) { WaterAmbienceClip.pick(this, it) }
        AssetRefPicker.dropTarget(AssetFolder.SOUNDS) { WaterAmbienceClip.pick(this, it) }
        AssetRefPicker.flag(engine, current, AssetFolder.SOUNDS)
    }
}

private fun WaterComponent.splashClipsRows(engine: Engine, defaults: WaterAudioConfig) {
    val strings = engine.stringManager
    val id = "water.audio.splashClips"
    val custom = splashClips != null
    inspectorRow(strings, id, "$KEY.splashClips") {
        if (customBox(strings, id, custom)) WaterSplashClips.setCustom(this, !custom, defaults)
        if (!custom) MImGui.wrappedText(strings.getString("$KEY.audio.default", strings.getString("$KEY.audio.clip_count", defaults.splashClips.size)))
    }
    val clips = splashClips ?: defaults.splashClips
    var removeAt = -1
    clips.forEachIndexed { i, clip ->
        ImGui.pushID(i)
        if (!custom) ImGui.beginDisabled()
        val trash = ImGui.calcTextSize(Icons.TRASH).x + ImGui.getStyle().framePaddingX * 2f
        MImGui.textDisabled(fitted(clipName(strings, clip), if (custom) trash + ImGui.getStyle().itemSpacingX else 0f))
        Tooltips.always(clip)
        if (custom) {
            MImGui.sameLineIfFits(trash)
            if (strings.tippedWith(ImGui.smallButton(Icons.TRASH), "$KEY.audio.remove_clip${Tooltips.SUFFIX}")) removeAt = i
        }
        if (!custom) ImGui.endDisabled()
        ImGui.popID()
    }
    if (removeAt >= 0) WaterSplashClips.remove(this, removeAt)
    if (custom) {
        if (clips.isEmpty()) MImGui.wrappedText(strings.getString("$KEY.audio.no_clips"))
        AssetRefPicker.combo(engine, "$id.${System.identityHashCode(this)}", null, AssetFolder.SOUNDS) { picked ->
            picked?.let { WaterSplashClips.add(this, it, defaults) }
        }
        AssetRefPicker.dropTarget(AssetFolder.SOUNDS) { WaterSplashClips.add(this, it, defaults) }
    }
}
