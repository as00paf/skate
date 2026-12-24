// Feature Showcase: a settings screen made by a script (ctx.game, ctx.controls). The Settings button or M
// (showcase.settings) opens it; Esc, gamepad B, Start, M or Close close it.
// - Volume, frame rate and display are ctx.game.masterVolume, frameRate and fullscreen: the pause menu's own values,
//   saved with the player's settings, so the next start keeps them.
// - The volume is a slider: "ui.value_changed" brings what the player set (drag, click, left and right), and the script
//   writes the slider's value when the volume changed elsewhere (the pause menu).
// - Change waits for the next key or button (ctx.controls.listen) and gives it to "showcase.ping". An action that
//   already used it gets the old one (swap). Reset gives every action the project's bindings back.
// - "ui.hover_changed" says which button the mouse is over: on Reset, the last line explains it.
// While the screen is open its own input context keeps Esc and Start for itself, so the pause menu stays closed.
val screen = "[UI] Settings canvas"
val ping = "showcase.ping"
val volumeSlider = "SettingsVolumeSlider"
val listenSeconds = 10f

var inputContext = -1
var presses = 0
var status = "showcase.settings.hint"
var statusArgs = listOf<String>()

fun element(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiElement::class)

fun isOpen(ctx: ScriptContext) = element(ctx, screen)?.visible == true

fun show(ctx: ScriptContext, name: String, key: String, args: List<String> = emptyList()) {
    ctx.scene.find(name)?.getComponent(ScriptUiText::class)?.let {
        it.key = key
        it.args = args
    }
}

fun say(key: String, vararg args: String) {
    status = "showcase.settings.$key"
    statusArgs = args.toList()
}

fun refresh(ctx: ScriptContext) {
    ctx.scene.find(volumeSlider)?.getComponent(ScriptUiSlider::class)?.value = ctx.game.masterVolume
    show(ctx, "SettingsVolume", "showcase.settings.volume", listOf("${Math.round(ctx.game.masterVolume * 100f)}"))
    show(ctx, "SettingsFrameRate", "frameRate.${ctx.game.frameRate}")
    show(ctx, "SettingsDisplay", if (ctx.game.fullscreen) "display.fullscreen" else "display.windowed")
    val keys = ctx.controls.action(ping)?.bindings?.joinToString(" / ") { it.name } ?: ""
    show(ctx, "SettingsPing", "showcase.settings.ping", listOf(keys))
    show(ctx, "SettingsPresses", "showcase.settings.presses", listOf("$presses"))
    show(ctx, "SettingsStatus", status, statusArgs)
}

fun open(ctx: ScriptContext) {
    say("hint")
    element(ctx, screen)?.visible = true
    if (inputContext < 0) inputContext = ctx.input.pushContext("showcase.settings")
    refresh(ctx)
}

fun close(ctx: ScriptContext) {
    ctx.controls.cancel()
    element(ctx, screen)?.visible = false
    element(ctx, "SettingsButton")?.focus()
}

fun changeFrameRate(ctx: ScriptContext, steps: Int) {
    val rates = ctx.game.frameRates
    val next = rates.indexOf(ctx.game.frameRate) + steps
    ctx.game.frameRate = rates[next.coerceIn(0, rates.size - 1)]
}

fun bind(ctx: ScriptContext, pressed: ScriptBinding) {
    val others = ctx.controls.conflicts(ping, pressed.code).map { ctx.controls.action(it)?.name ?: it }
    when {
        !ctx.controls.rebind(ping, pressed.code, "swap") -> say("refused", pressed.name)
        others.isEmpty() -> say("bound", pressed.name)
        else -> say("swapped", pressed.name, others.joinToString(", "))
    }
}

fun click(ctx: ScriptContext, name: String?) {
    when (name) {
        "SettingsButton" -> open(ctx)
        "SettingsClose" -> close(ctx)
        "SettingsFrameRateDown" -> changeFrameRate(ctx, -1)
        "SettingsFrameRateUp" -> changeFrameRate(ctx, 1)
        "SettingsDisplaySwitch" -> ctx.game.fullscreen = !ctx.game.fullscreen
        "SettingsPingChange" -> {
            ctx.controls.listen("any", listenSeconds) { if (it != null) bind(ctx, it) else say("cancelled") }
            say("listening")
        }
        "SettingsPingReset" -> {
            ctx.controls.resetAll()
            say("reset")
        }
    }
}

fun hover(name: String?) {
    when {
        name == "SettingsPingReset" -> say("reset.help")
        status == "showcase.settings.reset.help" -> say("hint")
    }
}

onCreate { ctx ->
    ctx.events.on("ui.clicked") { click(ctx, (it as? ScriptUiClick)?.entity?.name) }
    ctx.events.on("ui.value_changed") {
        val change = it as? ScriptUiSliderChange
        if (change?.entity?.name == volumeSlider) ctx.game.masterVolume = change.value
    }
    ctx.events.on("ui.hover_changed") { hover((it as? ScriptUiFocusChange)?.to?.name) }
}

onUpdate { ctx, _ ->
    val toggled = ctx.input.wasActionPressed("showcase.settings")
    val back = ctx.input.wasActionPressed("showcase.settings.back")
    if (ctx.input.wasActionPressed(ping)) presses++
    when {
        toggled && !isOpen(ctx) -> open(ctx)
        toggled || back -> close(ctx)
    }
    if (isOpen(ctx)) {
        refresh(ctx)
    } else if (inputContext >= 0 && !ctx.input.isActionDown("showcase.settings.back")) {
        // Kept until the key that closed the screen is let go, so that press does not open the pause menu.
        ctx.input.popContext(inputContext)
        inputContext = -1
    }
}
