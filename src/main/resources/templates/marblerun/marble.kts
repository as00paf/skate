// Marble Run platformer as a Skate Kotlin script. Attach to one entity of the MarbleRun scene.
// The scene holds three levels side by side. Names the script uses:
//   Marble (dynamic sphere body), Camera,
//   Start_N (where level N starts), Goal_N (glowing pad that ends level N), Gem_N_k (collectibles),
//   Spikes_N_k (red spike plates: touching one costs a life; their Transform scale is the half size),
//   Crusher_N_k (bars moving up and down), Pusher_N_k (blocks sliding along X): touching one costs a life,
//   texts LevelText, LivesText, GemsText, TimeText, BannerText, DetailText, HintText,
//   particle emitters GemBurst, GoalBurst and Dust (moved to where they are needed, then burst), HudBanner
//   (panel behind the banner alone) and HudDetail (panel behind the banner, the detail and the hint),
//   sounds SfxJump, SfxGem, SfxLose, SfxGoal, SfxWin, SfxOver.
// Controls are the project's input actions (Project Settings > Input): marble.move_x and marble.move_y roll
// (move_y away from the camera), marble.jump jumps, marble.restart starts again from level 1.
// Falling below KILL_HEIGHT or touching a hazard costs a life and puts the marble back at the level's start.
// No lives left: game over. The level 3 goal: you win, with your time and gems.

import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

val MOVE_X = "marble.move_x"
val MOVE_Y = "marble.move_y"
val JUMP = "marble.jump"
val RESTART = "marble.restart"

/** The level names as string keys ("@key" is that key's text in the current language). */
val LEVELS = listOf("@marble.level.1", "@marble.level.2", "@marble.level.3")
val START_LIVES = 3
val RADIUS = 0.35f
val MAX_SPEED = 6f          // m/s on the ground plane
val ACCEL = 18f             // m/s² towards the wanted speed
val AIR_CONTROL = 0.5f
val DRAG = 3f               // 1/s when no key is held on the ground
val JUMP_SPEED = 4.5f
val KILL_HEIGHT = -8f
val GOAL_RADIUS = 1.2f
val GEM_RADIUS = 0.9f
val BANNER_SECONDS = 2f
val CAMERA_OFFSET = Vector3f(0f, 4f, 9f)
val CRUSHER_RISE = 1.3f     // metres above and below its middle height
val CRUSHER_PERIOD = 3f
val PUSHER_TRAVEL = 2.2f    // metres each side of its middle
val PUSHER_PERIOD = 4f
val HIDDEN_Y = -1000f
val LANDING_SPEED = 2f

val PLAYING = 0; val COMPLETE = 1; val OVER = 2; val WON = 3

var state = PLAYING
var level = 0
var lives = START_LIVES
var time = 0f
var bannerTimer = 0f
var hazardClock = 0f
var collected = mutableSetOf<String>()
var jumpWasDown = false
var wasGrounded = true
var fallSpeed = 0f
var snapCamera = true
val gemHomes = mutableMapOf<String, Vector3f>()
val hazardHomes = mutableMapOf<String, Vector3f>()

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)
fun play(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptAudioSource::class)?.play()
fun marble(ctx: ScriptContext) = ctx.scene.find("Marble")
fun body(ctx: ScriptContext) = marble(ctx)?.getComponent(ScriptRigidBody::class)
fun levelNumber() = level + 1

fun burst(ctx: ScriptContext, name: String, at: Vector3f, count: Int) {
    val effect = ctx.scene.find(name) ?: return
    effect.transform.position.set(at)
    effect.getComponent(ScriptParticleEmitter::class)?.burst(count)
}

fun dust(ctx: ScriptContext, marble: ScriptEntity, count: Int) =
    burst(ctx, "Dust", Vector3f(marble.transform.position).sub(0f, RADIUS, 0f), count)

fun showPanels(ctx: ScriptContext, banner: Boolean, detail: Boolean) {
    ctx.scene.find("HudBanner")?.getComponent(ScriptUiElement::class)?.visible = banner
    ctx.scene.find("HudDetail")?.getComponent(ScriptUiElement::class)?.visible = detail
}

/** Every entity of the scene whose name starts with [prefix] (the scene search is by exact name, so indices are tried). */
fun numbered(ctx: ScriptContext, prefix: String): List<ScriptEntity> {
    val out = mutableListOf<ScriptEntity>()
    for (n in 1..LEVELS.size) for (k in 1..9) ctx.scene.find("${prefix}_${n}_$k")?.let { out += it }
    return out
}

