package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.loading.AssetPreloader
import com.pafoid.skate.engine.assets.loading.LookLoader
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.random.RandomService
import com.pafoid.skate.engine.ecs.random.RandomStream
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.CharacterStatus
import com.pafoid.skate.engine.gameplay.achievements.AchievementService
import com.pafoid.skate.engine.gameplay.currency.CurrencyService
import com.pafoid.skate.engine.gameplay.currency.ShopService
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.quests.QuestService
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputContextStack
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.net.online.GameLeaderboards
import com.pafoid.skate.engine.net.online.Online
import com.pafoid.skate.engine.net.session.NetSession
import com.pafoid.skate.engine.physics3d.BodyDescription
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.scripting.api.NoScriptAchievements
import com.pafoid.skate.engine.scripting.api.NoScriptControls
import com.pafoid.skate.engine.scripting.api.NoScriptCurrency
import com.pafoid.skate.engine.scripting.api.NoScriptGame
import com.pafoid.skate.engine.scripting.api.NoScriptLeaderboards
import com.pafoid.skate.engine.scripting.api.NoScriptNavigation
import com.pafoid.skate.engine.scripting.api.NoScriptNet
import com.pafoid.skate.engine.scripting.api.NoScriptQuests
import com.pafoid.skate.engine.scripting.api.NoScriptReplay
import com.pafoid.skate.engine.scripting.api.NoScriptSaves
import com.pafoid.skate.engine.scripting.api.NoScriptShop
import com.pafoid.skate.engine.scripting.api.NoScriptSkills
import com.pafoid.skate.engine.scripting.api.NoScriptStats
import com.pafoid.skate.engine.scripting.api.NoScriptWeapons
import com.pafoid.skate.engine.scripting.api.ScriptAchievements
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.ScriptAudioSource
import com.pafoid.skate.engine.scripting.api.ScriptCharacter
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptControls
import com.pafoid.skate.engine.scripting.api.ScriptCurrency
import com.pafoid.skate.engine.scripting.api.ScriptDestructible
import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptGame
import com.pafoid.skate.engine.scripting.api.ScriptHealth
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboards
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptMaterial
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.api.ScriptPreload
import com.pafoid.skate.engine.scripting.api.ScriptQuests
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.ScriptRandom
import com.pafoid.skate.engine.scripting.api.ScriptRandomStream
import com.pafoid.skate.engine.scripting.api.ScriptRenderer
import com.pafoid.skate.engine.scripting.api.ScriptReplay
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.ScriptSaves
import com.pafoid.skate.engine.scripting.api.ScriptScatterItem
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.api.ScriptShop
import com.pafoid.skate.engine.scripting.api.ScriptSkills
import com.pafoid.skate.engine.scripting.api.ScriptStats
import com.pafoid.skate.engine.scripting.api.ScriptTime
import com.pafoid.skate.engine.scripting.api.ScriptTransform
import com.pafoid.skate.engine.scripting.api.ScriptUiButton
import com.pafoid.skate.engine.scripting.api.ScriptUiElement
import com.pafoid.skate.engine.scripting.api.ScriptUiProgressBar
import com.pafoid.skate.engine.scripting.api.ScriptUiSlider
import com.pafoid.skate.engine.scripting.api.ScriptUiText
import com.pafoid.skate.engine.scripting.api.ScriptUiTextInput
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import com.pafoid.skate.engine.scripting.api.ScriptWeapons
import com.pafoid.skate.engine.scripting.api.ScriptWorldText
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIProgressBarComponent
import com.pafoid.skate.engine.ui.UISliderComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.engine.ui.UiTextEditing
import com.pafoid.skate.engine.ui.UiWidgetMath
import com.pafoid.skate.engine.ui.replay.ReplayRequestSystem
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.reflect.KClass

