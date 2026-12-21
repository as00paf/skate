package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.net.NET_INPUT_REDUNDANCY_RANGE
import com.pafoid.skate.engine.net.NET_INTERPOLATION_DELAY_RANGE_MS
import com.pafoid.skate.engine.net.NET_LAG_COMPENSATION_RANGE_MS
import com.pafoid.skate.engine.net.NET_MAX_OWNER_JUMP_RANGE
import com.pafoid.skate.engine.net.NET_MAX_OWNER_SPEED_RANGE
import com.pafoid.skate.engine.net.NET_MAX_PLAYERS_RANGE
import com.pafoid.skate.engine.net.NET_MAX_PREDICTION_RANGE_MS
import com.pafoid.skate.engine.net.NET_PORT_RANGE
import com.pafoid.skate.engine.net.NET_TICK_RATE_RANGE
import com.pafoid.skate.engine.net.NetConfig
import com.pafoid.skate.engine.net.NetTransportMode
import com.pafoid.skate.engine.net.snapshotRateChoices
import com.pafoid.skate.engine.net.withInputRedundancy
import com.pafoid.skate.engine.net.withInterpolationDelayMs
import com.pafoid.skate.engine.net.withLagCompensationMs
import com.pafoid.skate.engine.net.withMaxOwnerJump
import com.pafoid.skate.engine.net.withMaxOwnerSpeed
import com.pafoid.skate.engine.net.withMaxPlayers
import com.pafoid.skate.engine.net.withMaxPredictionMs
import com.pafoid.skate.engine.net.withNetActions
import com.pafoid.skate.engine.net.withPort
import com.pafoid.skate.engine.net.withSnapshotRate
import com.pafoid.skate.engine.net.withTickRate
import com.pafoid.skate.engine.platform.LobbyVisibility
import imgui.ImGui
import imgui.type.ImFloat
import imgui.type.ImInt
import imgui.type.ImString

class NetworkSettingsPanel(
    private val strings: StringManager,
    private val eventSystem: EventSystem,
    private val config: () -> NetConfig?,
) {
    private val drafts = NetSliderDrafts()
    private val portValue = ImInt()
    private val floatValue = ImFloat()
    private val actionsText = ImString(NET_ACTIONS_TEXT_LIMIT)
    private var editingActions = false
    private var editingFloat: NetFloatRow? = null

    fun render() {
        val current = config() ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.network.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        MImGui.labeledSeparator(strings.getString("settings.project.network.timing"))
        renderSlider(current, NetSettingRow.TICK_RATE)
        renderSnapshotRate(current)
        renderSlider(current, NetSettingRow.INTERPOLATION_DELAY)
        MImGui.labeledSeparator(strings.getString("settings.project.network.session"))
        renderSlider(current, NetSettingRow.MAX_PLAYERS)
        renderSlider(current, NetSettingRow.LAG_COMPENSATION)
        renderSlider(current, NetSettingRow.INPUT_REDUNDANCY)
        renderSlider(current, NetSettingRow.MAX_PREDICTION)
        MImGui.labeledSeparator(strings.getString("settings.project.network.authority"))
        NetFloatRow.entries.forEach { renderFloat(current, it) }
        renderNetActions(current)
        MImGui.labeledSeparator(strings.getString("settings.project.network.connection"))
        renderTransport(current)
        renderSlider(current, NetSettingRow.PORT)
        renderLobbyVisibility(current)
        ImGui.spacing()
        MImGui.textDisabled(strings.getString(
            "settings.project.network.summary",
            current.snapshotIntervalTicks, current.interpolationDelayTicks, current.maxPendingInputs,
        ))
        ImGui.spacing()
        if (strings.tipped(ImGui.button(strings.label("settings.project.network.reset")), "settings.project.network.reset")) {
            publish(NetConfig())
        }
        MImGui.propertyRowReadOnly(
            strings.getString("settings.project.network.protocol"), current.protocolVersion.toString(),
            strings.getString("settings.project.network.protocol.desc"),
        )
    }

    private fun publish(next: NetConfig) = eventSystem.publish(ProjectEvent.SetNetConfigRequested(next))

    private fun renderSlider(current: NetConfig, row: NetSettingRow) {
        val key = "settings.project.network.${row.key}"
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc"), onReset = { publish(row.reset(current)) }) {
            val value = drafts.buffer(row, current)
            if (row == NetSettingRow.PORT) {
                portValue.set(value[0])
                ImGui.inputInt("##net_${row.key}", portValue, 0, 0)
                value[0] = portValue.get()
            } else {
                ImGui.sliderInt("##net_${row.key}", value, row.range.first, row.range.last)
            }
            drafts.track(row, ImGui.isItemActive())
            if (ImGui.isItemDeactivatedAfterEdit()) publish(row.set(current, value[0]))
        }
    }

    private fun renderFloat(current: NetConfig, row: NetFloatRow) {
        val key = "settings.project.network.${row.key}"
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc"), onReset = { publish(row.set(current, row.get(NetConfig()))) }) {
            if (editingFloat != row) floatValue.set(row.get(current))
            ImGui.inputFloat("##net_${row.key}", floatValue, 0f, 0f, "%.1f")
            if (ImGui.isItemActive()) editingFloat = row else if (editingFloat == row) editingFloat = null
            if (ImGui.isItemDeactivatedAfterEdit()) publish(row.set(current, floatValue.get()))
        }
    }

    private fun renderNetActions(current: NetConfig) {
        val key = "settings.project.network.net_actions"
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc"), onReset = { publish(current.withNetActions(NetConfig().netActions)) }) {
            if (!editingActions) actionsText.set(formatNetActions(current.netActions))
            ImGui.inputText("##net_actions", actionsText)
            editingActions = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) publish(current.withNetActions(parseNetActions(actionsText.get())))
        }
    }

    private fun renderTransport(current: NetConfig) {
        val key = "settings.project.network.transport"
        val label = { mode: NetTransportMode -> strings.getString("$key.${mode.name.lowercase()}") }
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc"), onReset = { publish(current.copy(transport = NetConfig().transport)) }) {
            if (ImGui.beginCombo("##net_transport", label(current.transport))) {
                NetTransportMode.entries.forEach { mode ->
                    if (strings.tipped(ImGui.selectable(label(mode), mode == current.transport), "$key.${mode.name.lowercase()}")) {
                        publish(current.copy(transport = mode))
                    }
                }
                ImGui.endCombo()
            }
        }
    }

    private fun renderLobbyVisibility(current: NetConfig) {
        val key = "settings.project.network.lobby_visibility"
        val label = { visibility: LobbyVisibility -> strings.getString("$key.${visibility.name.lowercase()}") }
        val direct = current.transport == NetTransportMode.DIRECT
        val desc = strings.getString(if (direct) "$key.direct" else "$key.desc")
        MImGui.propertyRow(strings.getString(key), desc, onReset = { publish(current.copy(lobbyVisibility = NetConfig().lobbyVisibility)) }) {
            if (direct) ImGui.beginDisabled()
            if (ImGui.beginCombo("##net_lobby_visibility", label(current.lobbyVisibility))) {
                LobbyVisibility.entries.forEach { visibility ->
                    if (ImGui.selectable(label(visibility), visibility == current.lobbyVisibility)) {
                        publish(current.copy(lobbyVisibility = visibility))
                    }
                }
                ImGui.endCombo()
            }
            if (direct) ImGui.endDisabled()
        }
    }

    private fun renderSnapshotRate(current: NetConfig) {
        val key = "settings.project.network.snapshot_rate"
        val choices = snapshotRateChoices(current.tickRate)
        val label = { rate: Int -> strings.getString("settings.project.network.rate_value", rate) }
        MImGui.propertyRow(strings.getString(key), strings.getString("$key.desc"), onReset = { publish(current.withSnapshotRate(NetConfig().snapshotRate)) }) {
            if (ImGui.beginCombo("##net_snapshot_rate", label(current.snapshotRate))) {
                choices.forEach { rate ->
                    if (ImGui.selectable(label(rate), rate == current.snapshotRate)) publish(current.withSnapshotRate(rate))
                }
                ImGui.endCombo()
            }
        }
    }
}

