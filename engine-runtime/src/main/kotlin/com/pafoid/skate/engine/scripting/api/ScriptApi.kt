package com.pafoid.skate.engine.scripting.api

import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.reflect.KClass

interface Script {
    fun onCreate(ctx: ScriptContext) {}
    fun onUpdate(ctx: ScriptContext, dt: Float) {}

    /**
     * Before each physics step, at the project's physics rate: [dt] is 1/120 at 120 steps per second. A frame can have
     * several steps or none, so read key presses in [onUpdate].
     */
    fun onFixedUpdate(ctx: ScriptContext, dt: Float) {}
    fun onDestroy(ctx: ScriptContext) {}

    /** The script's entity started touching another body ([ScriptPhysicsEvents.COLLISION]). */
    fun onCollisionEnter(ctx: ScriptContext, collision: ScriptCollision) {}

    /** The script's entity stopped touching [other] ([ScriptPhysicsEvents.COLLISION_ENDED]). */
    fun onCollisionExit(ctx: ScriptContext, other: ScriptEntity) {}

    /** The script's entity entered the trigger [other], or [other] entered the script's trigger. */
    fun onTriggerEnter(ctx: ScriptContext, other: ScriptEntity) {}

    /** The script's entity left the trigger [other], or [other] left the script's trigger. */
    fun onTriggerExit(ctx: ScriptContext, other: ScriptEntity) {}

    /** Project scripts only (`Code/`): registers components, systems, presets and options when the project loads. */
    fun onRegister(hooks: ScriptHooks) {}
}

/** The only surface scripts may use. No GL, Bullet, ImGui or editor types appear here. */
interface ScriptContext {
    val entity: ScriptEntity
    val scene: ScriptScene
    val input: ScriptInput
    val physics: ScriptPhysics
    val events: ScriptEvents
    val time: ScriptTime
    val log: ScriptLog

    val random: ScriptRandom

    /** Inspector-exposed values stored on the script component. */
    val properties: Map<String, String>

    /** Survives hot reloads of this script instance; keep values worth preserving here. */
    val state: MutableMap<String, Any?>

    /** Number of times this script was hot reloaded; 0 on first creation. Check it in `onCreate`. */
    val reloadCount: Int

    val saves: ScriptSaves get() = NoScriptSaves

    val navigation: ScriptNavigation get() = NoScriptNavigation

    /** The running game's player settings (master volume, language) and quitting. */
    val game: ScriptGame get() = NoScriptGame

    /** The game's online leaderboards, with a local board when the service is unreachable. */
    val leaderboards: ScriptLeaderboards get() = NoScriptLeaderboards

    /** The game's achievements: report progress, unlock, read, and observe unlocks. */
    val achievements: ScriptAchievements get() = NoScriptAchievements

    /** The game's quests: start, report, complete, fail, state, progress, and observe completions. */
    val quests: ScriptQuests get() = NoScriptQuests

    /** The player's wallet: balance, add, spend, canAfford, onChanged. */
    val currency: ScriptCurrency get() = NoScriptCurrency

    /** The game's shops, trading with this entity's inventory: buy, sell, stock, onPurchased. */
    val shop: ScriptShop get() = NoScriptShop

    /** The weapons this entity carries: give, fire, reload, switchTo, ammo, onFired, onHit. */
    val weapons: ScriptWeapons get() = NoScriptWeapons

    /** The skills of this entity: rank, unlock, refund, activate, addXp, onActivated. */
    val skills: ScriptSkills get() = NoScriptSkills

    /** The attributes of this entity: get, setBase, addModifier, removeBySource, onChanged. */
    val stats: ScriptStats get() = NoScriptStats

    /** The actions and their bindings, for players to rebind: actions, listen, conflicts, rebind, reset. */
    val controls: ScriptControls get() = NoScriptControls

    /** The scene's replay: open its screen, export a clip to a video, cancel, progress and result. */
    val replay: ScriptReplay get() = NoScriptReplay

    /** The game's online session: host, join, players, shared state, messages, per-player input, spawning. */
    val net: ScriptNet get() = NoScriptNet
}

/**
 * `ctx.game`: what a game's own menus change, as the pause menu does. Nothing here throws: a bad value returns false
 * (or is ignored) and is logged in the console.
 */
interface ScriptGame {
    /**
     * Volume of everything the game plays, 0 (silent) to 1, as the pause menu's slider. Values are clamped to [0, 1];
     * NaN or infinite values are ignored. Saved with the player's settings, so the next start keeps it.
     */
    var masterVolume: Float

    /**
     * The player's volume of the Music bus, 0 (silent) to 1, on top of the project's mix (Audio Mixer): 1, the default,
     * plays the music as loud as the project has it. Clamped and saved as [masterVolume].
     */
    var musicVolume: Float

    /**
     * As [musicVolume], for the Sound Effects bus: the sources on it and the engine's own sounds (footsteps, rolling,
     * sliding, landings, water, vehicles, weapons, breaking).
     */
    var effectsVolume: Float

    /** As [musicVolume], for the UI bus. */
    var uiVolume: Float