/** Engine-side providers the runtime needs. Defaults are inert so the runtime works without them. */
@Suppress("LongParameterList")
class ScriptServices(
    val input: ScriptInput = NoOpScriptInput,
    val physics: ScriptPhysics = NoOpScriptPhysics,
    val scenes: ScriptSceneSwitcher = NoOpScriptSceneSwitcher,
    val random: RandomService = RandomService(),
    val inputContexts: InputContextStack? = null,
    /** The game's save slots (`ctx.saves`), read at each call; null when saving is unavailable (no project open). */
    val saves: () -> GameSaves? = { null },
    val teleport: (GameObject) -> Unit = {},
    /** The project's input context by id (priority, blocking) for `pushContext(id)`; null when the project has none. */
    val projectContext: (String) -> ProjectContext? = { null },
    val navigation: ScriptNavigation = NoScriptNavigation,
    val noise: (NoiseEvent) -> Unit = {},
    /** Restarts the running scene as the pause menu does (deferred to the end of the frame); null when unavailable. */
    val restart: (() -> Unit)? = null,
    /** `ctx.game`: master volume, language and quitting. */
    val game: ScriptGameControls = ScriptGameControls(),
    /** `ctx.saves.data`, shared by every script; the engine registers it with the game's saves. */
    val saveData: ScriptSaveData = ScriptSaveData(),
    /** What `ctx.scene.spawn` creates; without an engine only primitives spawn. */
    val spawner: ScriptSpawner = NoScriptSpawner,
    /** `ctx.leaderboards`, read at each call: the game's [Online] leaderboards, local only until a run starts them. */
    val leaderboards: () -> GameLeaderboards = { Online.leaderboards },
    /** `ctx.net`, read at each call: the run's online session; null without one (tools, tests). */
    val net: () -> NetSession? = { null },
    /** `ctx.achievements`; the engine's service, null without one (tools, tests). */
    val achievements: AchievementService? = null,
    /** `ctx.quests`; the engine's service, null without one (tools, tests). */
    val quests: QuestService? = null,
    /** `ctx.currency`; the engine's service, null without one (tools, tests). */
    val currency: CurrencyService? = null,
    /** `ctx.shop`; the engine's service, null without one (tools, tests). */
    val shops: ShopService? = null,
    /** The items `ctx.shop` sells; null without a database (tools, tests). */
    val items: ItemDatabase? = null,
    /** `ctx.weapons`; the game's weapon library, null without one (tools, tests). */
    val weapons: WeaponLibrary? = null,
    /** `ctx.skills`; the engine's skills, null without them (tools, tests). */
    val skills: ScriptSkillServices? = null,
    /** `ctx.controls`; the game's actions and the player's bindings, null without an input system (tools, tests). */
    val controls: ScriptControlServices? = null,
    /** `ctx.replay`, read at each call; null without a replay system (tools, tests). */
    val replay: () -> ReplayRequestSystem? = { null },
    /** Publishes a gameplay event on the engine's bus (a weapon given by a script); a no-op without one. */
    val publish: (GameplayEvent) -> Unit = {},
    /** Loads what `ScriptRenderer` swaps in; null without an engine (tools, tests): nothing is swapped. */
    val looks: LookLoader? = null,
    /** `ctx.scene.preload`; null without an engine (tools, tests): nothing is loaded ahead. */
    val preloader: AssetPreloader? = null,
) {
    val facadeEnv: ScriptFacadeEnv = ScriptFacadeEnv(looks, teleport)
}

class ScriptFacadeEnv(
    val looks: LookLoader? = null,
    /** Moves the object's body to its Transform pose and clears its motion; a no-op without a physics system. */
    val teleport: (GameObject) -> Unit = {},
)

/** Facades with no engine behind them (tests, tools): teleport only writes the Transform and velocities. */
val NoFacadeEnv = ScriptFacadeEnv()

/** Engine-side scene switching. [request] returns whether a scene with that name exists; the switch itself is deferred. */
interface ScriptSceneSwitcher {
    val currentName: String
    fun request(name: String): Boolean

    /** Asks for a restart of the running scene, applied after the current update; false when unavailable. */
    fun restart(): Boolean = false
}

object NoOpScriptSceneSwitcher : ScriptSceneSwitcher {
    override val currentName = ""
    override fun request(name: String) = false
}

object NoOpScriptInput : ScriptInput {
    override fun pushContext(context: String) = -1
    override fun isKeyDown(key: Int) = false
    override fun isKeyPressed(key: Int) = false
    override fun isKeyReleased(key: Int) = false
    override fun isMouseButtonDown(button: Int) = false
    override fun action(name: String) = 0f
    override fun isActionDown(name: String) = false
    override fun wasActionPressed(name: String) = false
    override fun pushContext(context: String, priority: Int, blocking: String) = -1
    override fun popContext(handle: Int) = false
}

