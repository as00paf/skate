package com.pafoid.skate.editor.ui.windows.search

object PalettePopup {
    fun closesOnFocusLoss(framesOpen: Int, focused: Boolean, popupOpen: Boolean): Boolean =
        framesOpen > 0 && !focused && !popupOpen
}
