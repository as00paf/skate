package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.net.PredictionModels
import imgui.ImGui

/**
 * The picker half of a prediction model reference (NET-09): a combo listing the ids registered in [PredictionModels],
 * and an "unknown model" flag. It only reports the chosen id through `onPick`, like [InputActionRefPicker].
 */
object PredictionModelRefPicker {

    /** Draws the combo on the current line; [id] must be unique in the window. */
    fun combo(engine: Engine, id: String, current: String?, onPick: (String?) -> Unit) {
        val strings = engine.stringManager
        ImGui.setNextItemWidth(-1f)
        if (!ImGui.beginCombo("##pick.$id", strings.getString("inspector.prediction_model_ref.pick"))) return
        if (ImGui.selectable("${strings.getString("inspector.prediction_model_ref.none")}##none.$id", current.isNullOrEmpty())) onPick(null)
        val ids = PredictionModels.ids()
        if (ids.isEmpty()) ImGui.textDisabled(strings.getString("inspector.prediction_model_ref.empty"))
        ids.forEach { model -> if (ImGui.selectable("$model##$id.$model", model == current)) onPick(model) }
        ImGui.endCombo()
    }

    /** The orange flag under a field whose [current] id is not a registered model. */
    fun flag(engine: Engine, current: String?) {
        if (!PredictionModelRefs.isUnknown(current, PredictionModels.ids())) return
        ImGui.pushTextWrapPos(0f)
        ImGui.textColored(1f, 0.6f, 0.2f, 1f, engine.stringManager.getString("inspector.prediction_model_ref.unknown", current.orEmpty()))
        ImGui.popTextWrapPos()
    }
}
