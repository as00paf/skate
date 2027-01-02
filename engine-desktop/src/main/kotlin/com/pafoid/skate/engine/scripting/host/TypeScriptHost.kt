package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptAchievements
import com.pafoid.skate.engine.scripting.api.ScriptAction
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAiStateChange
import com.pafoid.skate.engine.scripting.api.ScriptAiTargetSpotted
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvent
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.ScriptAudioSource
import com.pafoid.skate.engine.scripting.api.ScriptBinding
import com.pafoid.skate.engine.scripting.api.ScriptBreak
import com.pafoid.skate.engine.scripting.api.ScriptCharacter
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptCollision
import com.pafoid.skate.engine.scripting.api.ScriptContact
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptControl
import com.pafoid.skate.engine.scripting.api.ScriptControls
import com.pafoid.skate.engine.scripting.api.ScriptCurrency
import com.pafoid.skate.engine.scripting.api.ScriptDestructible
import com.pafoid.skate.engine.scripting.api.ScriptDrivingPath
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptGame
import com.pafoid.skate.engine.scripting.api.ScriptHealth
import com.pafoid.skate.engine.scripting.api.ScriptHooks
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardEntry
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardResult
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboardSubmit
import com.pafoid.skate.engine.scripting.api.ScriptLeaderboards
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptMaterial
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.ScriptNavPath
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptNet
import com.pafoid.skate.engine.scripting.api.ScriptNetGame
import com.pafoid.skate.engine.scripting.api.ScriptNetPlayer
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptPhysics
import com.pafoid.skate.engine.scripting.api.ScriptPreload
import com.pafoid.skate.engine.scripting.api.ScriptQuestReward
import com.pafoid.skate.engine.scripting.api.ScriptQuests
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.ScriptRandom
import com.pafoid.skate.engine.scripting.api.ScriptRandomStream
import com.pafoid.skate.engine.scripting.api.ScriptRaycastHit
import com.pafoid.skate.engine.scripting.api.ScriptRenderer
import com.pafoid.skate.engine.scripting.api.ScriptReplay
import com.pafoid.skate.engine.scripting.api.ScriptReplayVideo
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.ScriptSaves
import com.pafoid.skate.engine.scripting.api.ScriptScatterItem
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.api.ScriptShop
import com.pafoid.skate.engine.scripting.api.ScriptSkills
import com.pafoid.skate.engine.scripting.api.ScriptStatChange
import com.pafoid.skate.engine.scripting.api.ScriptStatModifier
import com.pafoid.skate.engine.scripting.api.ScriptStats
import com.pafoid.skate.engine.scripting.api.ScriptSystemContext
import com.pafoid.skate.engine.scripting.api.ScriptTime
import com.pafoid.skate.engine.scripting.api.ScriptTransform
import com.pafoid.skate.engine.scripting.api.ScriptUiButton
import com.pafoid.skate.engine.scripting.api.ScriptUiClick
import com.pafoid.skate.engine.scripting.api.ScriptUiElement
import com.pafoid.skate.engine.scripting.api.ScriptUiFocusChange
import com.pafoid.skate.engine.scripting.api.ScriptUiProgressBar
import com.pafoid.skate.engine.scripting.api.ScriptUiSlider
import com.pafoid.skate.engine.scripting.api.ScriptUiSliderChange
import com.pafoid.skate.engine.scripting.api.ScriptUiText
import com.pafoid.skate.engine.scripting.api.ScriptUiTextInput
import com.pafoid.skate.engine.scripting.api.ScriptUiTextSubmit
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.ScriptVehicleDriver
import com.pafoid.skate.engine.scripting.api.ScriptWeaponAmmo
import com.pafoid.skate.engine.scripting.api.ScriptWeapons
import com.pafoid.skate.engine.scripting.api.ScriptWheel
import com.pafoid.skate.engine.scripting.api.ScriptWorldText
import com.pafoid.skate.engine.scripting.completion.ApiCompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import com.pafoid.skate.engine.utils.Hashing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Engine
import org.graalvm.polyglot.EnvironmentAccess
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.io.IOAccess
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.joml.Vector4f
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/**
 * Runs TypeScript (`.ts`) and JavaScript (`.js`) scripts on GraalJS. TypeScript is transpiled with the
 * bundled TypeScript compiler (syntax errors only, no type checking). A script declares top-level
 * `onCreate/onUpdate/onFixedUpdate/onDestroy` functions and the contact callbacks `onCollisionEnter(ctx, hit)`,
 * `onCollisionExit/onTriggerEnter/onTriggerExit(ctx, other)` (exported or not) that receive an idiomatic
 * wrapper of [ScriptContext]; each instance runs in its own isolated JS context that can only reach the script API.
 */