internal class NetSliderDrafts {
    private val buffers = NetSettingRow.entries.associateWith { IntArray(1) }
    private var editing: NetSettingRow? = null

    fun buffer(row: NetSettingRow, current: NetConfig): IntArray {
        val buffer = buffers.getValue(row)
        if (editing != row) buffer[0] = row.get(current)
        return buffer
    }

    fun track(row: NetSettingRow, active: Boolean) {
        if (active) editing = row else if (editing == row) editing = null
    }
}

/** The panel's numeric rows (sliders, and a field for [PORT]), free of ImGui so the edits are tested: [set] always returns a valid config. */
enum class NetSettingRow(
    val key: String,
    val range: IntRange,
    val get: (NetConfig) -> Int,
    val set: (NetConfig, Int) -> NetConfig,
) {
    TICK_RATE("tick_rate", NET_TICK_RATE_RANGE, NetConfig::tickRate, NetConfig::withTickRate),
    INTERPOLATION_DELAY("interpolation_delay", NET_INTERPOLATION_DELAY_RANGE_MS, NetConfig::interpolationDelayMs, NetConfig::withInterpolationDelayMs),
    MAX_PLAYERS("max_players", NET_MAX_PLAYERS_RANGE, NetConfig::maxPlayers, NetConfig::withMaxPlayers),
    LAG_COMPENSATION("lag_compensation", NET_LAG_COMPENSATION_RANGE_MS, NetConfig::lagCompensationMs, NetConfig::withLagCompensationMs),
    INPUT_REDUNDANCY("input_redundancy", NET_INPUT_REDUNDANCY_RANGE, NetConfig::inputRedundancy, NetConfig::withInputRedundancy),
    MAX_PREDICTION("max_prediction", NET_MAX_PREDICTION_RANGE_MS, NetConfig::maxPredictionMs, NetConfig::withMaxPredictionMs),
    PORT("port", NET_PORT_RANGE, NetConfig::port, NetConfig::withPort);

    fun reset(current: NetConfig): NetConfig = set(current, get(NetConfig()))
}

private const val NET_ACTIONS_TEXT_LIMIT = 2048

internal fun formatNetActions(actions: List<String>): String = actions.joinToString(", ")

internal fun parseNetActions(text: String): List<String> = text.split(',')

/** The panel's decimal rows; [set] always returns a valid config. */
enum class NetFloatRow(
    val key: String,
    val range: ClosedFloatingPointRange<Float>,
    val get: (NetConfig) -> Float,
    val set: (NetConfig, Float) -> NetConfig,
) {
    MAX_OWNER_SPEED(
        "max_owner_speed", NET_MAX_OWNER_SPEED_RANGE, NetConfig::maxOwnerSpeed, NetConfig::withMaxOwnerSpeed,
    ),
    MAX_OWNER_JUMP("max_owner_jump", NET_MAX_OWNER_JUMP_RANGE, NetConfig::maxOwnerJump, NetConfig::withMaxOwnerJump),
}
