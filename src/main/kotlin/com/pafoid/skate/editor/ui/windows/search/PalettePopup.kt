package com.pafoid.skate.editor.ui.windows.search

/** When the palette closes by itself (EDT-51 §2.1): it lost focus after its first frame, and none of its popups is open. */
object PalettePopup {
    fun closesOnFocusLoss(framesOpen: Int, focused: Boolean, popupOpen: Boolean): Boolean =
        framesOpen > 0 && !focused && !popupOpen
}