object NoOpScriptPhysics : ScriptPhysics {
    override val gravity: Vector3f = Vector3f(0f, -9.81f, 0f)
    override fun raycast(from: Vector3f, to: Vector3f): Float? = null
}

/** Whitelist of component facades scripts may obtain; other domains can register more. */
object ScriptFacades {
    private val factories = mutableMapOf<KClass<*>, (GameObject, ScriptFacadeEnv) -> Any?>()

    private val names = mutableMapOf<String, KClass<*>>()

    /** Every registered facade type with its lookup name; null when only Kotlin scripts can ask for it. */
    val components: Map<KClass<*>, String?>
        get() = factories.keys.associateWith { type -> names.entries.firstOrNull { it.value == type }?.key }

    init {
        registerWithEnv(ScriptRigidBody::class) { go, env ->
            go.getComponent<RigidBody3D>()?.let { body -> RigidBodyFacade(body, go, env) }
                ?: go.getComponent<CharacterBody3D>()?.let { body -> RigidBodyFacade(body, go, env) }
        }
        registerName("RigidBody", ScriptRigidBody::class)

        register(ScriptAudioSource::class) { go ->
            go.getComponent<AudioComponent>()?.let { AudioSourceFacade(it) }
        }
        registerName("AudioSource", ScriptAudioSource::class)

        register(ScriptMaterial::class) { go ->
            go.getComponent<RenderComponent>()?.let { render -> render.material?.let { MaterialFacade(render, it) } }
        }
        registerName("Material", ScriptMaterial::class)

        registerWithEnv(ScriptRenderer::class) { go, env ->
            go.getComponent<RenderComponent>()?.let { RendererFacade(it, env.looks) }
        }
        registerName("Renderer", ScriptRenderer::class)

        register(ScriptWorldText::class) { go -> go.getComponent<WorldTextComponent>()?.let { WorldTextFacade(it) } }
        registerName("WorldText", ScriptWorldText::class)

        register(ScriptUiText::class) { go ->
            go.getComponent<UITextComponent>()?.let { UiTextFacade(it) }
        }
        registerName("UiText", ScriptUiText::class)

        register(ScriptUiButton::class) { go ->
            go.getComponent<UIButtonComponent>()?.let { UiButtonFacade(it) }
        }
        registerName("UiButton", ScriptUiButton::class)

        register(ScriptUiSlider::class) { go -> go.getComponent<UISliderComponent>()?.let { UiSliderFacade(it) } }
        registerName("UiSlider", ScriptUiSlider::class)

        register(ScriptUiProgressBar::class) { go ->
            go.getComponent<UIProgressBarComponent>()?.let { UiProgressBarFacade(it) }
        }
        registerName("UiProgressBar", ScriptUiProgressBar::class)

        register(ScriptUiElement::class) { go ->
            val element = go.getComponent<UIElementComponent>()
            val canvas = go.getComponent<UICanvasComponent>()
            if (element == null && canvas == null) null else UiElementFacade(element, canvas)
        }
        registerName("UiElement", ScriptUiElement::class)

        register(ScriptUiTextInput::class) { go ->
            go.getComponent<UITextInputComponent>()?.let { UiTextInputFacade(it) }
        }
        registerName("UiTextInput", ScriptUiTextInput::class)

        register(ScriptVehicle::class) { go -> vehicleFacadeOf(go) }
        registerName("Vehicle", ScriptVehicle::class)

        registerWithEnv(ScriptVehicleDriver::class) { go, env ->
            go.getComponent<VehicleDriverComponent>()?.let { VehicleDriverFacade(it, go, env) }
        }
        registerName("VehicleDriver", ScriptVehicleDriver::class)

        register(ScriptDrivingPath::class) { go ->
            go.getComponent<DrivingPathComponent>()?.let { DrivingPathFacade(it) }
        }
        registerName("DrivingPath", ScriptDrivingPath::class)

        register(ScriptScatterItem::class) { go -> go.getComponent<ScatterItem>()?.let { ScatterItemFacade(it) } }
        registerName("ScatterItem", ScriptScatterItem::class)

        registerWithEnv(ScriptNavAgent::class) { go, env -> go.getComponent<NavAgentComponent>()?.let { NavAgentFacade(it, go, env) } }
        registerName("NavAgent", ScriptNavAgent::class)

        registerWithEnv(ScriptAi::class) { go, env -> go.getComponent<AiComponent>()?.let { AiFacade(it, env) } }
        registerName("Ai", ScriptAi::class)

        register(ScriptHealth::class) { go -> go.getComponent<HealthComponent>()?.let { HealthFacade(it) } }
        registerName("Health", ScriptHealth::class)

        register(ScriptAnimator::class) { go -> go.getComponent<Animator>()?.let { AnimatorFacade(it, go) } }
        registerName("Animator", ScriptAnimator::class)

        register(ScriptRagdoll::class) { go -> go.getComponent<RagdollComponent>()?.let { RagdollFacade(it) } }
        registerName("Ragdoll", ScriptRagdoll::class)

        register(ScriptCharacter::class) { go -> CharacterStatus.of(go)?.let { CharacterFacade(go) } }
        registerName("Character", ScriptCharacter::class)

        register(ScriptDestructible::class) { go ->
            go.getComponent<DestructibleComponent>()?.let { DestructibleFacade(it) }
        }
        registerName("Destructible", ScriptDestructible::class)

        register(ScriptParticleEmitter::class) { go ->
            go.getComponent<ParticleEmitter>()?.let { ParticleEmitterFacade(it) }
        }
        registerName("ParticleEmitter", ScriptParticleEmitter::class)

        registerWithEnv(ScriptFollowCamera::class) { go, env ->
            go.getComponent<FollowCameraComponent>()?.let { FollowCameraFacade(it, go, env) }
        }
        registerName("FollowCamera", ScriptFollowCamera::class)

        registerWithEnv(ScriptMountRider::class) { go, env ->
            go.getComponent<MountRiderComponent>()?.let { MountRiderFacade(it, go, env) }
        }
        registerName("MountRider", ScriptMountRider::class)
    }