    /**
     * The player's frame rate limit, as the pause menu's Frame rate row: one of [frameRates], where `project` keeps the
     * project's own limit and `uncapped` removes it. Applied at once and saved for the next run; other values are
     * ignored.
     */
    var frameRate: String

    /** The values [frameRate] takes, in the pause menu's order: `project`, `30`, `60`, `120`, `144`, `uncapped`. */
    val frameRates: List<String>

    /**
     * True for fullscreen, false for a window, as the pause menu's Display row and F11. Saved for the next run; an
     * exported game switches at once. Editor Play and headless runs have no game window: they only keep the choice, and
     * read false until there is one.
     */
    var fullscreen: Boolean

    /** Language of the game's UI text, e.g. `en` or `fr`. */
    val language: String

    /**
     * Switches the game's UI text to [language] (e.g. `fr`, `pt-BR`) at once, and keeps the choice for the next run.
     * False for a malformed code or when switching is unavailable.
     */
    fun setLanguage(language: String): Boolean

    /**
     * Quits once this frame is done, as the pause menu's Quit: the exported game closes its window, editor Play stops.
     * False when quitting is unavailable.
     */
    fun quit(): Boolean

    /**
     * True while the game is frozen, as the pause menu freezes it: physics, animation and script updates stop, while
     * UI, input and audio keep running. Set it to true to show the script's own pause screen (for instance on
     * `game.pause_requested`), false to resume. While paused, scripts still get their events (`game.pause_requested`,
     * `ui.clicked`, …) but not `onUpdate`. Outside Play, in an online game (it must not stop for the other players), or
     * where pausing is unavailable, it stays false.
     */
    var paused: Boolean
}

object NoScriptGame : ScriptGame {
    override var masterVolume: Float
        get() = 1f
        set(value) = Unit
    override var musicVolume: Float
        get() = 1f
        set(value) = Unit
    override var effectsVolume: Float
        get() = 1f
        set(value) = Unit
    override var uiVolume: Float
        get() = 1f
        set(value) = Unit
    override var frameRate: String
        get() = "project"
        set(value) = Unit
    override val frameRates: List<String> get() = emptyList()
    override var fullscreen: Boolean
        get() = false
        set(value) = Unit
    override val language: String get() = "en"
    override fun setLanguage(language: String) = false
    override fun quit() = false
    override var paused: Boolean
        get() = false
        set(value) = Unit
}

interface ScriptTransform {
    /** Mutable, backed by the entity's transform. Relative to the parent; the world for an entity without one. */
    val position: Vector3f

    /**
     * Where the entity is in the world, through all its parents: a copy of the current value. An entity on a bone
     * (Bone Attachment) is where its bone was in the last frame, moved along with the character since.
     */
    val worldPosition: Vector3f

    /** The rotation in the world, a copy like [worldPosition]. */
    val worldOrientation: Quaternionfc

    /**
     * Euler XYZ angles in degrees, live: `rotation.y += 90f * dt` turns the entity. The same rotation as
     * [orientation].
     */
    val rotation: Vector3f
    val scale: Vector3f

    /** The rotation as a quaternion: a copy of the current value, read it again after a change. */
    val orientation: Quaternionfc

    /** Sets the rotation from [orientation] (normalized); [rotation] then shows its closest Euler angles. */
    fun setOrientation(orientation: Quaternionfc)
}

interface ScriptEntity {
    val id: Int
    var name: String
    val transform: ScriptTransform

    /** Returns a whitelisted facade (e.g. [ScriptRigidBody]) or null when the entity lacks it. */
    fun <T : Any> getComponent(type: KClass<T>): T?
    fun hasComponent(type: KClass<*>): Boolean

    /** Name-based lookup for hosts without Kotlin types, e.g. "RigidBody". */
    fun component(name: String): Any?

    /**
     * The fields of this entity's script component [type] (registered by a project script, e.g. `Coin`), live: writes
     * change the component and must keep each field's type. Null when the entity has no such component.
     */
    fun data(type: String): MutableMap<String, Any?>? = null

    /**
     * False disables the entity: systems skip it (its own scripts get `onDestroy`, and `onCreate` again once it is
     * active) and neither it nor its children are drawn. Children keep their own flag.
     */
    var active: Boolean
        get() = true
        set(value) = Unit

    /** False hides the entity and its children; it keeps running (scripts, physics). */
    var visible: Boolean
        get() = true
        set(value) = Unit

    /** The entity this one hangs under; null at the top of the scene. */
    val parent: ScriptEntity? get() = null

    /** The entities directly under this one, in hierarchy order; a new snapshot each read, empty without children. */
    val children: List<ScriptEntity> get() = emptyList()

    /**
     * Moves this entity under [parent] (null: the top of the scene) at once, keeping where it is in the world unless
     * [keepWorldPosition] is false (then its position, rotation and scale become relative to [parent]). False, and
     * nothing moves, when [parent] is this entity or one of its children, or either is not in the running scene.
     */
    fun setParent(parent: ScriptEntity?, keepWorldPosition: Boolean = true): Boolean = false
}

inline fun <reified T : Any> ScriptEntity.getComponent(): T? = getComponent(T::class)

