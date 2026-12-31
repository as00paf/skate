package com.pafoid.skate.templates

import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.listeners.GamepadConstants

internal object ParkourLabTexts {
    const val NEXT = ParkourLabScenarios.NEXT_ACTION
    const val PREVIOUS = "parkour.lab.previous"
    const val OPEN = "parkour.lab.open"
    val groups: List<String> get() = ParkourLab.ROWS.indices.map(ParkourLabScenarios::rowAction) + OPEN
    private const val CATEGORY = "Parkour"

    private val ROW_KEYS = ('1'..'9').map(Char::code) + listOf('0'.code, '-'.code, '='.code)
    private const val PAGE_UP = 266
    private const val PAGE_DOWN = 267

    val actions: List<ProjectAction> = ParkourLab.ROWS.indices.map { r ->
        buttonAction(ParkourLabScenarios.rowAction(r), "Test row ${r + 1}", CATEGORY, listOf(ROW_KEYS[r]), emptyList())
    } + listOf(
        buttonAction(NEXT, "Next test station", CATEGORY, listOf(PAGE_DOWN),
            listOf(GamepadConstants.BUTTON_DPAD_RIGHT)),
        buttonAction(PREVIOUS, "Previous test station", CATEGORY, listOf(PAGE_UP),
            listOf(GamepadConstants.BUTTON_DPAD_LEFT)),
        buttonAction("parkour.lab.next_row", "Next test row", CATEGORY, emptyList(),
            listOf(GamepadConstants.BUTTON_DPAD_UP)),
        buttonAction("parkour.lab.previous_row", "Previous test row", CATEGORY, emptyList(),
            listOf(GamepadConstants.BUTTON_DPAD_DOWN)),
        buttonAction(OPEN, "Test lines, yard, start", CATEGORY, listOf('L'.code), emptyList()),
    )

