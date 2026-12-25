package com.pafoid.skate.editor.imgui

import imgui.ImGui
import imgui.flag.ImGuiKey

internal object NumberFieldFeedback {
    private const val SHOW_SECONDS = 2.0

    private class Rejection(val problem: NumberProblem, val until: Double)

    private val typedLetter = HashSet<Int>()
    private val refused = HashMap<Int, NumberProblem>()
    private val rejections = HashMap<Int, Rejection>()

    fun typed(id: Int, problem: NumberProblem?) {
        if (problem == null) refused.remove(id) else refused[id] = problem
    }

    fun shown(id: Int): NumberProblem? = rejections[id]?.problem

    fun afterField(id: Int) {
        val now = ImGui.getTime()
        if (ImGui.isItemActive() && ImGui.getIO().getWantTextInput() && letterPressed()) typedLetter.add(id)
        if (ImGui.isItemDeactivated()) {
            val onlyLetters = typedLetter.remove(id) && !ImGui.isItemDeactivatedAfterEdit()
            val letter = NumberProblem.NotANumber.takeIf { onlyLetters }
            val problem = refused.remove(id) ?: letter
            if (problem != null && !ImGui.isKeyPressed(ImGuiKey.Escape)) {
                rejections[id] = Rejection(problem, now + SHOW_SECONDS)
            }
        }
        val rejection = rejections[id] ?: return
        if (now > rejection.until) {
            rejections.remove(id)
            return
        }
        val min = ImGui.getItemRectMin()
        val max = ImGui.getItemRectMax()
        ImGui.getWindowDrawList().addRect(min.x, min.y, max.x, max.y, ERROR_COLOR, 3f, 0, 2f)
        MImGui.strings?.let { Tooltips.always(rejection.problem.message(it)) }
    }

    private fun letterPressed(): Boolean {
        if (ImGui.getIO().getKeyCtrl()) return false
        return (0 until 26).any { it != 4 && ImGui.isKeyPressed(ImGuiKey.A + it) }
    }

    private val ERROR_COLOR = ImGui.colorConvertFloat4ToU32(0.9f, 0.2f, 0.2f, 1f)
}