class TypeScriptHost : ScriptHost {

    override val language = ScriptLanguage.TYPESCRIPT
    override val fileExtensions = ScriptLanguage.TYPESCRIPT.extensions

    private val engine: Engine by lazy {
        Engine.newBuilder().option("engine.WarnInterpreterOnly", "false").build()
    }

    private val hostAccess = buildHostAccess()
    private val transpilerDelegate = lazy { TypeScriptTranspiler(engine, hostAccess) }
    private val transpiler by transpilerDelegate
    private val preludeSource: Source by lazy {
        val prelude =
            checkNotNull(javaClass.getResourceAsStream("/scripting/ts-prelude.js")) { "ts-prelude.js is missing" }
        val text = prelude.use { it.readBytes().decodeToString() }
        Source.newBuilder("js", text, "skate-prelude.js").buildLiteral()
    }
    private class Compiled(val source: Source, val lines: SourceMapLines?)

    private val cache = ConcurrentHashMap<String, Compiled>()

    /** Number of real transpilations/compilations performed (cache hits excluded). */
    @Volatile
    var compilations = 0
        private set

    override val completionProvider: CompletionProvider by lazy { ApiCompletionProvider(LanguageProfiles.TYPESCRIPT) }

    override fun load(source: ScriptSource): ScriptLoadResult = compile(source, useCache = true)

    override fun reload(source: ScriptSource): ScriptLoadResult = compile(source, useCache = false)

    private fun compile(source: ScriptSource, useCache: Boolean): ScriptLoadResult {
        val key = source.path + "\u0000" + Hashing.sha256(source.text)
        return try {
            val compiled = cache[key]?.takeIf { useCache } ?: run {
                compilations++
                var js = source.text
                var lines: SourceMapLines? = null
                if (source.path.endsWith(".ts", ignoreCase = true)) {
                    when (val result = transpiler.transpile(source)) {
                        is TranspileResult.Failure -> return ScriptLoadResult.Failure(result.errors)
                        is TranspileResult.Success -> {
                            js = result.js
                            lines = SourceMapLines.parse(result.sourceMap)
                        }
                    }
                }
                Compiled(Source.newBuilder("js", js, source.path).buildLiteral(), lines).also { cache[key] = it }
            }
            ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate(): Script = JsScript(source.path, newContext(), compiled.source, compiled.lines)
            })
        } catch (t: Throwable) {
            ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, t.message ?: t.toString(), t)))
        }
    }

    private fun newContext(): Context = Context.newBuilder("js")
        .engine(engine)
        .allowHostAccess(hostAccess)
        .allowHostClassLookup { false }
        .allowIO(IOAccess.NONE)
        .allowCreateThread(false)
        .allowNativeAccess(false)
        .allowEnvironmentAccess(EnvironmentAccess.NONE)
        .build()
        .also { it.eval(preludeSource) }

    override fun close() {
        cache.clear()
        if (transpilerDelegate.isInitialized()) transpiler.close()
        engine.close()
    }

    /** One function per lifecycle callback of [Script], plus the context plumbing they share. */
    @Suppress("TooManyFunctions")
    private inner class JsScript(
        private val path: String,
        private val context: Context,
        private val source: Source,
        private val lines: SourceMapLines?,
    ) : Script, DisposableScript {
        private var handlers: Map<String, Value?> = emptyMap()
        private var wrapped: Value? = null

        init {
            guard { context.eval(source) }
            val lookup = context.getBindings("js").getMember("__skateHandler")
            handlers = HANDLER_NAMES.associateWith { lookup.execute(it).takeUnless { v -> v.isNull } }
        }

        private fun wrapper(ctx: ScriptContext): Value =
            wrapped ?: context.getBindings("js").getMember("__skateWrap").execute(ctx).also { wrapped = it }

        private fun invoke(name: String, ctx: ScriptContext, vararg args: Any) {
            val handler = handlers[name] ?: return
            guard { handler.execute(wrapper(ctx), *args) }
        }

        override fun onCreate(ctx: ScriptContext) = invoke("onCreate", ctx)
        override fun onUpdate(ctx: ScriptContext, dt: Float) = invoke("onUpdate", ctx, dt)
        override fun onFixedUpdate(ctx: ScriptContext, dt: Float) = invoke("onFixedUpdate", ctx, dt)
        override fun onCollisionEnter(ctx: ScriptContext, collision: ScriptCollision) =
            invokeWith("onCollisionEnter", ctx, collision)
        override fun onCollisionExit(ctx: ScriptContext, other: ScriptEntity) =
            invokeWith("onCollisionExit", ctx, other)
        override fun onTriggerEnter(ctx: ScriptContext, other: ScriptEntity) = invokeWith("onTriggerEnter", ctx, other)
        override fun onTriggerExit(ctx: ScriptContext, other: ScriptEntity) = invokeWith("onTriggerExit", ctx, other)

        /** [arg] goes through the prelude's `__skateValue`, so the handler gets the same objects as `ctx.events`. */
        private fun invokeWith(name: String, ctx: ScriptContext, arg: Any) {
            val handler = handlers[name] ?: return
            guard { handler.execute(wrapper(ctx), context.getBindings("js").getMember("__skateValue").execute(arg)) }
        }

        override fun onDestroy(ctx: ScriptContext) {
            try {
                invoke("onDestroy", ctx)
            } finally {
                context.close(true)
            }
        }

        override fun dispose() = context.close(true)

        /** A project script's exported `register(hooks)`; the callbacks it stores run later, each through [guard]. */
        override fun onRegister(hooks: ScriptHooks) {
            val register = handlers["register"] ?: return
            val wrapped = context.getBindings("js").getMember("__skateHooks").execute(GuardedHooks(hooks))
            guard { register.execute(wrapped) }
        }

        /** Reports an error in a stored callback with the script's file and line, like the lifecycle calls. */
        private inner class GuardedHooks(private val hooks: ScriptHooks) : ScriptHooks by hooks {
            override fun system(name: String, requires: List<String>, phase: String, update: (ScriptSystemContext, Float) -> Unit) =
                hooks.system(name, requires, phase) { c, dt -> guard { update(c, dt) } }

            override fun option(id: String, values: List<String>, default: String, labelKey: String, onChange: (String) -> Unit) =
                hooks.option(id, values, default, labelKey) { v -> guard { onChange(v) } }

            override fun on(event: String, handler: (Any?) -> Unit) = hooks.on(event) { p -> guard { handler(p) } }
        }

        private inline fun <T> guard(block: () -> T): T = try {
            block()
        } catch (e: PolyglotException) {
            if (e.isInternalError) throw e
            val frames = e.polyglotStackTrace.asSequence().filter { it.isGuestFrame }.map { it.sourceLocation }
            val jsLine = (sequenceOf(e.sourceLocation) + frames).firstOrNull { it?.source == source }?.startLine
            throw ScriptExecutionException(e.message ?: "Script error", path, jsLine?.let { lines?.originalLine(it) ?: it })
        }
    }
}

