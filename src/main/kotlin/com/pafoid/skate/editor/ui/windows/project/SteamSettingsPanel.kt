package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetTransportMode
import com.pafoid.skate.engine.platform.SteamSettings
import com.pafoid.skate.engine.platform.SteamSettingsIssue
import com.pafoid.skate.engine.platform.isValidAchievementId
import com.pafoid.skate.engine.platform.withAchievement
import com.pafoid.skate.engine.platform.withAchievementAdded
import com.pafoid.skate.engine.platform.withAppId
import com.pafoid.skate.engine.platform.withoutAchievement
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.type.ImString

/**
 * Project Settings > Steam (NET-11): turns Steam on, sets the app ID and lists the achievement API names the game
 * unlocks. Networking over Steam follows Project Settings > Network > Transport (NET-10); this panel shows it.
 * Each change publishes [ProjectEvent.SetSteamSettingsRequested] once (text fields on release), one undoable command.
 */
class SteamSettingsPanel(
    private val strings: StringManager,
    private val eventSystem: EventSystem,
    private val settings: () -> Pair<SteamSettings, NetConfig>?,
) {
    private val appIdBuffer = ImString("", APP_ID_CAPACITY)
    private var editingAppId = false
    private val idBuffers = ArrayList<ImString>()
    private val noteBuffers = ArrayList<ImString>()

    /** Field being typed in, as "id3" or "note3"; its buffer is not overwritten from the settings meanwhile. */
    private var editingField: String? = null

    fun render() {
        val (current, network) = settings() ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.steam.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.steam.app"))
        renderApp(current)
        MImGui.propertyRowReadOnly(
            strings.getString("settings.project.steam.networking"),
            networkingSummary(network),
            strings.getString("settings.project.steam.networking.desc"),
        )
        MImGui.labeledSeparator(strings.getString("settings.project.steam.achievements"))
        renderAchievements(current)
        renderIssues(current)
    }

    private fun publish(next: SteamSettings) = eventSystem.publish(ProjectEvent.SetSteamSettingsRequested(next))

    private fun renderApp(current: SteamSettings) {
        val enabledKey = "settings.project.steam.enabled"
        MImGui.propertyRow(strings.getString(enabledKey), strings.getString("$enabledKey.desc")) {
            if (ImGui.checkbox("##steam_enabled", current.enabled)) publish(current.copy(enabled = !current.enabled))
        }
        val appKey = "settings.project.steam.app_id"
        MImGui.propertyRow(strings.getString(appKey), strings.getString("$appKey.desc")) {
            val shown = if (current.appId == 0L) "" else current.appId.toString()
            if (!editingAppId && appIdBuffer.get() != shown) appIdBuffer.set(shown)
            ImGui.inputTextWithHint("##steam_app_id", strings.getString("$appKey.hint"), appIdBuffer, ImGuiInputTextFlags.CharsDecimal)
            editingAppId = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) appIdEdit(current, appIdBuffer.get())?.let(::publish)
        }
    }

    private fun networkingSummary(network: NetConfig): String = when (network.transport) {
        NetTransportMode.AUTO -> strings.getString(
            "settings.project.steam.networking.auto",
            strings.getString("settings.project.network.lobby_visibility.${network.lobbyVisibility.name.lowercase()}"),
            network.maxPlayers,
        )
        NetTransportMode.DIRECT -> strings.getString("settings.project.steam.networking.direct")
    }

    private fun renderAchievements(current: SteamSettings) {
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.steam.achievements.desc"))
        ImGui.popTextWrapPos()
        val list = current.achievements
        while (idBuffers.size < list.size) { idBuffers += ImString("", ID_CAPACITY); noteBuffers += ImString("", NOTE_CAPACITY) }
        if (list.isNotEmpty()) {
            val flags = ImGuiTableFlags.BordersInnerH or ImGuiTableFlags.SizingStretchProp
            if (ImGui.beginTable("##steam_achievements", 3, flags)) {
                ImGui.tableSetupColumn(strings.getString("settings.project.steam.achievement.id"), ImGuiTableColumnFlags.WidthStretch, 1f)
                ImGui.tableSetupColumn(strings.getString("settings.project.steam.achievement.note"), ImGuiTableColumnFlags.WidthStretch, 1.5f)
                ImGui.tableSetupColumn("##remove", ImGuiTableColumnFlags.WidthFixed)
                ImGui.tableHeadersRow()
                list.forEachIndexed { index, achievement ->
                    ImGui.tableNextRow()
                    ImGui.tableSetColumnIndex(0)
                    textField("id$index", idBuffers[index], achievement.id, "settings.project.steam.achievement.id.tooltip") {
                        publish(current.withAchievement(index, it, achievement.note))
                    }
                    if (!isValidAchievementId(achievement.id)) MImGui.warningText(strings.getString("settings.project.steam.achievement.invalid"))
                    ImGui.tableSetColumnIndex(1)
                    textField("note$index", noteBuffers[index], achievement.note, "settings.project.steam.achievement.note.tooltip") {
                        publish(current.withAchievement(index, achievement.id, it))
                    }
                    ImGui.tableSetColumnIndex(2)
                    if (strings.tippedWith(ImGui.button("${Icons.TRASH}##remove_achievement$index"), "settings.project.steam.achievement.remove.tooltip")) {
                        editingField = null
                        publish(current.withoutAchievement(index))
                    }
                }
                ImGui.endTable()
            }
        }
        if (strings.tipped(ImGui.button(strings.label("settings.project.steam.achievement.add")), "settings.project.steam.achievement.add")) {
            publish(current.withAchievementAdded())
        }
    }

    private fun textField(field: String, buffer: ImString, shown: String, tooltipKey: String, commit: (String) -> Unit) {
        if (editingField != field && buffer.get() != shown) buffer.set(shown)
        ImGui.setNextItemWidth(-1f)
        ImGui.inputText("##steam_$field", buffer)
        strings.tippedWith(false, tooltipKey)
        if (ImGui.isItemActive()) editingField = field else if (editingField == field) editingField = null
        if (ImGui.isItemDeactivatedAfterEdit() && buffer.get() != shown) commit(buffer.get())
    }

    private fun renderIssues(current: SteamSettings) {
        val issues = current.issues()
        if (issues.isEmpty()) return
        ImGui.spacing()
        ImGui.pushTextWrapPos(0f)
        issues.forEach { MImGui.warningText(strings.getString(steamIssueKey(it))) }
        ImGui.popTextWrapPos()
    }
}

/**
 * What the App ID field publishes for [text] (EDT-146): blank clears the ID, a whole number sets it; anything else
 * publishes nothing and the field shows the saved ID again. ImGui's decimal filter lets `.`, `+`, `-`, `*` and `/`
 * through, and such a typo ("1.5") used to set the ID to 0 without a word. Null too when nothing changes.
 */
internal fun appIdEdit(current: SteamSettings, text: String): SteamSettings? {
    val t = text.trim()
    if (t.isNotEmpty() && (t.any { !it.isDigit() } || t.toLongOrNull() == null)) return null
    return current.withAppId(t).takeIf { it != current }
}

/** String key of each [SteamSettingsIssue], shown under the panel. */
fun steamIssueKey(issue: SteamSettingsIssue): String = "settings.project.steam.issue.${issue.name.lowercase()}"

private const val APP_ID_CAPACITY = 16
private const val ID_CAPACITY = 128
private const val NOTE_CAPACITY = 256
