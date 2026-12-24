package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionDefinition
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.BindingCodes
import com.pafoid.skate.engine.input.BindingLayer
import com.pafoid.skate.engine.input.BindingListener
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.input.ConflictResolution
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.PlayerBindings
import com.pafoid.skate.engine.input.RebindResult
import com.pafoid.skate.engine.input.scheme
import com.pafoid.skate.engine.scripting.api.ScriptBinding
import com.pafoid.skate.engine.scripting.api.ScriptControl
import com.pafoid.skate.engine.scripting.api.ScriptControlConflicts
import com.pafoid.skate.engine.scripting.api.ScriptControlDevices
import com.pafoid.skate.engine.scripting.api.ScriptControls

/** The engine side of `ctx.controls`. */
class ScriptControlServices(
    val map: ActionMap,
    val player: PlayerBindings,
    val listener: BindingListener,
    /** The text of a game string key in the current language, or null when the tables lack it. */
    val text: (String) -> String?,
)

/**
 * [ScriptControls] of one script. The answer to [listen] goes through [deliver], which runs it with the script's
 * events; [release] stops waiting when the script goes away.
 */
@Suppress("TooManyFunctions")
class GameScriptControls(
    private val services: ScriptControlServices,
    private val deliver: (() -> Unit) -> Unit,
    private val warn: (String) -> Unit,
) : ScriptControls {
    private var cancelOwn: () -> Unit = {}

    override val actions: List<ScriptControl> get() = services.map.definitions().map(::control)

    override fun action(id: String): ScriptControl? = services.map.definition(id)?.let(::control)

    override val listening: Boolean get() = services.listener.isListening

    override fun listen(device: String, timeout: Float, onDone: (ScriptBinding?) -> Unit): Boolean {
        val scheme = when (device) {
            ScriptControlDevices.ANY -> null
            ScriptControlDevices.KEYBOARD -> InputScheme.KEYBOARD_MOUSE
            ScriptControlDevices.GAMEPAD -> InputScheme.GAMEPAD
            else -> return refuse("listen: '$device' is not a device, use any, keyboard or gamepad")
        }
        cancelOwn = services.listener.listen(scheme, timeout) { pressed ->
            deliver { onDone(pressed?.let { binding(it, wholeStick = false) }) }
        }
        return true
    }

    override fun cancel() = services.listener.cancel()

    fun release() = cancelOwn()

    override fun conflicts(action: String, binding: String): List<String> {
        val source = sourceOf("conflicts", action, binding) ?: return emptyList()
        return services.map.findConflicts(action, source, BindingLayer.PLAYER).map { it.actionId }.distinct()
    }

    override fun rebind(action: String, binding: String, onConflict: String, slot: Int): Boolean {
        val source = sourceOf("rebind", action, binding)
        val resolution = resolutionOf("rebind", onConflict)
        if (source == null || resolution == null) return false
        return accepted("rebind", services.player.rebind(action, source, slot.takeIf { it >= 0 }, resolution))
    }

    override fun add(action: String, binding: String, onConflict: String, scale: Float): Boolean {
        val source = sourceOf("add", action, binding)
        val resolution = resolutionOf("add", onConflict)
        return when {
            source == null || resolution == null -> false
            !scale.isFinite() || scale == 0f -> refuse("add: a scale of $scale gives the action nothing")
            else -> accepted("add", services.player.add(action, source.withScale(source.scale * scale), resolution))
        }
    }

    override fun remove(action: String, slot: Int): Boolean =
        services.player.remove(action, slot) || refuse("remove: '$action' has no binding number $slot")

    private fun resolutionOf(call: String, onConflict: String): ConflictResolution? {
        val resolution = RESOLUTIONS[onConflict]
        if (resolution == null) warn("$call: '$onConflict' is not reject, swap, unbind or share")
        return resolution
    }

    private fun accepted(call: String, result: RebindResult): Boolean = when (result) {
        RebindResult.Success -> true
        is RebindResult.Conflict -> false
        is RebindResult.Invalid -> refuse("$call: ${result.reason}")
    }

    override fun reset(action: String): Boolean =
        services.player.reset(action) || refuse("reset: there is no action '$action'")

    override fun resetAll() = services.player.resetAll()

    private fun sourceOf(call: String, action: String, binding: String): ActionBinding? {
        val source = BindingCodes.parse(binding)
        if (services.map.definition(action) == null) {
            warn("$call: there is no action '$action'")
            return null
        }
        if (source == null) warn("$call: '$binding' is not a binding such as key.space, mouse.left, pad.a or axis.rt")
        return source
    }

    private fun refuse(message: String): Boolean {
        warn(message)
        return false
    }

    private fun control(definition: ActionDefinition) = ScriptControl(
        id = definition.id,
        name = services.text(definition.displayKey) ?: definition.displayName ?: definition.id,
        context = definition.context.id,
        category = definition.category,
        project = definition.origin == ActionOrigin.PROJECT,
        changed = definition.id in services.map.playerBindings(),
        bindings = services.map.bindings(definition.id).map { binding(it, services.map.isAnalog(definition.id)) },
    )

    private fun binding(source: ActionBinding, wholeStick: Boolean) = ScriptBinding(
        code = BindingCodes.of(source),
        device = when (source.scheme()) {
            InputScheme.KEYBOARD_MOUSE -> ScriptControlDevices.KEYBOARD
            InputScheme.GAMEPAD -> ScriptControlDevices.GAMEPAD
        },
        name = BindingNames.of(source, directional = !wholeStick).resolve(services.text),
        scale = source.scale,
    )

    private companion object {
        val RESOLUTIONS = mapOf(
            ScriptControlConflicts.REJECT to ConflictResolution.REJECT,
            ScriptControlConflicts.SWAP to ConflictResolution.SWAP,
            ScriptControlConflicts.UNBIND to ConflictResolution.UNBIND_OTHERS,
            ScriptControlConflicts.SHARE to ConflictResolution.SHARE,
        )
    }
}
