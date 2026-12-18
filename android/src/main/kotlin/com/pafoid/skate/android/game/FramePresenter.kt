package com.pafoid.skate.android.game

import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget

/**
 * Puts the scene frame on the surface's back buffer, as the desktop's `GameMain` does. With a FIXED aspect the
 * project's [DisplaySettings] give a [view] smaller than the [window]: the back buffer is cleared to the bar colour,
 * then the frame goes in [view]. Otherwise (or with an empty [view]) the frame fills the back buffer.
 */
internal class FramePresenter(display: DisplaySettings) {
    private val bars = ClearValues(color = display.barRgba())
    private var presentRect = IntRect(0, 0, 0, 0)

    fun present(commands: RhiCommandList, frame: RhiRenderTarget, window: IntRect, view: IntRect) {
        if (view.isEmpty || view == window) {
            presentRect = GameView.presentRect(frame.width, frame.height, presentRect)
            commands.blit(frame, null, dstRect = presentRect, filter = Filter.LINEAR)
            return
        }
        commands.beginPass(null, clear = bars, viewport = window)
        commands.endPass()
        commands.blit(frame, null, dstRect = view, filter = Filter.LINEAR)
    }
}
