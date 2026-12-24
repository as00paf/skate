package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.editor.help.HelpTopics
import com.pafoid.skate.editor.imgui.HamburgerMenuRenderer
import com.pafoid.skate.editor.imgui.MenuAction
import com.pafoid.skate.engine.core.StringManager

class HelpMenuBuilder(
    private val stringManager: StringManager,
    private val aboutModal: AboutModal,
) {
    fun render() = HamburgerMenuRenderer.menu(stringManager, HamburgerMenuModel.HELP, ::action)

    private fun action(id: String): MenuAction? = topicOf(id)?.let { topic -> MenuAction { HelpRouter.open(topic.ifEmpty { null }) } }
        ?: if (id == "about") MenuAction { aboutModal.open() } else null

    companion object {
        fun topicOf(itemId: String): String? = when (itemId) {
            "help_window" -> ""
            "getting_started" -> HelpTopics.GETTING_STARTED
            "shortcuts" -> HelpTopics.SHORTCUTS
            else -> null
        }
    }
}