interface ScriptRigidBody {
    var mass: Float
    var linearVelocity: Vector3f
    var angularVelocity: Vector3f

    /** Multiplies the world gravity on this body: 0 floats, 0.5 falls at half speed, negative rises. Live in Play. */
    var gravityScale: Float
        get() = 1f
        set(value) = Unit

    /**
     * Continuous collision detection: a fast, small body (a bullet, a snowball) sweeps its path instead of tunnelling
     * through thin walls. Applies at once to a dynamic body; always false on a character body.
     */
    var useCCD: Boolean
        get() = false
        set(value) = Unit

    /**
     * Moves the body to [position] (and [rotation], Euler degrees, when given), stops it and restarts its
     * interpolation: respawns, checkpoints, level starts. Writing `transform.position` in Play does not move a body.
     * False (and nothing moves) when an argument is NaN or infinite.
     */
    fun teleport(position: Vector3f, rotation: Vector3f? = null): Boolean
}

/**
 * A raycast vehicle, from `getComponent<ScriptVehicle>()` or `component("Vehicle")`. Set [throttle],
 * [steering], [brake] and [handBrake] every frame or fixed step; the physics step turns them into wheel forces. Values
 * are clamped.
 */
interface ScriptVehicle {
    /** -1 (full reverse) to 1 (full forward). */
    var throttle: Float

    /** -1 (left) to 1 (right). */
    var steering: Float

    /** 0 (off) to 1 (full brake). */
    var brake: Float

    /** 0 (off) to 1 (full hand brake): brakes the wheels with a hand brake torque (usually the rear ones). */
    var handBrake: Float

    /** Speed along [forward] in m/s; negative while reversing. */
    val speed: Float

    /** The chassis forward direction in world space (a copy). */
    val forward: Vector3f

    val groundedWheels: Int

    /**
     * Engine speed in revolutions per minute after the last physics step, between the vehicle's `engine.minRpm` (idle)
     * and `engine.maxRpm`; 0 before the first step. Never negative, in reverse either. It is the engine's setting, not
     * the wheels': a vehicle that drives no wheel (a sled) still idles and revs with [throttle].
     */
    val rpm: Float

    /** Gear after the last physics step: 1 is first gear, 0 neutral (and before the first step), -1 first reverse. */
    val gear: Int

    /** Each wheel's state after the last physics step, in the vehicle's wheel order (a new snapshot on each read). */
    val wheels: List<ScriptWheel>
}

/** What one wheel of a [ScriptVehicle] did during the last physics step (read only; zero before the first step). */
interface ScriptWheel {
    val grounded: Boolean

    /** How far the suspension is compressed from full extension, in metres. */
    val compression: Float

    /** Steering angle in radians; positive steers right. */
    val steerAngle: Float

    /** Spin speed in rad/s, positive when rolling forward. */
    val angularVelocity: Float

    /** Spin angle in radians, from 0 to 2π. */
    val rotationAngle: Float

    /** Force pressing the wheel on the ground, in newtons. */
    val load: Float

    /** |wheel surface speed − ground speed| / ground speed: high while spinning up or locked. */
    val longitudinalSlip: Float

    /** Angle between the wheel's heading and its ground velocity, in radians: high while drifting. */
    val lateralSlip: Float

    /** World-space point where the wheel touches the ground (a copy); null while not [grounded]. */
    val contactPoint: Vector3f?

    /** Surface id under the wheel (`"asphalt"`, `"grass"`...); null while not [grounded] or when none is known. */
    val contactSurface: String?
}

interface ScriptScene {
    fun find(name: String): ScriptEntity?
    fun findAll(name: String): List<ScriptEntity>

    val name: String

    /** The scene's clouds; null when its root has no Cloud Layer. */
    val clouds: ScriptClouds? get() = null

    /**
     * Enters the scene called [sceneName] as saved once this frame is done, even when it is the running scene or was
     * entered before; false when there is none. Values that must survive go in `ctx.saves.data`.
     */
    fun load(sceneName: String): Boolean

    /**
     * Removes [entity] and its children from the running scene once every script has run this frame; their own scripts
     * get `onDestroy` on the next frame. False when [entity] is not in the running scene (already destroyed, or the root).
     */
    fun destroy(entity: ScriptEntity): Boolean = false

    /**
     * Restarts the running scene as the pause menu's Restart does, once this frame is done: an exported game restores
     * the current scene as it was when it became current, editor Play restarts from the pre-play state. False when
     * restarting is unavailable.
     */
    fun restart(): Boolean = false

    /**
     * Creates [prefab] in the running scene at once and returns it: a project prefab by asset path
     * (`Prefabs/Snowball.prefab`) or an engine prefab by id (`crate`, `barrel`, `bench`, `point_light`...). It is placed
     * at the world [position] (the prefab's own when null), under [parent] (the top of the scene when null); its
     * scripts start on the next frame. Null, with a warning in the console, when the prefab cannot be created, the
     * position is NaN or infinite, or [parent] is not in the running scene.
     */
    fun spawn(prefab: String, position: Vector3f? = null, parent: ScriptEntity? = null): ScriptEntity? = null