    fun <T : Any> register(type: KClass<T>, factory: (GameObject) -> T?) {
        factories[type] = { go, _ -> factory(go) }
    }

    fun <T : Any> registerWithEnv(type: KClass<T>, factory: (GameObject, ScriptFacadeEnv) -> T?) {
        factories[type] = factory
    }

    fun registerName(name: String, type: KClass<*>) {
        names[name] = type
    }

    fun create(name: String, go: GameObject, env: ScriptFacadeEnv = NoFacadeEnv): Any? = names[name]?.let { create(it, go, env) }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> create(type: KClass<T>, go: GameObject, env: ScriptFacadeEnv = NoFacadeEnv): T? = factories[type]?.invoke(go, env) as T?
}

/** [body] is a [RigidBody3D] or a [CharacterBody3D]. */
private class RigidBodyFacade(
    private val body: IPhysicsBody3D,
    private val go: GameObject,
    private val env: ScriptFacadeEnv,
) : ScriptRigidBody {
    override var mass: Float
        get() = when (body) {
            is RigidBody3D -> body.mass
            is CharacterBody3D -> body.mass
            else -> 0f
        }
        set(value) {
            when (body) {
                is RigidBody3D -> body.mass = value
                is CharacterBody3D -> body.mass = value
            }
        }
    override var gravityScale: Float
        get() = when (body) {
            is RigidBody3D -> body.gravityScale
            is CharacterBody3D -> body.gravityScale
            else -> 1f
        }
        set(value) {
            if (!value.isFinite()) return
            when (body) {
                is RigidBody3D -> body.gravityScale = value
                is CharacterBody3D -> body.gravityScale = value
            }
        }

    /** A live body gets the change at once; one not built yet reads [RigidBody3D.useCCD] when it is. */
    override var useCCD: Boolean
        get() = (body as? RigidBody3D)?.useCCD ?: false
        set(value) {
            val rb = body as? RigidBody3D ?: return
            if (rb.useCCD == value) return
            rb.useCCD = value
            val raw = rb.rawBody ?: return
            val radius = if (value) BodyDescription.of(go)?.ccdRadius else null
            if (radius != null) raw.setContinuousCollision(radius, radius) else raw.setContinuousCollision(0f, 0f)
        }
    override var linearVelocity: Vector3f
        get() = Vector3f(body.linearVelocity)
        set(value) { body.linearVelocity = Vector3f(value) }
    override var angularVelocity: Vector3f
        get() = Vector3f(body.angularVelocity)
        set(value) { body.angularVelocity = Vector3f(value) }

    override fun teleport(position: Vector3f, rotation: Vector3f?): Boolean {
        if (!position.isFinite() || rotation?.isFinite() == false) return false
        val transform = go.getComponent<Transform>() ?: return false
        transform.translation.set(position)
        rotation?.let { transform.rotation.set(it) }
        body.linearVelocity = Vector3f()
        body.angularVelocity = Vector3f()
        env.teleport(go)
        return true
    }
}

