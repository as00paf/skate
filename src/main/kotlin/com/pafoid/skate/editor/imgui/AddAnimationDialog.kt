package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.operations.AnimationOps.ClipOffer
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import imgui.ImGui
import java.io.File

class AnimationChoice {
    class Request(val target: GameObject, val offers: List<ClipOffer>) {
        var selected: ClipOffer = offers.first()
    }

    var pending: Request? = null
        private set

    fun request(target: GameObject, offers: List<ClipOffer>) {
        pending = Request(target, offers)
    }

    fun confirm() {
        val request = pending ?: return
        pending = null
        val offer = request.selected
        EditorViews.objects.applyClip(offer.clip, request.target, skipMissingBones = offer.missingBones.isNotEmpty())
    }

    fun cancel() {
        pending = null
    }
}

class AddAnimationDialog(
    strings: StringManager,
    private val choice: AnimationChoice,
) : EditorModal(strings, Icons.FILM) {
    override val titleKey = "dialog.add_animation.title"

    override val wantsOpen: Boolean get() = choice.pending != null

    override fun content() {
        val request = choice.pending ?: return ImGui.closeCurrentPopup()
        ImGui.pushTextWrapPos(ImGui.getFontSize() * WRAP_EMS)
        if (request.offers.size > 1) clipList(request)
        val offer = request.selected
        if (offer.missingBones.isNotEmpty()) {
            val (name, missing) = request.target.name to offer.missingBones.size
            ImGui.textWrapped(strings.getString("dialog.add_animation.missing", name, missing, offer.clip.name))
            ImGui.spacing()
            ImGui.textDisabled(offer.missingBones.joinToString())
        }
        ImGui.popTextWrapPos()
    }

    private fun clipList(request: AnimationChoice.Request) {
        val file = File(request.selected.clip.path).name
        ImGui.textWrapped(strings.getString("dialog.add_animation.choose", file, request.target.name))
        ImGui.spacing()
        val rows = request.offers.size.coerceAtMost(MAX_ROWS)
        val height = rows * ImGui.getTextLineHeightWithSpacing() + ImGui.getStyle().windowPaddingY * 2
        if (ImGui.beginChild("##clips", ImGui.getFontSize() * WRAP_EMS, height, true)) {
            request.offers.forEach { offer ->
                val clip = offer.clip
                val label = "${clip.name} (${"%.2f".format(clip.duration)}s)###clip:${clip.name}"
                if (ImGui.selectable(label, offer === request.selected)) request.selected = offer
                UiProbe.item(null, clip.name)
            }
        }
        ImGui.endChild()
        ImGui.spacing()
    }

    override fun buttons(): List<FooterButton> {
        val without = choice.pending?.selected?.missingBones.orEmpty().isNotEmpty()
        val add = if (without) "dialog.add_animation.add_without" else "dialog.add_animation.add"
        return listOf(
            FooterButton("btn.cancel", FooterButton.Role.CANCEL) { choice.cancel() },
            FooterButton(add, FooterButton.Role.PRIMARY) { choice.confirm() },
        )
    }

    private companion object {
        const val WRAP_EMS = 28f
        const val MAX_ROWS = 10
    }
}
