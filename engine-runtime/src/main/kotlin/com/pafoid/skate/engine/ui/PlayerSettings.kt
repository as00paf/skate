package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.audio.BusId

/**
 * The player's volumes, frame rate, display mode and game options: the one place that reads, applies and saves them,
 * shared by the pause menu and the scripts' `ctx.game`. Choices go to [store]; without one they last for the session.
 */
class PlayerSettings(
    private val options: GameOptions = GameOptions(),
    private val store: () -> GameSettingsStore? = { null },
    /** The volume being played; null where there is no audio (a headless run), which then reads the saved one. */
    private val volume: () -> Float? = { null },
    private val setVolume: (Float) -> Unit = {},
    private val applyBusVolume: (BusId, Float) -> Unit = { _, _ -> },
) {
    private val sessionOptions = HashMap<String, String>()
    private var sessionVolume: Float? = null
    private val sessionBusVolumes = HashMap<BusId, Float>()

    /** 0 to 1; a change is applied at once and saved. */
    var masterVolume: Float
        get() = volume() ?: (store()?.settings?.masterVolume ?: sessionVolume ?: 1f).coerceIn(0f, 1f)
        set(value) {
            val level = value.coerceIn(0f, 1f)
            setVolume(level)
            sessionVolume = level
            store()?.takeIf { it.settings.masterVolume != level }?.update { it.copy(masterVolume = level) }
        }

    /**
     * The player's volume of a [bus] under the master, 0 to 1, on top of the project's mix: 1, the mix as the project
     * has it, until the player changes it.
     */
    fun busVolume(bus: BusId): Float =
        ((store()?.settings?.busVolumes ?: sessionBusVolumes)[bus] ?: 1f).coerceIn(0f, 1f)

    /** Applied at once and saved. */
    fun setBusVolume(bus: BusId, value: Float) {
        val level = value.coerceIn(0f, 1f)
        applyBusVolume(bus, level)
        sessionBusVolumes[bus] = level
        store()?.takeIf { it.settings.busVolumes[bus] != level }?.update {
            it.copy(busVolumes = it.busVolumes + (bus to level))
        }
    }

    /** Leaves the master alone while the player never chose one, so the game's own level stays. */
    fun applySavedVolumes() {
        store()?.settings?.masterVolume?.let { setVolume(it.coerceIn(0f, 1f)) }
        for (bus in BusId.entries) if (bus != BusId.MASTER) applyBusVolume(bus, busVolume(bus))
    }

    /** The choices of [frameRate]. */
    val frameRates: List<String> get() = options[FrameRateOption.OPTION_ID]?.values ?: FrameRateOption.VALUES

    /** One of [frameRates] ([FrameRateOption]); another value is ignored. */
    var frameRate: String
        get() = read(FrameRateOption.OPTION_ID, frameRates, FrameRateOption.PROJECT)
        set(value) {
            if (value in frameRates) write(FrameRateOption.OPTION_ID, value)
        }

    /**
     * The saved [FullscreenOption] choice. Where the host has no window to switch (editor Play, a headless run) it is
     * only saved, and false until chosen.
     */
    var fullscreen: Boolean
        get() = read(FullscreenOption.OPTION_ID, FullscreenOption.VALUES, FullscreenOption.WINDOWED).toBoolean()
        set(value) = write(FullscreenOption.OPTION_ID, value.toString())

    /** The current value of [option]: saved in the settings, else chosen this session, else its default. */
    fun valueOf(option: GameOption): String = option.valid(saved(option.id))

    /** Saves [values], then applies them. */
    fun choose(values: Map<GameOption, String>) {
        save(values.mapKeys { it.key.id })
        values.forEach { (option, value) -> option.apply(value) }
    }

    private fun saved(id: String): String? = store()?.settings?.options?.get(id) ?: sessionOptions[id]

    private fun save(values: Map<String, String>) {
        sessionOptions += values
        val store = store() ?: return
        if (values.any { (id, value) -> store.settings.options[id] != value }) {
            store.update { it.copy(options = it.options + values) }
        }
    }

    private fun read(id: String, values: List<String>, fallback: String): String =
        options[id]?.let(::valueOf) ?: saved(id)?.takeIf { it in values } ?: fallback

    private fun write(id: String, value: String) {
        val option = options[id]
        if (option != null) choose(mapOf(option to value)) else save(mapOf(id to value))
    }
}