private class AudioSourceFacade(private val audio: AudioComponent) : ScriptAudioSource {
    override var volume: Float
        get() = audio.volume
        set(value) = audio.applyVolume(value)
    override var loops: Boolean
        get() = audio.loops
        set(value) = audio.applyLooping(value)
    override val isPlaying: Boolean get() = audio.isPlaying
    override var pitch: Float
        get() = audio.pitch
        set(value) = audio.applyPitch(value)
    override var position: Float
        get() = audio.playbackPosition
        set(value) { audio.playbackPosition = value }
    override fun play() = audio.play()
    override fun stop() = audio.stopPlayback()
    override fun pause() = audio.pause()
    override fun fadeTo(target: Float, seconds: Float) = audio.fadeTo(target, seconds)
}

/** Follows [render] when its material is swapped; [initial] stands in while it shows its model's own materials. */
private class MaterialFacade(private val render: RenderComponent, private val initial: Material) : ScriptMaterial {
    private val material: Material get() = render.material ?: initial

    override var color: Vector4f
        get() = Vector4f(material.baseColor)
        set(value) { material.baseColor.set(value) }
    override var emissive: Vector3f
        get() = Vector3f(material.emissiveFactor)
        set(value) { material.emissiveFactor.set(value) }
}

private class RendererFacade(private val render: RenderComponent, private val looks: LookLoader?) : ScriptRenderer {
    override val model: String? get() = render.model?.path?.let(::shown)
    override val material: String? get() = render.materialPath?.let(::shown)
    override val loading: Boolean get() = looks?.isLoading(render) ?: false

    override fun setModel(path: String) {
        looks?.setModel(render, path)
    }

    override fun setMaterial(path: String?) {
        looks?.setMaterial(render, path)
    }

    private fun shown(path: String): String? = (looks?.assetPath(path) ?: path).ifBlank { null }
}

private class UiTextFacade(private val text: UITextComponent) : ScriptUiText {
    override var key: String
        get() = text.key
        set(value) { text.key = value }
    override var args: List<String>
        get() = text.args
        set(value) { text.args = value.toList() }
    override var color: Vector4f
        get() = Vector4f(text.color)
        set(value) { text.color.set(value) }
    override var outlineColor: Vector4f
        get() = Vector4f(text.outlineColor)
        set(value) { text.outlineColor.set(value) }
    override var outlineWidth: Float
        get() = text.outlineWidth
        set(value) { text.outlineWidth = value.coerceAtLeast(0f) }
    override var shadowColor: Vector4f
        get() = Vector4f(text.shadowColor)
        set(value) { text.shadowColor.set(value) }
    override var shadowX: Float
        get() = text.shadowX
        set(value) { text.shadowX = value }
    override var shadowY: Float
        get() = text.shadowY
        set(value) { text.shadowY = value }
    override var visible: Boolean
        get() = text.gameObject?.getComponent<UIElementComponent>()?.shown ?: true
        set(value) { text.gameObject?.getComponent<UIElementComponent>()?.visible = value }
}

/** Both setters go through [UIButtonComponent.setLabel], which copies the args. */
private class UiButtonFacade(private val button: UIButtonComponent) : ScriptUiButton {
    override var labelKey: String
        get() = button.labelKey
        set(value) { button.setLabel(value, button.labelArgs) }
    override var labelArgs: List<String>
        get() = button.labelArgs
        set(value) { button.setLabel(button.labelKey, value) }
}

private class UiSliderFacade(private val slider: UISliderComponent) : ScriptUiSlider {
    private val element get() = slider.gameObject?.getComponent<UIElementComponent>()

