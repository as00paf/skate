package com.pafoid.skate.android.game

import com.pafoid.skate.engine.launcher.GameView
import com.pafoid.skate.engine.project.DisplaySettings
import com.pafoid.skate.engine.render.rhi.ClearValues
import com.pafoid.skate.engine.render.rhi.Filter
import com.pafoid.skate.engine.render.rhi.IntRect
import com.pafoid.skate.engine.render.rhi.RhiCommandList
import com.pafoid.skate.engine.render.rhi.RhiRenderTarget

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
