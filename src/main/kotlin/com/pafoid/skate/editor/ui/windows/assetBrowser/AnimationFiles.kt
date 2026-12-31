package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.animation.edit.SkAnimFormat

object AnimationFiles {
    class Opener(val labelKey: String, val open: () -> Unit)

    fun openerOf(entry: BrowserEntry): Opener? = when {
        AnimatorControllerCatalog.isController(entry.name) ->
            Opener("context.asset_browser.open_controller") { EditorViews.animatorWindow.open(entry.path) }
        SkAnimFormat.isSkAnim(entry.name) && !entry.isEngineOnly ->
            Opener("context.asset_browser.open_animation") { EditorViews.animationClips.open(entry.path) }
        else -> null
    }
}