    override var value: Float
        get() = slider.value
        set(value) {
            if (!value.isNaN() && min <= max) slider.value = UiWidgetMath.snap(value, min, max, step)
        }
    override val min: Float get() = slider.min
    override val max: Float get() = slider.max
    override var step: Float
        get() = slider.step
        set(value) { if (value.isFinite()) slider.step = value.coerceAtLeast(0f) }
    override var enabled: Boolean
        get() = element?.interactable ?: true
        set(value) { element?.interactable = value }

    override fun setRange(min: Float, max: Float): Boolean {
        if (!min.isFinite() || !max.isFinite() || min > max) return false
        slider.min = min
        slider.max = max
        value = slider.value
        return true
    }
}

private class UiProgressBarFacade(private val bar: UIProgressBarComponent) : ScriptUiProgressBar {
    override var value: Float
        get() = bar.value
        set(value) { if (!value.isNaN()) bar.value = value.coerceIn(0f, 1f) }
}

/** A script's write goes through [UITextInputComponent.setTextFromUser]'s clipping but does not call `onChanged`. */
private class UiTextInputFacade(private val input: UITextInputComponent) : ScriptUiTextInput {
    override var text: String
        get() = input.text
        set(value) { input.text = UiTextEditing.clip(value, input.maxLength) }
    override val maxLength: Int get() = input.maxLength
    override val keyboardOpen: Boolean get() = input.keyboardOpen
}

/** On a canvas, [visible] is the canvas's own switch (it hides the whole tree), whether or not it has an element. */
private class UiElementFacade(
    private val element: UIElementComponent?,
    private val canvas: UICanvasComponent?,
) : ScriptUiElement {
    override var visible: Boolean
        get() = canvas?.shown ?: element?.shown ?: true
        set(value) {
            if (canvas != null) {
                canvas.visible = value
                canvas.computedVisible = null
            } else if (element != null) {
                element.visible = value
                element.computedVisible = null
            }
        }
    override var interactable: Boolean
        get() = element?.interactable ?: true
        set(value) { element?.interactable = value }
    override val focused: Boolean get() = element?.focused ?: false
    override fun focus() { element?.requestFocus() }
}

private class HealthFacade(private val health: HealthComponent) : ScriptHealth {
    override val current: Float get() = health.current
    override val max: Float get() = health.max
    override val dead: Boolean get() = health.dead
}

/** `TAKEN` is recorded by [ScatterItem.detach] itself. */
private class ScatterItemFacade(private val item: ScatterItem) : ScriptScatterItem {
    override val ruleId: String get() = item.key?.ruleId.orEmpty()
    override val isRecording: Boolean get() = item.isRecording
    override fun detach(): Boolean = item.detach()
}

private class TransformFacade(private val go: GameObject, private val transform: Transform) : ScriptTransform {
    override val position: Vector3f = transform.translation
    override val rotation: Vector3f = transform.rotation
    override val scale: Vector3f = transform.scale
    override val orientation: Quaternionfc get() = Quaternionf(transform.orientation)
    override val worldPosition: Vector3f get() = go.worldPosition
    override val worldOrientation: Quaternionfc get() = go.worldRotation

    override fun setOrientation(orientation: Quaternionfc) {
        if (orientation.isFinite && orientation.lengthSquared() > 0f) transform.setOrientation(orientation)
    }
}

class ScriptEntityImpl(val gameObject: GameObject, private val env: ScriptFacadeEnv = NoFacadeEnv) : ScriptEntity {
    override val id: Int get() = gameObject.uId
    override var name: String
        get() = gameObject.name
        set(value) { gameObject.name = value }

    override val transform: ScriptTransform =
        TransformFacade(gameObject, gameObject.getComponent<Transform>() ?: Transform())

    override fun <T : Any> getComponent(type: KClass<T>): T? = ScriptFacades.create(type, gameObject, env)

    override fun hasComponent(type: KClass<*>): Boolean = ScriptFacades.create(type, gameObject, env) != null

    override fun component(name: String): Any? = ScriptFacades.create(name, gameObject, env)

    override fun data(type: String): MutableMap<String, Any?>? {
        val typeId = ScriptDataTypes.typeIdOf(type)
        return gameObject.components.firstOrNull { it is ScriptDataComponent && it.typeId == typeId }
            ?.let { (it as ScriptDataComponent).values }
    }

    override var active: Boolean
        get() = gameObject.isEnabled
        set(value) { gameObject.isEnabled = value }

    override var visible: Boolean
        get() = gameObject.isVisible
        set(value) { gameObject.isVisible = value }

