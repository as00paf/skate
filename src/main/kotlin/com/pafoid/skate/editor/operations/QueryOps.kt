package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.AssetsPacker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.joml.Vector3f
import java.io.File

private val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")

/** Reads of the open project: what the tools offered before as separate CLI or MCP commands. */
object QueryOps {
    val projectInfo = object : Operation<Unit>("project.info", "Name, file, scenes and missing asset references of the open project", OpKind.QUERY) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            val project = session.project
            return OpResult.Ok(buildJsonObject {
                put("name", project.name)
                put("projectFile", session.projectFile.path)
                put("defaultScene", sceneName(project.defaultScene))
                putStrings("scenes", session.scenes.map { it.name })
                putStrings("missingReferences", session.missingReferences)
            })
        }
    }

    val sceneList = object : Operation<Unit>("scene.list", "The project's scenes with their root entity counts", OpKind.QUERY) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit) = OpResult.Ok(buildJsonObject {
            put("default", sceneName(session.project.defaultScene))
            putJsonArray("scenes") {
                session.scenes.forEach { s -> add(buildJsonObject { put("name", s.name); put("rootEntities", s.children.size) }) }
            }
        })
    }

    val sceneEntities = object : Operation<String>(
        "scene.entities", "A scene's entity tree with each entity's path and component types", OpKind.QUERY, listOf(SCENE),
    ) {
        override fun parse(args: OpArgs) = args.string("scene")
        override fun run(session: EditorSession, args: String): OpResult {
            val scene = session.scene(args)
            return OpResult.Ok(buildJsonObject {
                put("scene", scene.name)
                putStrings("sceneComponents", scene.components.map { it::class.simpleName.orEmpty() })
                put("entities", entityTree(scene.children, ""))
            })
        }
    }

    data class EntityRef(val scene: String, val path: String)

    val entityGet = object : Operation<EntityRef>(
        "entity.get", "One entity with all its components, as saved in the scene file", OpKind.QUERY,
        listOf(SCENE, OpParam("path", OpParamType.ENTITY, required = true, doc = "Entity path, Parent/Child")),
    ) {
        override fun parse(args: OpArgs) = EntityRef(args.string("scene"), args.string("path"))
        override fun run(session: EditorSession, args: EntityRef): OpResult {
            val entity = session.entity(session.scene(args.scene), args.path)
            val serializer = session.engine.serializer
            // Asset paths as the scene file stores them (project-relative, engine:), the form the edit operations take.
            return OpResult.Ok(serializer.assetPaths.relativizeJson(Json.parseToJsonElement(serializer.encode(entity))))
        }
    }

    val logs = object : Operation<Int>(
        "logs.list", "Engine log entries of this session, newest last", OpKind.QUERY,
        listOf(OpParam("limit", OpParamType.INT, required = false, doc = "Most entries returned (default 100)")),
    ) {
        override fun parse(args: OpArgs) = args.int("limit", 100).also { if (it < 0) throw OpFailure("'limit' must be 0 or more") }
        override fun run(session: EditorSession, args: Int) = OpResult.Ok(buildJsonObject {
            putJsonArray("logs") {
                session.engine.logger.logs.toList().takeLast(args).forEach {
                    add(buildJsonObject { put("level", it.level.name); put("source", it.source); put("message", it.message) })
                }
            }
        })
    }

    val validate = object : Operation<Unit>(
        "project.validate", "Checks the project file, its scenes and assets folders; missing asset references are warnings", OpKind.QUERY,
    ) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit): OpResult {
            val report = validateProject(session.projectFile)
            return OpResult.Ok(buildJsonObject {
                put("valid", report.isValid)
                put("sceneCount", report.sceneCount)
                putStrings("errors", report.errors)
                putStrings("warnings", report.warnings + session.missingReferences.map { "Missing asset: $it" })
            })
        }
    }

    val pack = object : Operation<Boolean>(
        "project.pack", "Packs the project's assets into Builds/game.bin, as an export does", OpKind.FILE,
        listOf(OpParam("stats", OpParamType.BOOL, required = false, doc = "Also measure the pack index's size and decode time")),
    ) {
        override fun parse(args: OpArgs) = args.bool("stats", false)
        override fun run(session: EditorSession, args: Boolean): OpResult {
            val project = session.project
            if (!AssetsPacker(session.engine.logger).pack(project)) throw OpFailure("Packing failed")
            val bin = File(AssetsPacker.defaultOutputDir(project), AssetsPacker.BIN_FILE)
            if (!bin.isFile) throw OpFailure("Packing did not produce ${bin.path}")
            return OpResult.Ok(buildJsonObject {
                put("pack", bin.path)
                put("bytes", bin.length())
                if (args) {
                    val stats = measurePackIndex(bin, session.engine.serializer)
                    putJsonObject("index") {
                        put("entries", stats.entries)
                        put("atlasBytes", stats.atlasBytes)
                        put("coldDecodeMs", stats.coldDecodeMs)
                        put("warmDecodeMs", stats.warmDecodeMs)
                        put("summary", stats.format())
                    }
                }
            })
        }
    }

    data class Run(
        val scene: String?,
        val frames: Int,
        val dt: Float,
        val input: String? = null,
        val track: List<String> = emptyList(),
        val net: NetRunOptions? = null,
    )

    /**
     * Plays a copy of a scene on the session's [HeadlessPlayEngine] as Play in the editor does on its snapshot: every
     * engine system (physics, gameplay, animation, AI, scripts) steps [Run.frames] fixed frames. The session's scene
     * is not changed, so a run never leaves edits to save.
     */
    val sceneRun = object : Operation<Run>(
        "scene.run",
        "Plays a copy of a scene headless for some frames as the game does (physics, gameplay systems and scripts) " +
            "and reports engine stats and the end position of tracked entities; fails when the game's code (Code/) " +
            "or a script does not compile or throws. The scene is not changed. ctx.scene.restart() restores the " +
            "current scene as the game does; saves go to a temporary folder, never the player's. With 'clients' it runs " +
            "a host and that many clients of the scene over an in-process network (no sockets) and reports PASS/FAIL " +
            "lines under 'net'; it fails when a client did not connect or a peer did not load the host's scene",
        OpKind.QUERY,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name (default: the project's default scene)"),
            OpParam("frames", OpParamType.INT, required = false, doc = "Frames to run (default $DEFAULT_FRAMES)"),
            OpParam("dt", OpParamType.FLOAT, required = false, doc = "Seconds per frame (default 1/60)"),
            OpParam("input", OpParamType.STRING, required = false, doc = InputTimelines.DOC),
            OpParam("track", OpParamType.STRING, required = false, doc = "Comma-separated entity paths (Parent/Child) whose world position after the last frame the result reports under 'tracked' (null when the entity was removed)"),
            OpParam("clients", OpParamType.INT, required = false, doc = "Online test: clients that join a host of the scene (1..${NetTestHarness.MAX_CLIENTS}, within the project's max players); each plays on its own headless engine in lockstep with the host. The input timeline and the game module (Code/) run on the host only"),
            OpParam("latencyMs", OpParamType.INT, required = false, doc = "With 'clients': one-way delay of every datagram in milliseconds (default 0)"),
            OpParam("loss", OpParamType.FLOAT, required = false, doc = "With 'clients': share of datagrams dropped, 0..1 (default 0; seeded, so a run repeats)"),
        ),
    ) {
        override fun parse(args: OpArgs): Run {
            val frames = args.int("frames", DEFAULT_FRAMES).also { if (it <= 0) throw OpFailure("'frames' must be a positive integer") }
            val dt = args.float("dt", DEFAULT_DT).also { if (it <= 0f) throw OpFailure("'dt' must be a positive number") }
            val track = args.optString("track")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return Run(args.optString("scene"), frames, dt, args.optString("input"), track, parseNet(args))
        }

        override fun run(session: EditorSession, args: Run): OpResult {
            val source = args.scene?.let(session::scene) ?: defaultScene(session)
            args.track.forEach { session.entity(source, it) }
            val paths = session.engine.serializer.assetPaths
            val timeline = args.input?.let { InputTimelines.load(it, session.projectFile.parentFile) }
            // Code/ must load (the module and the project scripts): the scene's components and systems depend on it.
            val module = session.moduleHost
            CodeOps.loadErrors(session).takeIf { it.isNotEmpty() }?.let { errors ->
                throw OpFailure("Code errors (fix Code/: project scripts load again at the next run, the module at code.build):\n" + errors.joinToString("\n") { "  " + it.copy(path = projectPath(it.path, paths.projectRoot)) })
            }
            val snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer)
            val player = ScenePlayer(args.dt, timeline)
            var net: NetSceneRun.Played? = null
            val (played, moduleErrors) = session.collectModuleErrors {
                when (val options = args.net) {
                    null -> session.playEngine().play(source.name, snapshot, player, args.frames, module)
                    else -> NetSceneRun.play(session, source, snapshot, player, args.frames, module, options).also { net = it }.played
                }
            }
            // A game's smoke test: a script or module system that does not compile or throws fails the run (non-zero
            // exit in the CLI).
            val errors = (played.scriptErrors + moduleErrors).distinct()
            if (errors.isNotEmpty()) {
                throw OpFailure("Script errors in scene '${source.name}':\n" + errors.joinToString("\n") { "  " + it.copy(path = projectPath(it.path, paths.projectRoot)) })
            }
            net?.checks?.takeIf { lines -> lines.any { it.startsWith(NetTestHarness.FAIL) } }?.let { lines ->
                throw OpFailure("Online run of scene '${source.name}' failed (${args.net?.clients} clients, ${args.frames} frames):\n" + lines.joinToString("\n") { "  $it" })
            }
            return OpResult.Ok(buildJsonObject {
                runStats(source, played.run, args.dt)
                if (timeline != null) putStrings("unknownActions", played.run.unknownActions)
                if (args.track.isNotEmpty()) putJsonObject("tracked") {
                    args.track.forEach { path -> put(path, endPosition(played.copy, path)) }
                }
                net?.let { putNet(it) }
            })
        }
    }

    private fun parseNet(args: OpArgs): NetRunOptions? {
        val clients = args.int("clients", 0)
        val latency = args.int("latencyMs", 0)
        val loss = args.float("loss", 0f)
        if (clients == 0) {
            if (args.optString("latencyMs") != null || args.optString("loss") != null) throw OpFailure("'latencyMs' and 'loss' need 'clients'")
            return null
        }
        if (clients !in 1..NetTestHarness.MAX_CLIENTS) throw OpFailure("'clients' must be 1..${NetTestHarness.MAX_CLIENTS}")
        if (latency < 0) throw OpFailure("'latencyMs' must be 0 or more")
        if (loss !in 0f..1f) throw OpFailure("'loss' must be 0..1")
        return NetRunOptions(clients, latency.toLong(), loss)
    }

    /** `net`: the harness's PASS/FAIL lines and each peer (name, status, players, failure, what its session logged). */
    private fun JsonObjectBuilder.putNet(net: NetSceneRun.Played) {
        putJsonObject("net") {
            put("passed", net.checks.none { it.startsWith(NetTestHarness.FAIL) })
            putStrings("checks", net.checks)
            putJsonArray("peers") {
                net.peers.forEach { p ->
                    add(buildJsonObject {
                        put("name", p.name)
                        put("status", p.status)
                        put("players", p.players)
                        p.failure?.let { put("failure", it) }
                        putStrings("log", p.logs)
                    })
                }
            }
        }
    }

    /** `[x, y, z]` of [path]'s world position in [scene], or null when it is gone (destroyed, broken). */
    private fun endPosition(scene: Scene, path: String): JsonElement {
        val node = path.split('/').fold<String, GameObject?>(scene) { node, name -> node?.children?.firstOrNull { it.name == name && !it.isDead } }
        val position = node?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return JsonNull
        return buildJsonArray { add(JsonPrimitive(position.x)); add(JsonPrimitive(position.y)); add(JsonPrimitive(position.z)) }
    }

    /** The stats `scene.run` reports, shared with the pixel operations' `stats`. */
    fun JsonObjectBuilder.runStats(source: Scene, run: ScenePlayer.Run, dt: Float) {
        put("scene", source.name)
        put("frames", run.frames)
        put("simulatedSeconds", run.frames * dt)
        put("wallMillis", run.wallMillis)
        put("gameObjects", countObjects(source) - 1)
        put("components", countComponents(source))
    }

    const val DEFAULT_FRAMES = 60
    const val DEFAULT_DT = 1f / 60f

    fun defaultScene(session: EditorSession): Scene {
        val scenes = session.scenes.ifEmpty { throw OpFailure("The project has no open scenes") }
        val name = sceneName(session.project.defaultScene)
        return scenes.firstOrNull { it.name == name } ?: scenes.first()
    }

    /** Project-relative with forward slashes when [path] is inside [root]. */
    fun projectPath(path: String, root: File?): String =
        root?.let { File(path).relativeToOrNull(it) }?.takeIf { !it.path.startsWith("..") }?.invariantSeparatorsPath ?: path

    private fun countObjects(obj: GameObject): Int = 1 + obj.children.sumOf { countObjects(it) }

    private fun countComponents(obj: GameObject): Int = obj.components.size + obj.children.sumOf { countComponents(it) }

    val all: List<Operation<*>> = listOf(projectInfo, validate, pack, sceneList, sceneEntities, entityGet, logs, sceneRun)

    private fun sceneName(stored: String) = File(stored.replace('\\', '/')).nameWithoutExtension

    fun JsonObjectBuilder.putStrings(key: String, values: List<String>) {
        putJsonArray(key) { values.forEach { add(JsonPrimitive(it)) } }
    }

    private fun entityTree(nodes: List<GameObject>, prefix: String): JsonArray = buildJsonArray {
        nodes.forEach { n ->
            val path = prefix + n.name
            add(buildJsonObject {
                put("name", n.name)
                put("path", path)
                putStrings("components", n.components.map { it::class.simpleName.orEmpty() })
                put("children", entityTree(n.children, "$path/"))
            })
        }
    }
}
