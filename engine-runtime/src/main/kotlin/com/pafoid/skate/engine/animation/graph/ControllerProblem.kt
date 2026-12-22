package com.pafoid.skate.engine.animation.graph

/**
 * Why a controller, or an edit of one, is not valid. The names it is about come with it in
 * [ControllerException.args].
 */
enum class ControllerProblem(private val text: String) {
    CONTROLLER_NAME_BLANK("A controller needs a name"),
    NO_STATES("A controller needs at least one state"),
    UNKNOWN_STATE("Unknown state '%s'"),
    STATE_NAME_BLANK("A state needs a name"),
    STATE_NAME_TAKEN("Two states can't share the name '%s'"),
    UNKNOWN_DEFAULT_STATE("Unknown default state '%s'"),
    UNKNOWN_TRANSITION("No transition at index %s"),
    TRANSITION_STATE_UNKNOWN("A transition uses the unknown state '%s'"),
    UNKNOWN_EVENT("State '%s' has no event at index %s"),
    UNKNOWN_PARAMETER("Unknown parameter '%s'"),
    PARAMETER_NAME_BLANK("A parameter needs a name"),
    PARAMETER_NAME_TAKEN("Two parameters can't share the name '%s'"),
    PARAMETER_NAME_CHANGED("Parameter '%s' can only change its name with a rename"),
    PARAMETER_USED("Parameter '%s' is used by: %s"),
    IK_CHAIN_BLANK("An IK weight needs a chain name"),
    UNKNOWN_IK_WEIGHT("State '%s' has no IK weight for '%s'"),
    IK_WEIGHT_TAKEN("State '%s' already has an IK weight for '%s'"),
    UNKNOWN_MOTION("Unknown motion '%s'"),
    MOTION_NAME_BLANK("A blend tree needs a name"),
    MOTION_NAME_TAKEN("Motion '%s' already exists"),
    MOTION_USED("Motion '%s' is used by state '%s'"),
    MOTION_OF_OTHER_KIND("Motion '%s' is of another kind"),
    BLEND_TREE_EMPTY("Blend tree '%s' needs at least one motion"),
    UNKNOWN_LAYER("Unknown layer '%s'"),
    LAYER_NAME_BLANK("A layer needs a name"),
    LAYER_NAME_TAKEN("Two layers can't share the name '%s'"),
    LAYER_STATE_NAME_TAKEN("Layer '%s': two states can't share the name '%s'"),
    LAYER_DEFAULT_STATE_UNKNOWN("Layer '%s': unknown default state '%s'"),
    LAYER_TRANSITION_STATE_UNKNOWN("Layer '%s': a transition uses the unknown state '%s'");

    /** Throws the [ControllerException] for this problem. */
    fun refuse(vararg args: Any): Nothing = throw ControllerException(this, args.toList())

    @Suppress("SpreadOperator")
    internal fun describe(args: List<Any>): String =
        text.format(*args.map { if (it is List<*>) it.joinToString() else it }.toTypedArray())
}

/** [message] is English, for logs and the command line; an interface translates [problem] and [args] instead. */
class ControllerException(
    val problem: ControllerProblem,
    /** In the problem's order. [ControllerProblem.PARAMETER_USED] ends with its list of [ParameterUsage]. */
    val args: List<Any> = emptyList(),
) : IllegalArgumentException(problem.describe(args))

/** What reads a parameter. */
sealed interface ParameterUsage {
    /** [from] null is Any State; [layer] null is the base graph. */
    data class Transition(val layer: String?, val from: String?, val to: String) : ParameterUsage {
        override fun toString() = "${layer?.let { "$it: " }.orEmpty()}${from ?: "Any State"} -> $to"
    }

    data class BlendTree(val motion: String) : ParameterUsage {
        override fun toString() = motion
    }

    data class Tilt(val bone: String) : ParameterUsage {
        override fun toString() = "Tilt $bone"
    }
}

internal fun requireController(valid: Boolean, problem: ControllerProblem, vararg args: Any) {
    if (!valid) throw ControllerException(problem, args.toList())
}

internal fun List<String>.firstRepeated(): String? {
    val seen = HashSet<String>()
    return firstOrNull { !seen.add(it) }
}

internal fun List<TransitionDef>.firstUnknownState(states: Set<String>): String? =
    firstNotNullOfOrNull { t -> (listOfNotNull(t.from, t.to) + t.exceptFrom).firstOrNull { it !in states } }