private val HANDLER_NAMES = listOf(
    "onCreate", "onUpdate", "onFixedUpdate", "onDestroy",
    "onCollisionEnter", "onCollisionExit", "onTriggerEnter", "onTriggerExit", "register",
)

/** The script API types whose methods TypeScript may call. */
private val SCRIPT_TYPES: List<KClass<*>> = listOf(
    ScriptContext::class, ScriptEntity::class, ScriptTransform::class, ScriptRigidBody::class, ScriptVehicle::class,
    ScriptWheel::class, ScriptScatterItem::class, ScriptScene::class, ScriptInput::class, ScriptPhysics::class,
    ScriptRaycastHit::class, ScriptSaves::class, ScriptGame::class, ScriptEvents::class, ScriptTime::class,
    ScriptLog::class, ScriptRandom::class, ScriptRandomStream::class, Vector3f::class, ScriptNavigation::class,
    ScriptNavPath::class, ScriptNavAgent::class, ScriptAi::class, ScriptAiStateChange::class,
    ScriptAiTargetSpotted::class, ScriptHealth::class, ScriptAnimator::class, ScriptAnimationEvent::class,
    ScriptUiClick::class, ScriptUiFocusChange::class, ScriptUiText::class, ScriptUiElement::class,
    ScriptUiButton::class, ScriptUiSlider::class, ScriptUiSliderChange::class, ScriptUiTextInput::class,
    ScriptUiTextSubmit::class, Vector4f::class, ScriptHooks::class, ScriptSystemContext::class, ScriptAction::class,
    ScriptCollision::class, ScriptContact::class, ScriptRagdoll::class, ScriptParticleEmitter::class,
    ScriptFollowCamera::class, ScriptMountRider::class, ScriptLeaderboards::class, ScriptLeaderboardResult::class,
    ScriptLeaderboardEntry::class, ScriptLeaderboardSubmit::class, ScriptNet::class, ScriptNetPlayer::class,
    ScriptNetGame::class, ScriptAchievements::class, ScriptQuests::class, ScriptQuestReward::class,
    ScriptCurrency::class, ScriptShop::class, ScriptStats::class, ScriptStatModifier::class, ScriptStatChange::class,
    ScriptWeapons::class, ScriptWeaponAmmo::class, ScriptAudioSource::class, ScriptMaterial::class,
    ScriptWorldText::class, ScriptSkills::class, ScriptClouds::class, ScriptControls::class, ScriptControl::class,
    ScriptBinding::class, ScriptReplay::class, ScriptReplayVideo::class, ScriptRenderer::class,
    ScriptDestructible::class, ScriptBreak::class, ScriptCharacter::class, ScriptPreload::class,
    ScriptVehicleDriver::class, ScriptDrivingPath::class, ScriptUiProgressBar::class,
)

