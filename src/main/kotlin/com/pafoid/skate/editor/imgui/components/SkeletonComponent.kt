package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import imgui.ImGui

fun SkeletonComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    MImGui.row(strings.getString("lbl.skeleton.pose"), "lbl.skeleton.pose") {
        ImGui.textUnformatted(strings.getString("lbl.skeleton.bone_count", pose.skeleton.boneCount))
        Tooltips.showIfPresent(strings, "lbl.skeleton.pose.tooltip")
    }
}
