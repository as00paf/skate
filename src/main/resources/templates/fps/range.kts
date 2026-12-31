// The FPS arena's target range (scene Range) as a Skate Kotlin script. The player carries every weapon; nobody shoots
// back. This script
//   - counts the shots and what they break;
//   - puts each target, crate, glass, stone and barrel back RESPAWN seconds after it broke, from its prefab;
//   - goes back to the arena, which starts over, on fps.range (T, gamepad Back), and starts the range over on
//     fps.restart (Backspace, gamepad Y).

import org.joml.Vector3f

val ARENA = "Arena"
val RANGE = "fps.range"
val RESTART = "fps.restart"
/** Seconds between a prop's end and its return. */
val RESPAWN = 4f

val TARGET = "Assets/Prefabs/RangeTarget.prefab"

/**
 * The props that come back, and the prefab of each; the scene says where they stand. An export packs a prefab only a
 * script uses when its whole path stands in the script.
 */
val PROPS = mapOf(
    "Range_Target_5" to TARGET, "Range_Target_10" to TARGET, "Range_Target_20" to TARGET, "Range_Target_35" to TARGET,
    "Range_Target_Cover" to TARGET, "Range_Crate" to "Assets/Prefabs/RangeCrate.prefab",
    "Range_Glass" to "Assets/Prefabs/RangeGlass.prefab", "Range_Stone" to "Assets/Prefabs/RangeStone.prefab",
    "Range_Barrel" to "Assets/Prefabs/RangeBarrel.prefab",
)

val spots = mutableMapOf<String, Vector3f>()
/** Seconds each broken prop has been gone. */
val gone = mutableMapOf<String, Float>()
var shots = 0
var broken = 0

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun putBack(ctx: ScriptContext, name: String) {
    val spot = spots[name] ?: return
    val prefab = PROPS[name] ?: return
    ctx.scene.spawn(prefab, spot)?.name = name
}

onCreate { ctx ->
    spots.clear()
    gone.clear()
    shots = 0
    broken = 0
    for (name in PROPS.keys) ctx.scene.find(name)?.let { spots[name] = Vector3f(it.transform.position) }
    ctx.events.on("weapon.fired") { shots++ }
}

onUpdate { ctx, dt ->
    if (ctx.input.wasActionPressed(RESTART)) ctx.scene.restart()
    if (ctx.input.wasActionPressed(RANGE)) {
        ctx.scene.load(ARENA)
        return@onUpdate
    }
    for (name in PROPS.keys) {
        if (name !in spots) continue
        // A broken prop with remains stays in the scene, hidden; destroying it takes the remains away.
        val prop = ctx.scene.find(name)
        if (prop?.visible == true) {
            gone.remove(name)
            continue
        }
        if (name !in gone) broken++
        val waited = (gone[name] ?: 0f) + dt
        gone[name] = waited
        if (waited < RESPAWN) continue
        if (prop != null) ctx.scene.destroy(prop)
        putBack(ctx, name)
        gone[name] = 0f
    }
    text(ctx, "RangeShots")?.args = listOf("$shots")
    text(ctx, "RangeDown")?.args = listOf("$broken")
}