    /**
     * Creates a primitive as the editor's Create menu does: [shape] `cube` (1 m), `sphere` (1 m across), `cylinder`
     * (1 m across, 2 m tall) or `plane` (10 m × 10 m), with a mesh, a fitting collider and a [body] `static` (default),
     * `dynamic` or `none`. Placed like [spawn]; null, with a warning, for an unknown shape or body.
     */
    fun spawnPrimitive(
        shape: String, position: Vector3f? = null, parent: ScriptEntity? = null, body: String = "static",
    ): ScriptEntity? = null

    /**
     * Loads [prefabs] (named as for [spawn]) in the background while the game runs, so that spawning them later does
     * not stop it. [onReady] runs once, before the scripts' next update, when everything is loaded or has failed
     * ([ScriptPreload.failures]). A scene change cancels what is still loading, and what is loaded stays. The sounds,
     * UI images and scripts of a prefab are not loaded ahead.
     */
    fun preload(prefabs: List<String>, onReady: (ScriptPreload) -> Unit = {}): ScriptPreload
}

/**
 * Facade of an entity's health (name "Health"), read only: damage and healing go through combat (hits, damage
 * events), not scripts.
 */
interface ScriptHealth {
    val current: Float
    val max: Float
    /** True once [current] reached 0. */
    val dead: Boolean
}

/** Component name "AudioSource". */
interface ScriptAudioSource {
    var volume: Float
    var loops: Boolean
    val isPlaying: Boolean

    /**
     * Playback speed and pitch: 1 as the file, 2 an octave higher and twice as fast, 0.5 an octave lower. Clamped to
     * 0.1 to 4; NaN or infinite values are ignored. Doppler counts on top.
     */
    var pitch: Float

    /** Seconds into the clip; set it before or after [play] to start or go on there. */
    var position: Float
    fun play()
    fun stop()
    fun pause()

    /** Moves [volume] evenly to [target] (0 to 1) in [seconds]. Setting [volume] ends it. */
    fun fadeTo(target: Float, seconds: Float)
}

/**
 * Facade of a prefab scatter item (name "ScatterItem"): an entity the terrain spawned from a scatter rule and
 * remembers. Destroying it records it as destroyed; [detach] it before moving or keeping it (picked up, carried).
 */
interface ScriptScatterItem {
    /** Id of the scatter rule that placed the item; empty before it spawned. */
    val ruleId: String
    /** True while the terrain manages the item and records what happens to it (Play, exported game). */
    val isRecording: Boolean
    /**
     * Takes the item out of the terrain: records it as taken (it does not come back when its chunk reloads), keeps its
     * world position, makes it an ordinary scene object and removes this component. False when it was not a managed item.
     */
    fun detach(): Boolean
}

/**
 * Facade of a Nav Agent (name "NavAgent"): walks its entity over the scene's navigation to a [destination] or
 * after a [target], steering round other agents.
 */
interface ScriptNavAgent {
    /** Where it is walking to; null with none. Setting it stops following [target]; setting null stops the agent. */
    var destination: Vector3f?
    /** The entity it follows (re-planning as it moves); null with none. Setting it replaces [destination]. */
    var target: ScriptEntity?
    var run: Boolean
    /** Walking speed (m/s) of a kinematic agent. */
    var speed: Float
    /** Walking distance left along its path (m); 0 with no path. */
    val remainingDistance: Float
    /** `IDLE`, `PLANNING`, `MOVING`, `ARRIVED`, `UNREACHABLE` or `NO_NAVIGATION` (no baked floor under it). */
    val status: String
    val arrived: Boolean
    /** Sends it to [position], running when [run]; stops following [target]. False for a NaN or infinite position. */
    fun setDestination(position: Vector3f, run: Boolean = false): Boolean
    /** Stops where it is and forgets its destination and target. */
    fun stop()
}

/**
 * Facade of an enemy AI (name "Ai"): its brain sees and hears, picks a target of another faction and patrols,
 * chases, attacks or flees. States: `IDLE`, `PATROL`, `ALERT`, `INVESTIGATE`, `CHASE`, `ATTACK`, `FLEE`, `DEAD`.
 */
interface ScriptAi {
    val state: String
    /** Seconds in [state]. */
    val stateTime: Float
    val target: ScriptEntity?
    val seesTarget: Boolean
    val lastKnownPosition: Vector3f
    /** Its side; it fights entities of other factions (the player's is `player`). */
    var faction: String
    /** Makes [target] its target on its next update, as when hit by it or alerted by an ally. */
    fun alert(target: ScriptEntity): Boolean
    /**
     * Enters [state] on its next update whatever it perceives; its brain carries on from there. False for an unknown
     * name and for `DEAD` (health decides that).
     */
    fun forceState(state: String): Boolean
}

/**
 * Facade of an entity's Animator (name "Animator"). Parameters drive its animation controller's transitions. Without a
 * controller (none assigned, or not built yet on the first frame) the setters return false and the getters read 0 or
 * false. Undeclared parameter names work too (as in the controller itself).
 */
interface ScriptAnimator {
    /** True once the Animator runs an animation controller, so parameters have an effect. */
    val hasController: Boolean

    /** The controller state playing on the base layer (the one being left during a crossfade); empty without a controller. */
    val state: String