fun respawn(ctx: ScriptContext) {
    val start = ctx.scene.find("Start_${levelNumber()}")?.transform?.position ?: return
    body(ctx)?.teleport(Vector3f(start), Vector3f())
    snapCamera = true
    wasGrounded = true
    fallSpeed = 0f
}

fun banner(ctx: ScriptContext, key: String, args: List<String> = emptyList(), detail: Boolean = false, hint: Boolean = false) {
    text(ctx, "BannerText")?.let { it.key = key; it.args = args; it.visible = true }
    text(ctx, "DetailText")?.let { it.args = listOf(formatTime(time), collected.size.toString(), gemHomes.size.toString()); it.visible = detail }
    text(ctx, "HintText")?.visible = hint
    showPanels(ctx, banner = !hint, detail = hint)
}

fun hideBanner(ctx: ScriptContext) {
    listOf("BannerText", "DetailText", "HintText").forEach { text(ctx, it)?.visible = false }
    showPanels(ctx, banner = false, detail = false)
}

fun formatTime(t: Float): String {
    val s = t.toInt()
    return "%d:%02d.%d".format(s / 60, s % 60, ((t - s) * 10).toInt())
}

fun restart(ctx: ScriptContext) {
    state = PLAYING
    level = 0
    lives = START_LIVES
    time = 0f
    collected.clear()
    gemHomes.forEach { (name, home) -> ctx.scene.find(name)?.transform?.position?.set(home) }
    hideBanner(ctx)
    respawn(ctx)
}

fun loseLife(ctx: ScriptContext) {
    lives--
    if (lives <= 0) {
        lives = 0
        state = OVER
        play(ctx, "SfxOver")
        body(ctx)?.teleport(Vector3f(ctx.scene.find("Start_${levelNumber()}")?.transform?.position ?: Vector3f()), Vector3f())
        banner(ctx, "marble.over", hint = true)
    } else {
        play(ctx, "SfxLose")
        respawn(ctx)
    }
}

/** True when the marble's ball overlaps the box at [center] with half size [half] (a little forgiving). */
fun touches(p: Vector3f, center: Vector3f, half: Vector3f): Boolean =
    abs(p.x - center.x) < half.x + RADIUS * 0.8f && abs(p.y - center.y) < half.y + RADIUS * 0.8f && abs(p.z - center.z) < half.z + RADIUS * 0.8f

fun moveHazards(ctx: ScriptContext) {
    for ((name, home) in hazardHomes) {
        val hazard = ctx.scene.find(name) ?: continue
        val pos = hazard.transform.position
        if (name.startsWith("Crusher")) pos.set(home.x, home.y + CRUSHER_RISE * sin(2 * PI * hazardClock / CRUSHER_PERIOD).toFloat(), home.z)
        else pos.set(home.x + PUSHER_TRAVEL * sin(2 * PI * hazardClock / PUSHER_PERIOD).toFloat(), home.y, home.z)
    }
}

fun hitHazard(ctx: ScriptContext, p: Vector3f): Boolean {
    val n = levelNumber()
    for (prefix in listOf("Spikes", "Crusher", "Pusher")) for (k in 1..9) {
        val hazard = ctx.scene.find("${prefix}_${n}_$k") ?: continue
        if (touches(p, hazard.transform.position, hazard.transform.scale)) return true
    }
    return false
}

fun grounded(ctx: ScriptContext, marble: ScriptEntity): Boolean {
    val p = marble.transform.position
    return ctx.physics.overlapBox(Vector3f(p.x, p.y - RADIUS - 0.06f, p.z), Vector3f(0.15f, 0.08f, 0.15f))
        .any { it.id != marble.id }
}