    val strings: Map<String, TemplateText> = mapOf(
        "row.steps" to TemplateText("%s  Steps", "%s  Marches"),
        "row.slopes" to TemplateText("%s  Slopes and feet", "%s  Pentes et pieds"),
        "row.vault" to TemplateText("%s  Vault", "%s  Saut d'obstacle"),
        "row.walls" to TemplateText("%s  Walls", "%s  Murs"),
        "step" to TemplateText("%s  Step %s m", "%s  Marche %s m"),
        "stairs" to TemplateText("%s  Stairs %s m", "%s  Escalier %s m"),
        "stairs_angled" to TemplateText("%s  Stairs at %s°", "%s  Escalier à %s°"),
        "stairs_turning" to TemplateText("%s  Stairs that turn", "%s  Escalier tournant"),
        "slope" to TemplateText("%s  Slope %s°", "%s  Pente %s°"),
        "slope_across" to TemplateText("%s  Across a slope %s°", "%s  Dévers %s°"),
        "kerb" to TemplateText("%s  One foot on %s m", "%s  Un pied sur %s m"),
        "rubble" to TemplateText("%s  Rubble", "%s  Gravats"),
        "vault_height" to TemplateText("%s  Vault, %s m high", "%s  Saut, %s m de haut"),
        "vault_depth" to TemplateText("%s  Vault, %s m deep", "%s  Saut, %s m de long"),
        "vault_turned" to TemplateText("%s  Vault, turned %s°", "%s  Saut, tourné de %s°"),
        "vault_beam" to TemplateText("%s  Vault, beam %s m above", "%s  Saut, poutre %s m au-dessus"),
        "vault_pit" to TemplateText("%s  Vault, pit %s m deep behind", "%s  Saut, fosse de %s m derrière"),
        "vault_down" to TemplateText("%s  Vault, floor %s m lower behind", "%s  Saut, sol %s m plus bas"),
        "vault_two" to TemplateText("%s  Two vaults, %s m apart", "%s  Deux sauts, à %s m"),
        "wall_height" to TemplateText("%s  Wall %s m", "%s  Mur %s m"),
        "wall_turned" to TemplateText("%s  Wall turned %s°", "%s  Mur tourné de %s°"),
        "wall_thin" to TemplateText("%s  Wall %s m thin", "%s  Mur de %s m d'épaisseur"),
        "wall_sloped" to TemplateText("%s  Top sloped %s°", "%s  Sommet incliné de %s°"),
        "wall_roof" to TemplateText("%s  Roof %s m above", "%s  Toit %s m au-dessus"),
        "line_a" to TemplateText("Line %s, on the ground", "Ligne %s, au sol"),
        "line_b" to TemplateText("Line %s, height and water", "Ligne %s, hauteur et eau"),
        "yard" to TemplateText("%s, every move", "%s, tous les mouvements"),
        "slide" to TemplateText("%s  Slide under %s m", "%s  Glissade sous %s m"),
        "gap" to TemplateText("%s  Jump a gap of %s m", "%s  Sauter %s m de vide"),
        "wall_run" to TemplateText("%s  Run up %s m", "%s  Courir au mur, %s m"),
        "jump_down" to TemplateText("%s  Run off, %s m down, roll", "%s  Courir dans le vide, %s m, roulade"),
        "side_right" to TemplateText("%s  Along the wall on the right, %s m", "%s  Le long du mur à droite, %s m"),
        "side_left" to TemplateText("%s  Along the wall on the left, %s m", "%s  Le long du mur à gauche, %s m"),
        "beam" to TemplateText("%s  Beam %s m wide", "%s  Poutre de %s m"),
        "swing" to TemplateText("%s  Swing over %s m", "%s  Balançoire, %s m de vide"),
        "bars" to TemplateText("%s  Monkey bars over %s m", "%s  Barres, %s m de vide"),
        "dive" to TemplateText("%s  Dive %s m down, swim", "%s  Plonger de %s m, nager"),
        "climb_out" to TemplateText("%s  Climb out, %s m", "%s  Sortir de l'eau, %s m"),
        "expect.flows" to TemplateText("every move follows the last at a run", "tout s'enchaîne en courant"),
        "expect.free" to TemplateText("run about freely", "courez librement"),
        "expect.walks_up" to TemplateText("walks and runs up", "monte en marchant et en courant"),
        "expect.runs_up" to TemplateText("runs up; stops at a walk", "monte en courant ; s'arrête en marchant"),
        "expect.crosses" to TemplateText("walks across", "traverse en marchant"),
        "expect.slides_off" to TemplateText("too steep: slides back", "trop raide : glisse en arrière"),
        "expect.foot_reaches" to TemplateText("both feet stand", "les deux pieds se posent"),
        "expect.foot_hangs" to TemplateText("too low: the left foot hangs", "trop bas : le pied gauche pend"),
        "expect.vaults" to TemplateText("vaults over it", "saute par-dessus"),
        "expect.climbs" to TemplateText("climbs onto it", "grimpe dessus"),
        "expect.climbs_over" to TemplateText("climbs up and drops behind", "grimpe et redescend derrière"),
        "expect.stops_high" to TemplateText("too high: stops", "trop haut : s'arrête"),
        "expect.stops_deep" to TemplateText("too deep: stops", "trop long : s'arrête"),
        "expect.stops_angle" to TemplateText("too steep an angle: stops", "angle trop fermé : s'arrête"),
        "expect.slides_past" to TemplateText(
            "too steep an angle: slides along it", "angle trop fermé : glisse le long",
        ),
        "expect.stops_low" to TemplateText("no headroom: stops", "pas assez de hauteur : s'arrête"),
        "expect.stops_pit" to TemplateText("nowhere to land: stops", "pas de sol derrière : s'arrête"),
        "expect.stops_sloped" to TemplateText("too steep to hold: stops", "sommet trop incliné : s'arrête"),
        "expect.hangs_sloped" to TemplateText(
            "no room on the slope: hangs", "pas de place sur la pente : reste accroché",
        ),
        "expect.hangs_roof" to TemplateText("no headroom: hangs", "pas assez de hauteur : reste accroché"),
    ).mapKeys { "parkour.lab.${it.key}" }
}