    /** Sets a float parameter; false without a controller or for a NaN or infinite value. */
    fun setFloat(name: String, value: Float): Boolean

    fun getFloat(name: String): Float

    /** Sets a bool parameter; false without a controller. */
    fun setBool(name: String, value: Boolean): Boolean

    fun getBool(name: String): Boolean

    /** Sets a trigger: it stays set until a transition that uses it fires. False without a controller. */
    fun setTrigger(name: String): Boolean

    /**
     * With a controller, asks for [state]: sets its bool parameter (and clears the previous request) so the
     * controller's transitions go there. Without one, plays the first clip whose name contains [state].
     */
    fun play(state: String)

    /**
     * Where [bone] is in the world: a copy. [bone] is its name in the model, or a humanoid name (`HEAD`, `LEFT_HAND`)
     * on a rig with known bone names. Scripts run before the animation, so it is the pose of the last frame, moved
     * along with the entity since. Null when the model has no such bone, or no skeleton yet.
     */
    fun bonePosition(bone: String): Vector3f?

    /** The rotation of [bone] in the world, like [bonePosition]. */
    fun boneOrientation(bone: String): Quaternionfc?
}

/** Facade of an entity's render material (name "Material"). Colors are RGBA in [0, 1]; setters copy their argument. */
interface ScriptMaterial {
    var color: Vector4f
    var emissive: Vector3f
}

/**
 * Facade of the model an entity shows (name "Renderer"), on any entity with a Render component. Files are read in the
 * background: the entity keeps its look until everything asked for is ready, then its model and material change
 * together. A model that is loaded already shows in the frame of the call, on every entity that asks in that frame.
 * A file that cannot be used is logged as an error and changes nothing. Asking again for what was asked last does
 * nothing.
 */
interface ScriptRenderer {
    /** Asset path of the model shown now; null without one. */
    val model: String?

    /** Asset path of the material file (`.skmat`) shown now; null when the material comes from no file. */
    val material: String?

    /** True until what was asked for is shown or has failed. */
    val loading: Boolean

    /** [path] is an asset path, a GUID or an `engine:` reference. */
    fun setModel(path: String)

    /** [path] is as for [setModel]; null shows the materials of the model itself. The material covers every part. */
    fun setMaterial(path: String?)
}

/** Facade of an entity's UI text (name "UiText"). [key] is a string-table key; [args] fill its format placeholders. */
interface ScriptUiText {
    var key: String
    var args: List<String>

    /** Text color; its alpha fades the outline and the shadow too. */
    var color: Vector4f
    var outlineColor: Vector4f

    /** Width of the edge around the letters in canvas units; 0 draws none. */
    var outlineWidth: Float
    var shadowColor: Vector4f

    /** Offset of the drop shadow in canvas units, right and down; no shadow is drawn while both are 0. */
    var shadowX: Float
    var shadowY: Float
    var visible: Boolean
}

/**
 * Facade of an entity's UI button label (name "UiButton"). [labelKey] is a string-table key; [labelArgs] fill its
 * format placeholders, and an arg written `@some.key` is that key's text in the current language. The label is drawn
 * with the new text from the next frame.
 */
interface ScriptUiButton {
    var labelKey: String
    var labelArgs: List<String>
}

/**
 * Facade of any UI element or canvas (name "UiElement"): a panel, a button, a text. Hiding a panel hides and
 * disables everything below it; a hidden widget loses the focus.
 */
interface ScriptUiElement {
    /** Whether the element and its children are shown; on a canvas, the whole canvas. */
    var visible: Boolean

    /** When false, the element and its children ignore clicks and focus, and buttons use their disabled color. */
    var interactable: Boolean

    /** True while this button, slider or list has the keyboard/gamepad focus. */
    val focused: Boolean

    /** Gives this button, slider or list the keyboard/gamepad focus at the next UI update where it is shown. */
    fun focus()
}

/**
 * Facade of a UI slider (name "UiSlider"). What the player does to it arrives as [ScriptUiEvents.VALUE_CHANGED]; a
 * script's own write sends no event.
 */
interface ScriptUiSlider {
    /** Where the slider stands; a write is clamped to the range and rounded to [step], and NaN is ignored. */
    var value: Float

    val min: Float
    val max: Float

    /** Distance between two values, and what one press of left or right adds; 0 slides freely (5% a press). */
    var step: Float

    /** When false, the slider is dimmed and ignores the mouse, the keyboard and the gamepad. */
    var enabled: Boolean

    /**
     * Sets the ends of the track and brings [value] back between them. False, with nothing changed, when [min] is
     * greater than [max] or one of them is NaN or infinite.
     */
    fun setRange(min: Float, max: Float): Boolean
}

/** Facade of a UI progress bar (name "UiProgressBar"). */
interface ScriptUiProgressBar {
    /** How much is filled, 0 to 1; a write is clamped, and NaN is ignored. */
    var value: Float
}

/** Facade of a UI text input (name "UiTextInput"): what the player typed into it. */
interface ScriptUiTextInput {
    /** The typed text; a script may set it (a default name), clipped to [maxLength] characters. */
    var text: String

