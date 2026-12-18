// Feature Showcase: Screen ratios station. The toolbar's "Screen ratios" button shows or hides the station's
// two canvases:
// - "[Ratios] HUD canvas": four corner labels on a canvas with Use safe area on and Max aspect 21:9, so on a 32:9
//   screen they stay inside a centred 21:9 area, and on a phone they stay clear of the notch.
// - "[Ratios] Panel canvas": a wide panel on a canvas whose Screen match is Expand, so it stays whole on every ratio.
// Then cycle the editor viewport's aspect presets (or resize the game window) and watch both.
val canvases = listOf("[Ratios] HUD canvas", "[Ratios] Panel canvas")

fun canvas(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiElement::class)

onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        if ((click as? ScriptUiClick)?.entity?.name != "RatiosToggle") return@on
        val show = canvas(ctx, canvases[0])?.visible != true
        canvases.forEach { canvas(ctx, it)?.visible = show }
    }
}
