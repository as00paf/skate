package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.LoadingEvent
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.loading.LoadingScreenState
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class LoadingScreen(
    eventSystem: EventSystem,
    strings: StringManager,
    private val clock: () -> Long = System::currentTimeMillis,
) : EditorModal(strings, Icons.HOURGLASS_HALF, minWidth = 420f) {
    val state = LoadingScreenState()

    private var shownTitleKey = FALLBACK_TITLE

    init {
        eventSystem.subscribe<LoadingEvent.Started>(::onEvent)
        eventSystem.subscribe<LoadingEvent.Progressed>(::onEvent)
        eventSystem.subscribe<LoadingEvent.Finished>(::onEvent)
    }

    private fun onEvent(event: LoadingEvent) {
        state.apply(event, clock())
        state.titleKey?.let { shownTitleKey = it }
    }

    override val titleKey: String get() = shownTitleKey

    override val wantsOpen: Boolean get() = state.isVisible(clock())

    fun draw() {
        val visible = wantsOpen
        if (visible) ModalPriority.holder = this else if (ModalPriority.holder === this) ModalPriority.holder = null
        render()
    }

    override fun content() {
        if (!state.isActive) {
            ImGui.closeCurrentPopup()
            return
        }
        if (state.detail.isNotBlank()) ImGui.text(state.detail)
        ImGui.spacing()
        ImGui.progressBar(state.fraction, -1f, 0f, "${(state.fraction * 100).toInt()}%")
        state.stepKey?.let { key ->
            val step = strings.getString(key)
            ImGui.textDisabled(if (state.stepDetail.isBlank()) step else "$step: ${state.stepDetail}")
        }
        ImGui.textDisabled(strings.getString("loading.elapsed", "%.1f".format(state.elapsedSeconds(clock()))))
    }

    override fun buttons(): List<FooterButton> = emptyList()

    private companion object {
        const val FALLBACK_TITLE = "loading.title"
    }
}