    /** Most characters the field takes. */
    val maxLength: Int

    /** True while the field's on-screen keyboard is open. */
    val keyboardOpen: Boolean
}

interface ScriptInput : ScriptLocalPlayers {
    fun isKeyDown(key: Int): Boolean
    fun isKeyPressed(key: Int): Boolean
    fun isKeyReleased(key: Int): Boolean
    fun isMouseButtonDown(button: Int): Boolean

    /** Value of a named action in [-1, 1]; 0 when unknown. */
    fun action(name: String): Float

    /** True while the named action is held (its context active and not shadowed). */
    fun isActionDown(name: String): Boolean = false

    /** True on the frame the named action was pressed; the first query of an action never is. */
    fun wasActionPressed(name: String): Boolean = false

    /**
     * Pushes input context [context] (e.g. "vehicle") with [priority] (higher is on top) and [blocking]: "none" (lower
     * contexts keep everything), "consume" (they lose the sources this context binds) or "all" (they are silenced).
     * Returns a handle for [popContext], or -1 when contexts are unsupported. Popped automatically when the script is
     * destroyed, hot reloaded or fails.
     */
    fun pushContext(context: String, priority: Int, blocking: String): Int = -1

    /**
     * Pushes input context [context] with the priority and blocking set for it in the project's input actions
     * (Project Settings > Input). A context the project does not define gets priority 0 and "consume".
     * Returns a handle for [popContext], or -1 when contexts are unsupported.
     */
    fun pushContext(context: String): Int = -1

    /** Pops a context pushed by this script; false when the handle is unknown or already popped. */
    fun popContext(handle: Int): Boolean = false
}

/** Local multiplayer, one gamepad per player; members of [ScriptInput] (`ctx.input.player(1)`). */
interface ScriptLocalPlayers {
    /**
     * Local player [index]'s input (0-based: player 0 = first gamepad, player 1 = second): the same action reads, from
     * that player's gamepad only. The keyboard and mouse belong to no player, so its key and mouse reads are always
     * false. Contexts it pushes are this script's, on the shared stack. Throws for an index outside 0..3; inert (never
     * connected, everything 0) where local players are unsupported.
     */
    fun player(index: Int): ScriptInput = InertPlayerInput

    /** Local players whose gamepad is connected. */
    val playerCount: Int get() = 0

    /** For a [player] view, true while that player's gamepad is connected; the single-player input always is. */
    val isConnected: Boolean get() = true
}

private object InertPlayerInput : ScriptInput {
    override fun isKeyDown(key: Int) = false
    override fun isKeyPressed(key: Int) = false
    override fun isKeyReleased(key: Int) = false
    override fun isMouseButtonDown(button: Int) = false
    override fun action(name: String) = 0f
    override val isConnected: Boolean get() = false
}

interface ScriptPhysics {
    val gravity: Vector3f

    /** Distance to the closest hit along from->to, or null. */
    fun raycast(from: Vector3f, to: Vector3f): Float?

    /** The closest hit along from->to with the entity it struck, or null. */
    fun raycastHit(from: Vector3f, to: Vector3f): ScriptRaycastHit? = null

    /**
     * Entities whose colliders touch a box centred at [center] with [halfExtents], turned [yawDegrees] around world Y.
     * Nearest first, each once; triggers and colliders that belong to no entity (terrain) are left out.
     */
    fun overlapBox(center: Vector3f, halfExtents: Vector3f, yawDegrees: Float = 0f): List<ScriptEntity> = emptyList()
}

/** What [ScriptPhysics.raycastHit] struck. Vectors are copies. */
interface ScriptRaycastHit {
    /** The entity owning the hit collider; null for colliders that belong to no entity (terrain). */
    val entity: ScriptEntity?

    /** World-space hit position. */
    val point: Vector3f

    /** World-space surface normal at [point]. */
    val normal: Vector3f

    val distance: Float
}

/**
 * `ctx.saves`: save slots of the running game (terrain state, game clock and every registered save section). Slot names
 * are 1 to 64 letters, digits, '-' or '_'. Nothing here throws: a failure returns false and is logged in the console.
 */
interface ScriptSaves {
    /** Saves the running scene in [slot], replacing it. False when saving is unavailable or failed. */
    fun save(slot: String): Boolean

    /** Loads [slot] into the running scene now. False when the slot is empty, from another engine version, or unreadable. */
    fun load(slot: String): Boolean

    fun exists(slot: String): Boolean

    /** Names of the slots that hold a save, sorted. */
    fun slots(): List<String>

    /** Deletes [slot]; false when it held nothing. */
    fun delete(slot: String): Boolean

    /**
     * The game's own values, kept in every slot [save] writes and put back by [load] (the pause menu's Save and Load
     * too); [ScriptSaveEvents.LOADED] follows a load. Shared by every script of the game, across scenes, and emptied
     * when Play starts. Values: null, Boolean, Int, Long, Float, Double, String, Vector3f (copied), and lists and
     * string-keyed maps of these; a value of another type is left out of the save with a console warning.
     */
    val data: MutableMap<String, Any?> get() = mutableMapOf()
}