    override val parent: ScriptEntity?
        get() = gameObject.parent?.takeIf { it !is Scene }?.let { ScriptEntityImpl(it, env) }

    override val children: List<ScriptEntity>
        get() = gameObject.children.map { ScriptEntityImpl(it, env) }

    override fun setParent(parent: ScriptEntity?, keepWorldPosition: Boolean): Boolean {
        val target = when (parent) {
            null -> ScriptHierarchy.sceneOf(gameObject)
            else -> (parent as? ScriptEntityImpl)?.gameObject
        }
        return target != null && ScriptHierarchy.reparent(gameObject, target, keepWorldPosition)
    }

    override fun equals(other: Any?): Boolean = other is ScriptEntityImpl && other.gameObject === gameObject

    override fun hashCode(): Int = System.identityHashCode(gameObject)
}

/**
 * [destroyer] queues an entity of the running scene for removal; false when it cannot be removed. [warn] reports why a
 * spawn failed, in the calling script's console line.
 */
@Suppress("LongParameterList")
class ScriptSceneImpl(
    private val root: () -> GameObject,
    private val switcher: ScriptSceneSwitcher = NoOpScriptSceneSwitcher,
    private val destroyer: (GameObject) -> Boolean = { false },
    private val env: ScriptFacadeEnv = NoFacadeEnv,
    private val spawner: ScriptSpawner = NoScriptSpawner,
    private val warn: (String) -> Unit = {},
    private val preloads: ScriptPreloads = ScriptPreloads(),
) : ScriptScene {
    override val name: String get() = switcher.currentName

    override val clouds: ScriptClouds?
        get() = root().getComponent<CloudLayerComponent>()?.let { CloudsFacade(it, warn) }

    override fun load(sceneName: String): Boolean = switcher.request(sceneName)

    override fun restart(): Boolean = switcher.restart()

    override fun preload(prefabs: List<String>, onReady: (ScriptPreload) -> Unit): ScriptPreload =
        preloads.preload(prefabs.toList(), onReady)

    override fun destroy(entity: ScriptEntity): Boolean = (entity as? ScriptEntityImpl)?.gameObject?.let(destroyer) ?: false

    override fun find(name: String): ScriptEntity? =
        root().getAllChildren().firstOrNull { it.name == name }?.let { ScriptEntityImpl(it, env) }

    override fun findAll(name: String): List<ScriptEntity> =
        root().getAllChildren().filter { it.name == name }.map { ScriptEntityImpl(it, env) }

    override fun spawn(prefab: String, position: Vector3f?, parent: ScriptEntity?): ScriptEntity? =
        spawned("spawn '$prefab'", position, parent) {
            runCatching { spawner.prefab(prefab) }.mapCatching { it ?: throw SpawnRefused(NO_SUCH_PREFAB) }
        }

    override fun spawnPrimitive(
        shape: String, position: Vector3f?, parent: ScriptEntity?, body: String,
    ): ScriptEntity? =
        spawned("spawn primitive '$shape' with body '$body'", position, parent) {
            ScriptPrimitives.build(shape, body)?.let { go ->
                runCatching { spawner.resolve(go) }
                    .onFailure { warn("Primitive '$shape' could not load its mesh: ${reason(it)}") }
                Result.success(go)
            } ?: refused(
                "shapes are ${ScriptPrimitives.shapes.joinToString()}, " +
                    "bodies ${ScriptPrimitives.bodies.joinToString()}",
            )
        }

    /**
     * Adds what [build] makes under [parent] (the scene when null) at the world [position]; null (warned) when
     * refused.
     */
    private fun spawned(
        what: String, position: Vector3f?, parent: ScriptEntity?, build: () -> Result<GameObject>,
    ): ScriptEntity? {
        val under = parentObject(parent)
        val result = when {
            position?.isFinite() == false -> refused("the position $position is not finite")
            under == null -> refused("its parent is not in the running scene")
            else -> build()
        }
        val go = result.getOrElse {
            warn("Cannot $what: ${reason(it)}")
            return null
        }
        val target = checkNotNull(under)
        position?.let { ScriptHierarchy.placeAt(go, it, target) }
        target.addChild(go)
        return ScriptEntityImpl(go, env)
    }

    /** [parent]'s object (the scene root for null); null when it is not in the running scene. */
    private fun parentObject(parent: ScriptEntity?): GameObject? {
        val scene = root()
        val go = if (parent == null) scene else (parent as? ScriptEntityImpl)?.gameObject
        val inScene = go != null && !go.isDead && generateSequence(go.parent) { it.parent }.any { it === scene }
        return go?.takeIf { it === scene || inScene }
    }

    private companion object {
        const val NO_SUCH_PREFAB =
            "no such prefab (a project prefab's asset path, or an engine prefab id such as 'crate')"
    }
}