/** Exactly the script API (plus JOML vectors and Map get/put); nothing else is reachable from JS. */
private fun buildHostAccess(): HostAccess {
    val builder = HostAccess.newBuilder()
        .allowMapAccess(true)
        .allowListAccess(true)
        .allowIterableAccess(true)
        .allowArrayAccess(true)
        .allowAllImplementations(true)
        .allowAccessInheritance(true)
    SCRIPT_TYPES.forEach { type ->
        type.java.methods.filter { it.declaringClass != Any::class.java }.forEach { builder.allowAccess(it) }
    }
    Vector3f::class.java.fields.forEach { builder.allowAccess(it) }
    Vector4f::class.java.fields.forEach { builder.allowAccess(it) }
    allowQuaternions(builder)
    allowStatModifiers(builder)
    builder.targetTypeMapping(
        Value::class.java, Vector3f::class.java,
        { v -> !v.isHostObject && v.hasMember("x") && v.hasMember("y") && v.hasMember("z") },
        { v -> Vector3f(v.getMember("x").asDouble().toFloat(), v.getMember("y").asDouble().toFloat(), v.getMember("z").asDouble().toFloat()) },
    )
    builder.targetTypeMapping(
        Value::class.java, Vector4f::class.java,
        { v -> !v.isHostObject && v.hasMember("x") && v.hasMember("y") && v.hasMember("z") },
        { v ->
            val w = v.getMember("w")?.takeIf { it.isNumber }?.asDouble() ?: 1.0
            Vector4f(v.getMember("x").asDouble().toFloat(), v.getMember("y").asDouble().toFloat(), v.getMember("z").asDouble().toFloat(), w.toFloat())
        },
    )
    builder.targetTypeMapping(
        Value::class.java, Float::class.javaObjectType,
        { v -> v.isNumber && !v.fitsInFloat() && v.fitsInDouble() },
        { v -> v.asDouble().toFloat() },
    )
    builder.allowAccess(Map::class.java.getMethod("get", Any::class.java))
    builder.allowAccess(Map::class.java.getMethod("put", Any::class.java, Any::class.java))
    builder.allowAccess(Map::class.java.getMethod("keySet"))
    builder.allowAccess(Map::class.java.getMethod("remove", Any::class.java))
    builder.allowAccess(Map::class.java.getMethod("containsKey", Any::class.java))
    return builder.build()
}

/**
 * `transform.orientation`: its x/y/z/w fields are readable, and `{ x, y, z, w }` objects become
 * quaternions.
 */
private fun allowQuaternions(builder: HostAccess.Builder) {
    Quaternionf::class.java.fields.forEach { builder.allowAccess(it) }
    fun Value.float(name: String) = getMember(name).asDouble().toFloat()
    builder.targetTypeMapping(
        Value::class.java, Quaternionfc::class.java,
        { v -> !v.isHostObject && listOf("x", "y", "z", "w").all { v.hasMember(it) } },
        { v -> Quaternionf(v.float("x"), v.float("y"), v.float("z"), v.float("w")) },
    )
}

/** `ctx.stats.addModifier({ stat, op, amount, duration?, stackKey?, maxStacks? })`. */
private fun allowStatModifiers(builder: HostAccess.Builder) {
    fun Value.optional(name: String) = getMember(name)?.takeUnless { it.isNull }
    builder.targetTypeMapping(
        Value::class.java, ScriptStatModifier::class.java,
        { v -> !v.isHostObject && listOf("stat", "op", "amount").all { v.hasMember(it) } },
        { v ->
            ScriptStatModifier(
                stat = v.getMember("stat").asString(),
                op = v.getMember("op").asString(),
                amount = v.getMember("amount").asDouble().toFloat(),
                duration = v.optional("duration")?.asDouble()?.toFloat() ?: 0f,
                stackKey = v.optional("stackKey")?.asString().orEmpty(),
                maxStacks = v.optional("maxStacks")?.asInt() ?: 1,
            )
        },
    )
}