/** Save events scripts receive through [ScriptEvents.on], sent before the scripts' next update. */
object ScriptSaveEvents {
    /** A save slot was loaded (by a script or the pause menu) and [ScriptSaves.data] holds its values; no payload. */
    const val LOADED = "saves.loaded"
}

object NoScriptSaves : ScriptSaves {
    override fun save(slot: String) = false
    override fun load(slot: String) = false
    override fun exists(slot: String) = false
    override fun slots() = emptyList<String>()
    override fun delete(slot: String) = false
}

interface ScriptEvents {
    /**
     * Custom string-keyed events, usable across languages. Handlers are removed when the script is destroyed. The engine
     * also sends every gameplay event here under its event name (`trick.completed`, `inventory.added`, `gameplay.hit`, …):
     * the payload is a read-only map of script types (entities, `{itemId, count}` for item stacks, vector copies), or a
     * typed facade for [ScriptAiEvents]. [ScriptAnimationEvents] and [ScriptUiEvents] arrive here too.
     * An event emitted in `onCreate` is held until every script of the scene has run its first `onCreate`, so
     * scripts created later receive it; one emitted anywhere else is sent at once.
     */
    fun on(name: String, handler: (Any?) -> Unit)
    fun emit(name: String, payload: Any? = null)

    /** Makes a noise at [position] that AIs hear within [loudness] m times their hearing range; this entity made it. */
    fun publishNoise(position: Vector3f, loudness: Float) {}
}

/** Engine events scripts receive through [ScriptEvents.on], sent before the scripts' next update. */
object ScriptAiEvents {
    /** An AI changed state; the payload is a [ScriptAiStateChange]. */
    const val STATE_CHANGED = "ai.state_changed"
    /** An AI noticed a target; the payload is a [ScriptAiTargetSpotted]. */
    const val TARGET_SPOTTED = "ai.target_spotted"
}

interface ScriptAiStateChange {
    val entity: ScriptEntity
    val from: String
    val to: String
}

interface ScriptAiTargetSpotted {
    val entity: ScriptEntity
    val target: ScriptEntity
}

/** Animation events scripts receive through [ScriptEvents.on], sent before the scripts' next update. */
object ScriptAnimationEvents {
    /** An event marker of a controller state's clip was crossed; the payload is a [ScriptAnimationEvent]. */
    const val EVENT = "animation.event"
}

interface ScriptAnimationEvent {
    /** The animated entity. */
    val entity: ScriptEntity
    /** The marker's name (e.g. `footstep`). */
    val name: String
    /** The controller state whose clip holds the marker. */
    val state: String
}

/** Game UI events scripts receive through [ScriptEvents.on], sent before the scripts' next update. */
object ScriptUiEvents {
    /** A button was clicked, tapped or confirmed with keyboard or gamepad; the payload is a [ScriptUiClick]. */
    const val CLICKED = "ui.clicked"
    /** The focused widget changed (navigation or pointer); the payload is a [ScriptUiFocusChange]. */
    const val FOCUS_CHANGED = "ui.focus_changed"

    /**
     * The pointer went to another widget, whatever has the focus; the payload is a [ScriptUiFocusChange]. A finger
     * hovers only while it touches.
     */
    const val HOVER_CHANGED = "ui.hover_changed"

    /** A text input was submitted (Enter, or Done on its on-screen keyboard); the payload is a [ScriptUiTextSubmit]. */
    const val TEXT_SUBMITTED = "ui.text_submitted"

    /** The player moved a slider (drag, click, keyboard or gamepad); the payload is a [ScriptUiSliderChange]. */
    const val VALUE_CHANGED = "ui.value_changed"
}

interface ScriptUiSliderChange {
    /** The slider's entity. */
    val entity: ScriptEntity

    /** Its new value. */
    val value: Float
}

interface ScriptUiTextSubmit {
    /** The text input's entity. */
    val entity: ScriptEntity

    /** The text it holds. */
    val text: String
}

interface ScriptUiClick {
    /** The clicked button's entity. */
    val entity: ScriptEntity
}

interface ScriptUiFocusChange {
    /** The widget the focus or the pointer left; null for none. */
    val from: ScriptEntity?

    /** The widget that has the focus or the pointer now; null for none. */
    val to: ScriptEntity?
}

/** The scene's baked navigation: the floor characters can walk on. */
interface ScriptNavigation {
    /** The path from [from] to [to] (searched now); no points when either end is off the walkable floor. */
    fun findPath(from: Vector3f, to: Vector3f): ScriptNavPath
    /** The walkable point nearest [position] within [maxDistance] m; null when none. */
    fun nearestWalkable(position: Vector3f, maxDistance: Float = 2f): Vector3f?
    fun isWalkable(position: Vector3f): Boolean
}

/** A path's corner points, start first. */
interface ScriptNavPath {
    val points: List<Vector3f>
    /** `COMPLETE`; `PARTIAL` (the goal is unreachable: it ends at the nearest reachable point); `FAILED` (no points). */
    val status: String
    val complete: Boolean
    /** Walking length along [points] (m). */
    val length: Float
}

