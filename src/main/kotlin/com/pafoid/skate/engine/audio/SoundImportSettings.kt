package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.assets.meta.AssetMeta
import java.io.File
import kotlin.math.roundToLong

/** A loop region in sample frames, `[start, end)`. [end] is [Long.MAX_VALUE] when it is the end of a stream. */
data class LoopFrames(val start: Long, val end: Long)

/**
 * Per-sound import settings, stored as `sound.*` keys in the file's `.meta` sidecar (no `AssetMeta` schema change,
 * like the Blender settings).
 */
data class SoundImportSettings(
    /** Used when an `AudioComponent` leaves its own stream mode on AUTO. WAV files are always loaded whole. */
    val streamMode: StreamMode = StreamMode.AUTO,
    /** The bus an `AudioComponent` gets when this sound is assigned to it in the editor; null keeps its bus. */
    val defaultBus: BusId? = null,
    /**
     * Loop region in seconds, used only while the sound loops: it plays from 0 (the intro), then repeats
     * `[loopStart, loopEnd)`. [loopEnd] 0 means the end of the file.
     */
    val loopStart: Float = 0f,
    val loopEnd: Float = 0f,
) {
    val hasLoopRegion: Boolean get() = loopStart > 0f || loopEnd > 0f

    /** True when [loopEnd] is set but not after [loopStart] (the region is then ignored). */
    val invalidLoopRegion: Boolean get() = loopEnd > 0f && loopEnd <= loopStart

    /** Negative or non-finite times become 0; an end that is not after the start becomes "end of file". */
    fun sanitized(): SoundImportSettings {
        val start = loopStart.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
        val end = loopEnd.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
        return copy(loopStart = start, loopEnd = if (end > start) end else 0f)
    }

    /**
     * The loop region in frames for a sound of [sampleRate] Hz and [totalFrames] frames (null for a stream, whose
     * length is unknown). Null when there is no region or it is empty.
     */
    fun loopFrames(sampleRate: Int, totalFrames: Long?): LoopFrames? {
        val s = sanitized()
        if (!s.hasLoopRegion || sampleRate <= 0) return null
        var start = (s.loopStart.toDouble() * sampleRate).roundToLong()
        var end = if (s.loopEnd > 0f) (s.loopEnd.toDouble() * sampleRate).roundToLong() else totalFrames ?: Long.MAX_VALUE
        if (totalFrames != null) {
            start = start.coerceAtMost(totalFrames)
            end = end.coerceAtMost(totalFrames)
        }
        return if (end - start < 1) null else LoopFrames(start, end)
    }

    /** The `sound.*` sidecar keys (all of them, so the sidecar shows what is used). */
    fun toSettings(): Map<String, String> {
        val s = sanitized()
        return mapOf(
            SOUND_STREAM_MODE_KEY to s.streamMode.name,
            SOUND_DEFAULT_BUS_KEY to (s.defaultBus?.name ?: ""),
            SOUND_LOOP_START_KEY to s.loopStart.toString(),
            SOUND_LOOP_END_KEY to s.loopEnd.toString(),
        )
    }

    /** [meta] with these settings written over its sound keys; the GUID and other keys are kept. */
    fun applyTo(meta: AssetMeta): AssetMeta = meta.copy(settings = meta.settings + toSettings())
}

const val SOUND_STREAM_MODE_KEY = "sound.streamMode"
const val SOUND_DEFAULT_BUS_KEY = "sound.defaultBus"
const val SOUND_LOOP_START_KEY = "sound.loopStart"
const val SOUND_LOOP_END_KEY = "sound.loopEnd"

val SOUND_EXTENSIONS = setOf("wav", "ogg", "mp3")

fun isSoundFile(file: File): Boolean = file.extension.lowercase() in SOUND_EXTENSIONS

/** Missing or unreadable values fall back to the defaults. */
fun soundImportSettingsOf(settings: Map<String, String>) = SoundImportSettings(
    streamMode = enumOf<StreamMode>(settings[SOUND_STREAM_MODE_KEY]) ?: StreamMode.AUTO,
    defaultBus = enumOf<BusId>(settings[SOUND_DEFAULT_BUS_KEY]),
    loopStart = settings[SOUND_LOOP_START_KEY]?.toFloatOrNull() ?: 0f,
    loopEnd = settings[SOUND_LOOP_END_KEY]?.toFloatOrNull() ?: 0f,
).sanitized()

/** The settings in [sound]'s sidecar; the defaults when it has none. */
fun readSoundImportSettings(sound: File): SoundImportSettings = soundImportSettingsOf(AssetMeta.read(sound)?.settings.orEmpty())

private inline fun <reified E : Enum<E>> enumOf(value: String?): E? =
    value?.let { v -> enumValues<E>().firstOrNull { it.name.equals(v, ignoreCase = true) } }

/**
 * [SoundImportSettings] by local sound path, read again only when the sidecar changes on disk, so a setting saved in
 * the editor applies from the next play without a sidecar read on every play.
 */
class SoundImportSettingsCache(
    private val read: (File) -> SoundImportSettings = ::readSoundImportSettings,
    private val stamp: (File) -> Long = { AssetMeta.sidecarOf(it).lastModified() },
) {
    private val cache = HashMap<String, Pair<Long, SoundImportSettings>>()

    fun get(path: String): SoundImportSettings {
        if (path.isBlank()) return SoundImportSettings()
        val file = File(path)
        val modified = stamp(file)
        cache[path]?.let { (at, settings) -> if (at == modified) return settings }
        return read(file).also { cache[path] = modified to it }
    }
}
