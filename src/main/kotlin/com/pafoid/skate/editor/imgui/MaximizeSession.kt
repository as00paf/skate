package com.pafoid.skate.editor.imgui

object MaximizeSession {
    const val HOST_ID_SUFFIX = ".maximized"

    const val VIEWPORT_WINDOW = "window.game_viewport"

    data class Request(val window: String?, val mode: MaximizeMode?) {
        val isRestore: Boolean get() = window == null
    }

    data class Area(val x: Float, val y: Float, val width: Float, val height: Float)

    @Volatile
    var model: WindowMaximize? = null

    @Volatile
    var defaultMode: () -> MaximizeMode = { MaximizeMode.FULL_EDITOR }

    @Volatile
    var hostArea: Area? = null

    @Volatile
    var focused: String? = null

    private val requests = ArrayList<Request>()

    fun canMaximize(window: EditorWindow): Boolean =
        !window.isDialog && window.name != VIEWPORT_WINDOW && DefaultDockLayout.zoneOf(window.name) != null

    fun isMaximized(window: String): Boolean = model?.isMaximized(window) == true

    fun drawsWhileMaximized(window: EditorWindow, full: String?): Boolean =
        full == null || window.name == full || window.isDialog

    fun fullEditorArea(window: String): Area? = if (model?.fullEditorWindow == window) hostArea else null

    @Synchronized
    fun request(window: String, mode: MaximizeMode = defaultMode()) {
        requests += Request(window, mode)
    }

    @Synchronized
    fun requestRestore() {
        requests += Request(null, null)
    }

    @Synchronized
    fun drain(): List<Request> = requests.toList().also { requests.clear() }

    fun apply(model: WindowMaximize, requests: List<Request>) {
        for (r in requests) {
            if (r.isRestore) model.restore() else model.toggle(r.window!!, r.mode ?: defaultMode())
        }
    }

    @Synchronized
    fun reset() {
        model = null
        hostArea = null
        focused = null
        requests.clear()
        defaultMode = { MaximizeMode.FULL_EDITOR }
    }
}
