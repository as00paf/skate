// Big Island stateful props: break and throw the crates scattered on the plateau, save and load the game.
// Attach to one entity of the BigIsland scene. It needs the free-fly "Camera", the scattered "BreakableCrate" entities,
// and the texts "StatusText" (aim help) and "MessageText" (short confirmations).
// Controls are the project's input actions (Project Settings > Input); the camera itself flies with the free-fly camera:
//   bigisland.break  break the crate under the crosshair into pieces: it stays gone when its chunk reloads and in saves
//   bigisland.throw  throw it forward (the way the camera faces): it flies in an arc and lands on the ground, where it
//                    stays when its chunk unloads
//   bigisland.save   save the game in slot "bigisland",  bigisland.load  load it
// The scattered crates have no physics body, so they cost next to nothing. Throwing moves one by script along a
// ballistic arc; breaking one puts the prefab SMASHED, a solid crate with a Destructible, in its place and drives it
// down onto the prefab's own "Anvil", where it shatters: a prop takes no damage from hitting a terrain. A streamed terrain is solid only round a Streaming Focus: "CrateGround" carries one and
// follows the aimed or flying crate, and is off the rest of the time.

import org.joml.Vector3f
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

val BREAK = "bigisland.break"
val THROW = "bigisland.throw"
val SAVE = "bigisland.save"
val LOAD = "bigisland.load"

val CRATE = "BreakableCrate"
val SMASHED = "Assets/Prefabs/SmashedCrate.prefab"
val SLOT = "bigisland"
val REACH = 60f          // metres along the view a crate can be aimed at
val AIM_RADIUS = 1.5f    // metres from the view ray to the crate's centre
val CRATE_HALF = 0.5f
/** Metres per second a broken crate comes down with. */
val SMASH_SPEED = 10f
val THROW_SPEED = 16f
val THROW_LIFT = 6f
val GRAVITY = 9.81f
val SPIN = 360f          // degrees per second while flying
val MAX_FLIGHT = 8f      // seconds; a crate thrown off the island stops after this
val MESSAGE_SECONDS = 2.5f
/** How long the ground stays solid after the last crate was aimed at or flew, for the pieces to come to rest (s). */
val SOLID_SECONDS = 10f

/** A thrown crate in flight: its entity, velocity and time in the air. */
class Flight(val crate: ScriptEntity, val velocity: Vector3f, var time: Float = 0f)

val flights = mutableListOf<Flight>()
var messageTimer = 0f
var solidTimer = 0f
var aimed: ScriptEntity? = null

/** The camera's view direction for its Euler rotation in degrees (the free-fly camera's convention). */
fun forward(rotation: Vector3f): Vector3f {
    val p = Math.toRadians(rotation.x.toDouble())
    val y = Math.toRadians(rotation.y.toDouble())
    return Vector3f((cos(p) * sin(y)).toFloat(), (-sin(p)).toFloat(), (-cos(p) * cos(y)).toFloat())
}

/** The crate whose centre is closest along the view ray, within [REACH] and [AIM_RADIUS] of it; null when none. */
fun aim(ctx: ScriptContext, eye: Vector3f, dir: Vector3f): ScriptEntity? {
    var best: ScriptEntity? = null
    var bestT = Float.MAX_VALUE
    val v = Vector3f()
    for (crate in ctx.scene.findAll(CRATE)) {
        if (flights.any { it.crate.id == crate.id }) continue
        crate.transform.position.add(0f, CRATE_HALF, 0f, v).sub(eye)
        val t = v.dot(dir)
        if (t <= 0f || t > REACH) continue
        val off = sqrt((v.lengthSquared() - t * t).coerceAtLeast(0f))
        if (off <= AIM_RADIUS && t < bestT) { best = crate; bestT = t }
    }
    return best
}

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun message(ctx: ScriptContext, key: String) {
    text(ctx, "MessageText")?.let { it.key = key; it.visible = true }
    messageTimer = MESSAGE_SECONDS
}