sealed interface TranspileResult {
    data class Success(val js: String, val sourceMap: String) : TranspileResult
    data class Failure(val errors: List<ScriptError>) : TranspileResult
}

/** Wraps the TypeScript compiler (webjar) in a private JS context; calls are serialized. */
class TypeScriptTranspiler(engine: Engine, hostAccess: HostAccess) : AutoCloseable {
    private val context: Context = Context.newBuilder("js")
        .engine(engine)
        .allowHostAccess(hostAccess)
        .allowHostClassLookup { false }
        .allowIO(IOAccess.NONE)
        .build()

    private val transpileFn: Value by lazy {
        val stream = javaClass.getResourceAsStream(TS_RESOURCE) ?: error("TypeScript compiler not found: $TS_RESOURCE")
        val text = stream.use { it.readBytes().decodeToString() }
        context.eval("js", "var module = { exports: {} }; var exports = module.exports;")
        context.eval(Source.newBuilder("js", text, "typescript.js").buildLiteral())
        context.eval("js", "if (typeof ts === 'undefined') { globalThis.ts = module.exports; }")
        context.eval(
            "js",
            """
            (function (text, fileName) {
                const out = ts.transpileModule(text, {
                    fileName: fileName,
                    reportDiagnostics: true,
                    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020, sourceMap: true },
                });
                const errors = (out.diagnostics || []).filter(d => d.category === ts.DiagnosticCategory.Error).map(d => {
                    let line = null, col = null;
                    if (d.file && d.start !== undefined) {
                        const p = d.file.getLineAndCharacterOfPosition(d.start);
                        line = p.line + 1; col = p.character + 1;
                    }
                    return { line: line, col: col, message: ts.flattenDiagnosticMessageText(d.messageText, '\n') };
                });
                return JSON.stringify({ js: out.outputText, map: out.sourceMapText || '', errors: errors });
            })
            """.trimIndent(),
        )
    }

    @Synchronized
    fun transpile(source: ScriptSource): TranspileResult {
        val json = transpileFn.execute(source.text, source.path).asString()
        val root = Json.parseToJsonElement(json) as JsonObject
        val errors = (root["errors"] as JsonArray).map {
            val o = it as JsonObject
            ScriptError(
                source.path,
                o.int("line"),
                o.int("col"),
                (o["message"] as JsonPrimitive).content,
            )
        }
        return if (errors.isEmpty()) {
            TranspileResult.Success((root["js"] as JsonPrimitive).content, (root["map"] as JsonPrimitive).content)
        } else {
            TranspileResult.Failure(errors)
        }
    }

    @Synchronized
    override fun close() = context.close(true)
}

private const val TS_RESOURCE = "/META-INF/resources/webjars/typescript/5.6.3/lib/typescript.js"

/** Maps generated (1-based) lines back to the original TypeScript lines using a v3 source map. */
class SourceMapLines private constructor(private val firstSourceLine: Map<Int, Int>) {

    fun originalLine(generatedLine: Int): Int? =
        (generatedLine downTo 1).firstNotNullOfOrNull { firstSourceLine[it] }

    companion object {
        private const val BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        fun parse(json: String): SourceMapLines? {
            if (json.isBlank()) return null
            val mappings = (Json.parseToJsonElement(json) as JsonObject)["mappings"]?.let { (it as JsonPrimitive).content }
                ?: return null
            val result = mutableMapOf<Int, Int>()
            var sourceLine = 0
            mappings.split(';').forEachIndexed { index, group ->
                var first = true
                group.split(',').filter { it.isNotEmpty() }.forEach { segment ->
                    val fields = decodeVlq(segment)
                    if (fields.size >= 4) {
                        sourceLine += fields[2]
                        if (first) result[index + 1] = sourceLine + 1
                        first = false
                    }
                }
            }
            return SourceMapLines(result)
        }

        private fun decodeVlq(segment: String): List<Int> {
            val values = mutableListOf<Int>()
            var shift = 0
            var value = 0
            for (c in segment) {
                val digit = BASE64.indexOf(c)
                value += (digit and 31) shl shift
                if (digit and 32 != 0) {
                    shift += 5
                } else {
                    values += if (value and 1 == 1) -(value shr 1) else value shr 1
                    value = 0
                    shift = 0
                }
            }
            return values
        }
    }
}
