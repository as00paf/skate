package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.FOOT_IK_RUNTIME_FIELDS
import com.pafoid.skate.engine.ecs.components.FootIkComponent
import com.pafoid.skate.engine.gameplay.ik.FootIkLeg
import com.pafoid.skate.engine.core.StringManager

private const val FOOT_IK = "component.FootIkComponent"

/**
 * FootIkComponent inspector (GPL-40g = ANI-34): the generic rows edit the tuning live (weight, ramp, when to apply,
 * legs, probes, pelvis, debug view); then what foot IK does this frame, read-only: the applied weight, the speed, the
 * pelvis drop and, per leg, the bones it resolved to, whether ground was found and the foot's offset and weight.
 */
fun FootIkComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    reflectedImgui(engine, skip = FOOT_IK_RUNTIME_FIELDS)

    sectionHeader(strings.getString("$FOOT_IK.runtime"))
    Tooltips.showIfPresent(strings, "$FOOT_IK.runtime${Tooltips.SUFFIX}")
    readOnly(strings, "appliedWeight", "%.2f".format(appliedWeight))
    readOnly(strings, "speed", "%.2f m/s".format(speed))
    readOnly(strings, "frozen", strings.getString(if (frozen) "$FOOT_IK.frozen.yes" else "$FOOT_IK.frozen.no"))
    readOnly(strings, "pelvis", footIkPelvisText(strings, resolvedPelvis, pelvisOffset))
    legStates.forEachIndexed { i, leg ->
        inspectorRow(strings, "footIk.leg.$i", "$FOOT_IK.leg") { wrappedHint(footIkLegText(strings, i, leg)) }
    }
}

/** "Hips, -3.0 cm", or the missing-bone note. */
internal fun footIkPelvisText(strings: StringManager, bone: String?, offset: Float): String =
    bone?.let { strings.getString("$FOOT_IK.pelvis.value", it, offset * 100f) } ?: strings.getString("$FOOT_IK.bone.missing")

/** "1: LeftUpLeg > LeftLeg > LeftFoot, ground +5.0 cm, weight 1.00", or why the leg does nothing. */
internal fun footIkLegText(strings: StringManager, index: Int, leg: FootIkLeg): String {
    val bones = leg.resolved ?: return strings.getString("$FOOT_IK.leg.unresolved", index + 1)
    val chain = "${bones.rootBone} > ${bones.midBone} > ${bones.endBone}"
    return if (leg.valid) strings.getString("$FOOT_IK.leg.value", index + 1, chain, leg.offset * 100f, leg.weight)
    else strings.getString("$FOOT_IK.leg.noGround", index + 1, chain, leg.weight)
}

private fun readOnly(strings: StringManager, field: String, value: String) {
    inspectorRow(strings, "footIk.$field", "$FOOT_IK.$field") { wrappedHint(value) }
}
