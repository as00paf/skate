package com.pafoid.skate.engine.platform.host

/**
 * A scripted [PlatformHost] for tests (ECS-50): [run] plays [events] in order, timing frames with its own clock, then
 * closes. A [requestClose] stops it before the next event.
 */
class FakePlatformHost(
    var surface: SurfaceSize = SurfaceSize(1280, 720),
    var pointerArea: SurfaceSize = surface,
) : PlatformHost {
    sealed interface Event {
        /** A frame [seconds] after the previous event. */
        data class Frame(val seconds: Double) : Event
        data object Pause : Event
        data object Resume : Event
        data object Back : Event
        /** Changes the surface (rotation, resize) before the next event. */
        data class Resize(val surface: SurfaceSize, val pointerArea: SurfaceSize = surface) : Event
    }

    val events = mutableListOf<Event>()
    var now = 0.0
    var closeRequested = false
        private set
    var ran = false
        private set

    override fun time(): Double = now

    override fun surfaceSize(): SurfaceSize = surface

    override fun pointerAreaSize(): SurfaceSize = pointerArea

    override fun run(app: HostApp) {
        ran = true
        val clock = FrameClock(::time)
        var first = true
        for (event in events) {
            if (closeRequested) break
            when (event) {
                is Event.Frame -> {
                    now += event.seconds
                    val dt = clock.tick()
                    app.frame(if (first) 0f else dt)
                    first = false
                }
                Event.Pause -> app.paused()
                Event.Resume -> app.resumed()
                Event.Back -> app.backPressed()
                is Event.Resize -> { surface = event.surface; pointerArea = event.pointerArea }
            }
        }
        app.closing()
    }

    override fun requestClose() {
        closeRequested = true
    }
}