private class SpawnRefused(why: String) : IllegalStateException(why)

private fun refused(why: String): Result<GameObject> = Result.failure(SpawnRefused(why))

private fun reason(t: Throwable) = t.message ?: t.javaClass.simpleName

/** Per-runtime string-keyed event bus; handlers are tracked per owner so they can be dropped on destroy. */
class ScriptEventBus {
    private class Handler(val owner: Any, val name: String, val callback: (Any?) -> Unit)

    private val handlers = mutableListOf<Handler>()

    fun on(owner: Any, name: String, callback: (Any?) -> Unit) {
        handlers.add(Handler(owner, name, callback))
    }

    fun emit(name: String, payload: Any?, onError: (owner: Any, Throwable) -> Unit) {
        handlers.filter { it.name == name }.forEach {
            try {
                it.callback(payload)
            } catch (t: Throwable) {
                onError(it.owner, t)
            }
        }
    }

    fun removeOwner(owner: Any) {
        handlers.removeAll { it.owner === owner }
    }

    fun clear() = handlers.clear()
}

class ScriptTimeImpl(
    override var deltaTime: Float = 0f,
    override var elapsed: Float = 0f,
    private val fixedStep: () -> Float,
) : ScriptTime {
    override val fixedDeltaTime: Float get() = fixedStep()
}

@Suppress("LongParameterList")
class ScriptContextImpl(
    override val entity: ScriptEntity,
    override val scene: ScriptScene,
    override val input: ScriptInput,
    override val physics: ScriptPhysics,
    override val events: ScriptEvents,
    override val time: ScriptTime,
    override val log: ScriptLog,
    override val properties: Map<String, String>,
    override val state: MutableMap<String, Any?>,
    override val reloadCount: Int,
    override val random: ScriptRandom,
    override val saves: ScriptSaves = NoScriptSaves,
    override val navigation: ScriptNavigation = NoScriptNavigation,
    override val game: ScriptGame = NoScriptGame,
    override val leaderboards: ScriptLeaderboards = NoScriptLeaderboards,
    override val net: ScriptNet = NoScriptNet,
    override val achievements: ScriptAchievements = NoScriptAchievements,
    override val stats: ScriptStats = NoScriptStats,
    override val quests: ScriptQuests = NoScriptQuests,
    override val currency: ScriptCurrency = NoScriptCurrency,
    override val shop: ScriptShop = NoScriptShop,
    override val weapons: ScriptWeapons = NoScriptWeapons,
    override val skills: ScriptSkills = NoScriptSkills,
    override val controls: ScriptControls = NoScriptControls,
    override val replay: ScriptReplay = NoScriptReplay,
) : ScriptContext

private open class RandomStreamFacade(private val stream: RandomStream) : ScriptRandomStream {
    override fun nextInt(until: Int) = stream.nextInt(until)
    override fun nextInt(from: Int, until: Int) = stream.nextInt(from, until)
    override fun nextFloat() = stream.nextFloat()
    override fun range(min: Float, max: Float) = stream.range(min, max)
    override fun chance(p: Float) = stream.chance(p)
}

/** `ctx.random` of the script at [scriptPath]; its default stream is named after the file, not its folder. */
class ScriptRandomImpl(private val service: RandomService, scriptPath: String) :
    ScriptRandom, ScriptRandomStream by RandomStreamFacade(service.stream(scriptStreamName(scriptPath))) {
    override val seed: Long get() = service.seed
    override fun stream(name: String): ScriptRandomStream = RandomStreamFacade(service.stream(name))
    override fun reseed(seed: Long) = service.reseed(seed)
}

/** `script.Enemy.kts`: the same in the editor (absolute paths) and in an exported game (packed paths). */
fun scriptStreamName(scriptPath: String) = "script." + scriptPath.replace('\\', '/').substringAfterLast('/')