fun roll(ctx: ScriptContext, marble: ScriptEntity, body: ScriptRigidBody, dt: Float) {
    // Analog: a half-tilted stick rolls at half speed; two keys at once are capped to full speed
    var x = ctx.input.action(MOVE_X)
    var z = -ctx.input.action(MOVE_Y)
    val len = sqrt(x * x + z * z)
    if (len > 1f) { x /= len; z /= len }
    val onGround = grounded(ctx, marble)
    val v = body.linearVelocity
    if (onGround && !wasGrounded && fallSpeed > LANDING_SPEED) dust(ctx, marble, (fallSpeed * 4f).toInt())
    wasGrounded = onGround
    fallSpeed = -v.y
    if (len > 0f) {
        val k = (ACCEL * dt * (if (onGround) 1f else AIR_CONTROL) / MAX_SPEED).coerceAtMost(1f)
        v.x += (x * MAX_SPEED - v.x) * k
        v.z += (z * MAX_SPEED - v.z) * k
    } else if (onGround) {
        val k = exp(-DRAG * dt)
        v.x *= k; v.z *= k
    }
    val jumpDown = ctx.input.isActionDown(JUMP)
    if (jumpDown && !jumpWasDown && onGround) {
        v.y = JUMP_SPEED
        play(ctx, "SfxJump")
        dust(ctx, marble, 8)
    }
    jumpWasDown = jumpDown
    body.linearVelocity = v
    // Spin to match the ground speed, so friction does not fight the push
    if (onGround) body.angularVelocity = Vector3f(v.z / RADIUS, 0f, -v.x / RADIUS)
}

/** Holds the marble still (banners, game over, win): no ground speed and no spin, so friction cannot roll it on. */
fun stop(body: ScriptRigidBody) {
    body.linearVelocity = Vector3f(0f, body.linearVelocity.y, 0f)
    body.angularVelocity = Vector3f()
}

fun follow(ctx: ScriptContext, marble: ScriptEntity, dt: Float, snap: Boolean) {
    val camera = ctx.scene.find("Camera") ?: return
    val want = Vector3f(marble.transform.position).add(CAMERA_OFFSET)
    if (snap) camera.transform.position.set(want)
    else camera.transform.position.lerp(want, 1f - exp(-6f * dt))
}

fun updateHud(ctx: ScriptContext) {
    text(ctx, "LevelText")?.args = listOf(levelNumber().toString(), LEVELS[level])
    text(ctx, "LivesText")?.args = listOf(lives.toString())
    text(ctx, "GemsText")?.args = listOf(collected.size.toString(), gemHomes.size.toString())
    text(ctx, "TimeText")?.args = listOf(formatTime(time))
}

onCreate { ctx ->
    gemHomes.clear(); hazardHomes.clear()
    numbered(ctx, "Gem").forEach { gemHomes[it.name] = Vector3f(it.transform.position) }
    (numbered(ctx, "Crusher") + numbered(ctx, "Pusher")).forEach { hazardHomes[it.name] = Vector3f(it.transform.position) }
    hazardClock = 0f
    restart(ctx)
    updateHud(ctx)
}

onUpdate { ctx, dt ->
    val marble = marble(ctx) ?: return@onUpdate
    val body = body(ctx) ?: return@onUpdate
    hazardClock += dt
    moveHazards(ctx)
    numbered(ctx, "Gem").forEach { it.transform.rotation.y += 120f * dt }

    if (ctx.input.wasActionPressed(RESTART)) restart(ctx)
    when (state) {
        PLAYING -> {
            time += dt
            roll(ctx, marble, body, dt)
            val p = marble.transform.position
            for ((name, home) in gemHomes) {
                if (name in collected || !name.startsWith("Gem_${levelNumber()}_")) continue
                if (p.distance(home) < GEM_RADIUS) {
                    collected += name
                    ctx.scene.find(name)?.transform?.position?.y = HIDDEN_Y
                    play(ctx, "SfxGem")
                    burst(ctx, "GemBurst", home, 26)
                }
            }
            val goal = ctx.scene.find("Goal_${levelNumber()}")?.transform?.position
            if (p.y < KILL_HEIGHT || hitHazard(ctx, p)) loseLife(ctx)
            else if (goal != null && abs(p.x - goal.x) < GOAL_RADIUS && abs(p.z - goal.z) < GOAL_RADIUS && abs(p.y - goal.y) < 1.5f) {
                burst(ctx, "GoalBurst", goal, 90)
                if (level == LEVELS.size - 1) {
                    state = WON
                    play(ctx, "SfxWin")
                    banner(ctx, "marble.win", detail = true, hint = true)
                } else {
                    state = COMPLETE
                    bannerTimer = BANNER_SECONDS
                    play(ctx, "SfxGoal")
                    banner(ctx, "marble.complete", listOf(levelNumber().toString()))
                }
            }
        }
        COMPLETE -> {
            stop(body)
            bannerTimer -= dt
            if (bannerTimer <= 0f) {
                level++
                state = PLAYING
                hideBanner(ctx)
                respawn(ctx)
            }
        }
        else -> stop(body)
    }
    follow(ctx, marble, dt, snap = snapCamera)
    snapCamera = false
    updateHud(ctx)
}