/** Moves each thrown crate along its arc; it lands where the ground ray hits, or stops after [MAX_FLIGHT]. */
fun fly(ctx: ScriptContext, dt: Float) {
    val it = flights.iterator()
    while (it.hasNext()) {
        val f = it.next()
        val pos = f.crate.transform.position
        f.velocity.y -= GRAVITY * dt
        val step = Vector3f(f.velocity).mul(dt)
        f.time += dt
        // Ground under the next position: from the crate's centre down past where the step ends
        val from = Vector3f(pos).add(0f, CRATE_HALF, 0f)
        val drop = (-step.y).coerceAtLeast(0f) + CRATE_HALF + 0.05f
        val ground = if (f.velocity.y < 0f) ctx.physics.raycast(Vector3f(from).add(step.x, 0f, step.z), Vector3f(from).add(step.x, -drop, step.z)) else null
        if (ground != null) {
            pos.add(step.x, 0f, step.z).y = from.y - ground
            f.crate.transform.rotation.x = 0f
            f.crate.transform.rotation.z = 0f
            it.remove()
        } else {
            pos.add(step)
            f.crate.transform.rotation.y += SPIN * dt
            f.crate.transform.rotation.x += SPIN * 0.5f * dt
            if (f.time > MAX_FLIGHT) it.remove()
        }
    }
}

/** Keeps the ground solid round [crate], or lets it go [SOLID_SECONDS] after the last one. */
fun holdGround(ctx: ScriptContext, crate: ScriptEntity?, dt: Float) {
    val ground = ctx.scene.find("CrateGround") ?: return
    solidTimer = if (crate != null) SOLID_SECONDS else solidTimer - dt
    if (crate != null) ground.transform.position.set(crate.transform.position)
    ground.active = solidTimer > 0f
}

/** Takes the terrain's crate away for good and shatters a solid one in its place. */
fun smash(ctx: ScriptContext, crate: ScriptEntity) {
    val scale = Vector3f(crate.transform.scale)
    val place = Vector3f(crate.transform.position).add(0f, CRATE_HALF * scale.y, 0f)
    val rotation = Vector3f(crate.transform.rotation)
    if (!ctx.scene.destroy(crate)) return
    ctx.scene.spawn(SMASHED, place)?.let {
        it.transform.rotation.set(rotation)
        it.transform.scale.mul(scale)
        it.getComponent(ScriptRigidBody::class)?.linearVelocity = Vector3f(0f, -SMASH_SPEED, 0f)
    }
    message(ctx, "bigisland.broken")
}

onCreate { ctx ->
    flights.clear()
    messageTimer = 0f
    solidTimer = 0f
    aimed = null
}

onUpdate { ctx, dt ->
    val camera = ctx.scene.find("Camera") ?: return@onUpdate
    val eye = Vector3f(camera.transform.position)
    val dir = forward(camera.transform.rotation)

    fly(ctx, dt)
    val target = aim(ctx, eye, dir)
    aimed = target
    holdGround(ctx, flights.lastOrNull()?.crate ?: target, dt)
    text(ctx, "StatusText")?.let { status ->
        if (target == null) { status.key = "bigisland.aim.none"; status.args = emptyList() }
        else {
            status.key = "bigisland.aim.crate"
            status.args = listOf(eye.distance(target.transform.position).toInt().toString())
        }
    }

    // Read every frame, aimed or not: an action's first read never counts as a press
    val breakPressed = ctx.input.wasActionPressed(BREAK)
    val throwPressed = ctx.input.wasActionPressed(THROW)
    if (target != null && breakPressed) {
        smash(ctx, target)
    } else if (target != null && throwPressed) {
        // Forward along the ground in the view's heading, with some lift
        val yaw = Math.toRadians(camera.transform.rotation.y.toDouble())
        flights += Flight(target, Vector3f(sin(yaw).toFloat() * THROW_SPEED, THROW_LIFT, -cos(yaw).toFloat() * THROW_SPEED))
        message(ctx, "bigisland.thrown")
    }

    if (ctx.input.wasActionPressed(SAVE)) {
        if (ctx.saves.save(SLOT)) message(ctx, "bigisland.saved")
    }
    if (ctx.input.wasActionPressed(LOAD)) {
        // The loaded state respawns every crate: the ones in flight and the broken ones belong to the old state
        flights.clear()
        val loaded = ctx.saves.load(SLOT)
        if (loaded) ctx.scene.findAll("SmashedCrate").forEach { ctx.scene.destroy(it) }
        message(ctx, if (loaded) "bigisland.loaded" else "bigisland.nosave")
    }

    if (messageTimer > 0f) {
        messageTimer -= dt
        if (messageTimer <= 0f) text(ctx, "MessageText")?.visible = false
    }
}
