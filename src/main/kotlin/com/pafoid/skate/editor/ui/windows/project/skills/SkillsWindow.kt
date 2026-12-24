package com.pafoid.skate.editor.ui.windows.project.skills

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.project.DefinitionFields
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import imgui.ImGui
import imgui.flag.ImGuiCond
import imgui.flag.ImGuiWindowFlags
import kotlinx.serialization.json.Json

class SkillsWindow(
    private val engine: Engine,
    private val hasProject: () -> Boolean = { true },
    private val skills: () -> SkillService,
) : EditorWindow(NAME) {
    private val strings = engine.stringManager
    private val fields = DefinitionFields(strings, "skill_editor")
    private val grid = SkillGrid(strings)
    private val form = SkillForm(strings, fields)
    private val progress = SkillProgressPanel(strings, fields)
    private val treePanel = SkillTreePanel(strings, fields)
    private val treeTabs = SkillTreeTabs()

    private var selectedSkill: String? = null
    private var refusal: String? = null

    override val icon: String = Icons.SITEMAP
    override val relatedWindows: List<String> = listOf("window.quests", "window.console")

    override fun imgui() {
        ImGui.setNextWindowSize(FIRST_WIDTH, FIRST_HEIGHT, ImGuiCond.FirstUseEver)
        if (beginWindow(strings)) {
            header(strings)
            if (!hasProject()) EmptyState.noProject(strings) else loaded()
        }
        ImGui.end()
    }

    private fun loaded() {
        val service = try {
            skills()
        } catch (e: OpFailure) {
            MImGui.wrappedText(e.message.orEmpty())
            return
        }
        content(service)
    }

    private fun content(service: SkillService) {
        toolbar(service.set)
        val set = service.set
        ImGui.pushTextWrapPos(0f)
        refusal?.let(MImGui::errorText)
        set.warnings(quests = engine.quests.all.map { it.id }.toSet()).forEach(MImGui::warningText)
        ImGui.popTextWrapPos()
        if (set.trees.isEmpty()) {
            ImGui.textDisabled(strings.getString("skill_editor.empty"))
            return
        }
        val tree = treeTabs.draw(set) ?: return
        val skill = set.skills.firstOrNull { it.id == selectedSkill && it.tree == tree.id }
        val em = ImGui.getFontSize().toFloat()
        val width = ImGui.getContentRegionAvailX()
        val sideBySide = width >= em * SIDE_BY_SIDE_EMS
        val formWidth = if (sideBySide) (width * FORM_SHARE).coerceIn(em * MIN_FORM_EMS, em * MAX_FORM_EMS) else 0f
        val gridWidth = if (sideBySide) width - formWidth - ImGui.getStyle().itemSpacingX else 0f
        val gridHeight = if (sideBySide) 0f else ImGui.getContentRegionAvailY() * STACKED_GRID_SHARE
        ImGui.beginChild("##skill_grid", gridWidth, gridHeight, true, ImGuiWindowFlags.HorizontalScrollbar)
        val event = grid.draw(service, progress.profile, tree.id, skill?.id)
        ImGui.endChild()
        if (sideBySide) ImGui.sameLine()
        ImGui.beginChild("##skill_form", 0f, 0f, true)
        ImGui.pushItemWidth(ImGui.getContentRegionAvailX() * INPUT_SHARE)
        panel(service, tree, skill)
        ImGui.popItemWidth()
        ImGui.endChild()
        event?.let { handle(set, tree, it) }
    }

    private fun toolbar(set: SkillSet) {
        if (strings.tipped(ImGui.button(strings.label("skill_editor.tree.add")), "skill_editor.tree.add")) {
            val added = SkillEdits.addTree(set)
            if (define(added)) treeTabs.select(added.trees.last().id)
        }
        val tree = set.trees.firstOrNull { it.id == treeTabs.selected } ?: return
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("skill_editor.skill.add")), "skill_editor.skill.add")) {
            addSkill(SkillEdits.addSkill(set, tree.id))
        }
    }

    private fun panel(service: SkillService, tree: SkillTree, skill: SkillDefinition?) {
        val set = service.set
        if (!ImGui.beginTabBar("##skill_panel")) return
        tab("skill_editor.section.skill") { skillForm(set, skill) }
        tab("skill_editor.section.progress") { progress.draw(service, skill) }
        tab("skill_editor.section.tree") { treePanel.tree(set, tree, ::define)?.let(treeTabs::select) }
        tab("skill_editor.section.levels") { treePanel.levels(set, ::define) }
        ImGui.endTabBar()
    }

    private fun skillForm(set: SkillSet, skill: SkillDefinition?) {
        if (skill == null) {
            MImGui.wrappedText(strings.getString("skill_editor.nothing_selected"))
            return
        }
        form.draw(set, skill) { change ->
            if (define(SkillEdits.updateSkill(set, skill.id, change))) selectedSkill = change.id
        }
        ImGui.separator()
        if (strings.tipped(ImGui.button(strings.label("skill_editor.skill.remove")), "skill_editor.skill.remove")) {
            define(SkillEdits.removeSkill(set, skill.id))
        }
    }

    private fun handle(set: SkillSet, tree: SkillTree, event: SkillGridEvent) {
        when (event) {
            is SkillGridEvent.Select -> selectedSkill = event.skill
            is SkillGridEvent.Move -> {
                selectedSkill = event.skill
                define(SkillEdits.move(set, event.skill, event.to))
            }
            is SkillGridEvent.Add -> addSkill(SkillEdits.addSkill(set, tree.id, event.at))
        }
    }

    private fun addSkill(added: SkillSet) {
        if (define(added)) selectedSkill = added.skills.last().id
    }

    private fun tab(key: String, body: () -> Unit) {
        val open = ImGui.beginTabItem(strings.label(key))
        UiProbe.item(key, strings.getString(key), value = if (open) "open" else "closed")
        if (!open) return
        body()
        ImGui.endTabItem()
    }

    internal fun define(set: SkillSet): Boolean {
        val result = EditorViews.run(SkillOps.define, Json.encodeToJsonElement(SkillSet.serializer(), set))
        refusal = (result as? OpResult.Failed)?.message
        return result is OpResult.Ok
    }

    companion object {
        const val NAME = "window.skills"
        private const val FIRST_WIDTH = 960f
        private const val FIRST_HEIGHT = 560f
        private const val SIDE_BY_SIDE_EMS = 44f
        private const val FORM_SHARE = 0.38f
        private const val MIN_FORM_EMS = 20f
        private const val MAX_FORM_EMS = 34f
        private const val INPUT_SHARE = 0.55f
        private const val STACKED_GRID_SHARE = 0.45f
    }
}