object NoScriptNavigation : ScriptNavigation {
    override fun findPath(from: Vector3f, to: Vector3f): ScriptNavPath = NoScriptNavPath
    override fun nearestWalkable(position: Vector3f, maxDistance: Float): Vector3f? = null
    override fun isWalkable(position: Vector3f) = false
}

private object NoScriptNavPath : ScriptNavPath {
    override val points = emptyList<Vector3f>()
    override val status = "FAILED"
    override val complete = false
    override val length = 0f
}

interface ScriptTime {
    /** Seconds since the previous frame; in `onFixedUpdate`, [fixedDeltaTime]. */
    val deltaTime: Float

    /** Seconds per physics step: 1 / the project's physics rate. */
    val fixedDeltaTime: Float

    /** Seconds since Play started; advances once per frame. */
    val elapsed: Float
}

/** A deterministic random sequence: the same seed gives the same values on every run. */
interface ScriptRandomStream {
    /** Uniform in [0, [until]). */
    fun nextInt(until: Int): Int

    /** Uniform in [[from], [until]). */
    fun nextInt(from: Int, until: Int): Int

    /** Uniform in [0, 1). */
    fun nextFloat(): Float

    /** Uniform in [[min], [max]). */
    fun range(min: Float, max: Float): Float

    fun chance(p: Float): Boolean
}

/**
 * `ctx.random`: draws come from this script's own stream (named after its file), so other scripts and
 * systems drawing more or less never change its values. Every Play run starts again from [seed].
 */
interface ScriptRandom : ScriptRandomStream {
    /** The game's seed: the project setting, unless overridden at launch or by [reseed]. */
    val seed: Long

    /** The shared stream called [name]; scripts using the same name draw from the same sequence. */
    fun stream(name: String): ScriptRandomStream

    /** Switches the whole game to [seed] and rewinds every stream (e.g. a new run with a typed seed). */
    fun reseed(seed: Long)
}

interface ScriptLog {
    fun info(message: String)
    fun warn(message: String)
    fun error(message: String)
}

/**
 * Base class of every `.kts` script. The script body registers lifecycle callbacks:
 * ```
 * onCreate { ctx -> ctx.log.info("hello") }
 * onUpdate { ctx, dt -> ctx.entity.transform.position.x += dt }
 * onCollisionEnter { ctx, hit -> ctx.log.info("hit ${'$'}{hit.other.name} with ${'$'}{hit.impulse}") }
 * ```
 */
@Suppress("TooManyFunctions")
abstract class SkateScript : Script {
    private var create: ((ScriptContext) -> Unit)? = null
    private var update: ((ScriptContext, Float) -> Unit)? = null
    private var fixedUpdate: ((ScriptContext, Float) -> Unit)? = null
    private var destroy: ((ScriptContext) -> Unit)? = null
    private var collisionEnter: ((ScriptContext, ScriptCollision) -> Unit)? = null
    private var collisionExit: ((ScriptContext, ScriptEntity) -> Unit)? = null
    private var triggerEnter: ((ScriptContext, ScriptEntity) -> Unit)? = null
    private var triggerExit: ((ScriptContext, ScriptEntity) -> Unit)? = null
    private var register: ((ScriptHooks) -> Unit)? = null

    fun onCreate(block: (ScriptContext) -> Unit) { create = block }
    fun onUpdate(block: (ScriptContext, Float) -> Unit) { update = block }
    fun onFixedUpdate(block: (ScriptContext, Float) -> Unit) { fixedUpdate = block }
    fun onDestroy(block: (ScriptContext) -> Unit) { destroy = block }
    fun onCollisionEnter(block: (ScriptContext, ScriptCollision) -> Unit) { collisionEnter = block }
    fun onCollisionExit(block: (ScriptContext, ScriptEntity) -> Unit) { collisionExit = block }
    fun onTriggerEnter(block: (ScriptContext, ScriptEntity) -> Unit) { triggerEnter = block }
    fun onTriggerExit(block: (ScriptContext, ScriptEntity) -> Unit) { triggerExit = block }

    /** Project scripts (the `.kts` files in `Code/`): registers hooks when the project loads. */
    fun onRegister(block: (ScriptHooks) -> Unit) { register = block }

    override fun onCreate(ctx: ScriptContext) { create?.invoke(ctx) }
    override fun onUpdate(ctx: ScriptContext, dt: Float) { update?.invoke(ctx, dt) }
    override fun onFixedUpdate(ctx: ScriptContext, dt: Float) { fixedUpdate?.invoke(ctx, dt) }
    override fun onDestroy(ctx: ScriptContext) { destroy?.invoke(ctx) }
    override fun onCollisionEnter(ctx: ScriptContext, collision: ScriptCollision) {
        collisionEnter?.invoke(ctx, collision)
    }
    override fun onCollisionExit(ctx: ScriptContext, other: ScriptEntity) { collisionExit?.invoke(ctx, other) }
    override fun onTriggerEnter(ctx: ScriptContext, other: ScriptEntity) { triggerEnter?.invoke(ctx, other) }
    override fun onTriggerExit(ctx: ScriptContext, other: ScriptEntity) { triggerExit?.invoke(ctx, other) }
    override fun onRegister(hooks: ScriptHooks) { register?.invoke(hooks) }
}
