// The gun in front of the camera. Attach it to the player, which carries the weapons (Weapon Holder).
// Its child "HeldGuns" sits at eye height and holds one model per weapon, named Gun_<weapon id>:
//   - only the model of the weapon in hand shows;
//   - the guns point where the camera looks;
//   - a shot kicks the gun up and back, and an empty magazine or a reload lowers it until the rounds are in.
// To add a weapon, add a model named after its id to "HeldGuns".

import kotlin.math.exp
import org.joml.Quaternionf

val CAMERA = "Camera"
val HELD_GUNS = "HeldGuns"
val GUN_PREFIX = "Gun_"
val RELOAD = "fps.reload"
/** Degrees up and metres back right after a shot. */
val KICK_ANGLE = 5f
val KICK_BACK = 0.05f
/** Degrees down and metres down while reloading. */
val RELOAD_ANGLE = 35f
val RELOAD_DROP = 0.12f
/** Per second: how fast the kick fades and the reload pose comes and goes. */
val KICK_FADE = 14f
val RELOAD_SPEED = 9f
/** Seconds after which a reload that never finished (nothing to load) is forgotten. */
val RELOAD_LIMIT = 3f

var kick = 0f
var lowered = 0f
var reloading = 0f
var shown = ""
var rounds = 0
val fullest = mutableMapOf<String, Int>()

/** Follows the magazine: a reload starts on the action or on an empty magazine, and ends when a round comes in. */
fun trackReload(ctx: ScriptContext, dt: Float) {
    val weapon = ctx.weapons.active
    val ammo = ctx.weapons.ammo()
    val full = maxOf(fullest[weapon] ?: 0, ammo.magazine).also { fullest[weapon] = it }
    if (weapon != shown || ammo.magazine > rounds) reloading = 0f
    shown = weapon
    rounds = ammo.magazine
    val asked = ctx.input.wasActionPressed(RELOAD) && ammo.magazine < full
    if ((asked || ammo.magazine == 0) && ammo.reserve > 0) reloading = RELOAD_LIMIT
    reloading = maxOf(0f, reloading - dt)
}

onCreate { ctx ->
    ctx.weapons.onFired {
        kick = 1f
        reloading = 0f
    }
}

onUpdate { ctx, dt ->
    val pivot = ctx.entity.children.firstOrNull { it.name == HELD_GUNS } ?: return@onUpdate
    val camera = ctx.scene.find(CAMERA) ?: return@onUpdate
    trackReload(ctx, dt)
    kick *= exp(-KICK_FADE * dt)
    lowered += ((if (reloading > 0f) 1f else 0f) - lowered) * (1f - exp(-RELOAD_SPEED * dt))

    val dead = ctx.entity.getComponent(ScriptHealth::class)?.dead == true
    pivot.children.forEach { it.visible = !dead && it.name == GUN_PREFIX + shown }

    // A camera's orientation turns the world into its view, so the way it looks is the inverse.
    val look = Quaternionf(camera.transform.orientation).invert().rotateY(Math.PI.toFloat())
    look.rotateX(Math.toRadians((lowered * RELOAD_ANGLE - kick * KICK_ANGLE).toDouble()).toFloat())
    val turned = Quaternionf(ctx.entity.transform.orientation).invert().mul(look)
    pivot.transform.setOrientation(turned)
    pivot.transform.position.z = -kick * KICK_BACK
    pivot.transform.position.y = 1.6f - lowered * RELOAD_DROP
}
