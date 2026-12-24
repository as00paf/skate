package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.project.ProjectSceneList
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.AssetsPacker
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.joml.Vector3f
import java.io.File

private val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")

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

    val sceneList = object : Operation<Unit>("scene.list", "The project's scenes with their files and root entity counts", OpKind.QUERY) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit) = OpResult.Ok(buildJsonObject {
            put("default", sceneName(session.project.defaultScene))
            putJsonArray("scenes") {
                session.scenes.forEach { s ->
                    add(buildJsonObject {
                        put("name", s.name)
                        s.sourceFile?.let { put("file", projectPath(it.path, session.projectFile.parentFile)) }
                        put("rootEntities", s.children.size)
                    })
                }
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

    val entityGet = object : Operation<ComponentOps.OwnerAt>(
        "entity.get",
        "One entity, or the scene itself, with all its components, as saved in the scene file, " +
            "and the bone names of its model's rig ('bones')",
        OpKind.QUERY,
        listOf(
            SCENE,
            OpParam(
                "path", OpParamType.ENTITY, required = false,
                doc = "Entity path, Parent/Child; omit for the scene's own components, without its entities",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = ComponentOps.OwnerAt(args.string("scene"), args.optString("path"))
        override fun run(session: EditorSession, args: ComponentOps.OwnerAt): OpResult {
            val entity = args.resolve(session)
            val serializer = session.engine.serializer
            val snapshot = serializer.snapshot(entity)
            val shown = if (entity is Scene) JsonObject(snapshot - "children") else snapshot
            val saved = serializer.assetPaths.shownJson(shown).jsonObject
            val bones = entity.getComponent<RenderComponent>()?.model?.skeleton?.getAllBones().orEmpty()
            if (bones.isEmpty()) return OpResult.Ok(saved)
            return OpResult.Ok(JsonObject(saved + ("bones" to JsonArray(bones.map { JsonPrimitive(it.name) }))))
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

    data class Pack(val stats: Boolean, val excludedScenes: List<String>?)

    val pack = object : Operation<Pack>(
        "project.pack",
        "Saves the session's edits, then packs the project's assets into Builds/game.bin, as an export does",
        OpKind.FILE,
        listOf(
            OpParam(
                "stats", OpParamType.BOOL, required = false,
                doc = "Also measure the pack index's size and decode time",
            ),
            SceneFileArguments.EXCLUDED,
        ),
    ) {
        override fun parse(args: OpArgs) = Pack(args.bool("stats", false), SceneFileArguments.parseExcluded(args))
        override fun run(session: EditorSession, args: Pack): OpResult {
            val project = session.project
            session.save()
            session.engine.sceneManager.flushSaves()
            val packer = AssetsPacker(session.engine.logger)
            val leftOut = SceneFileArguments.leftOut(project, args.excludedScenes) { packer.sceneFiles(project) }
            if (!packer.pack(project, excludedScenes = leftOut)) throw OpFailure("Packing failed")
            val bin = File(AssetsPacker.defaultOutputDir(project), AssetsPacker.BIN_FILE)
            if (!bin.isFile) throw OpFailure("Packing did not produce ${bin.path}")
            return OpResult.Ok(buildJsonObject {
                put("pack", bin.path)
                put("bytes", bin.length())
                if (args.stats) {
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

    val sceneRun = object : Operation<Run>(
        "scene.run",
        "Plays a copy of a scene headless for some frames as the game does (physics, gameplay systems and scripts) " +
            "and reports engine stats and the end position of tracked entities; fails when the game's code (Code/) " +
            "or a script does not compile or throws. The scene is not changed. ctx.scene.restart() restores the " +
            "current scene as the game does; saves go to a temporary folder, never the player's, and each " +
            "run starts with no save slot, achievement, quest, skill, currency or shop progress. ctx.leaderboards " +
            "answer from an empty local board in that folder, or from the test service SKATE_ONLINE_URL names; never " +
            "the project's own service. " + NetSceneRun.DOC,
        OpKind.QUERY,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name (default: the project's default scene)"),
            OpParam("frames", OpParamType.INT, required = false, doc = "Frames to run (default $DEFAULT_FRAMES)"),
            OpParam("dt", OpParamType.FLOAT, required = false, doc = "Seconds per frame (default 1/60)"),
            OpParam("input", OpParamType.STRING, required = false, doc = InputTimelines.DOC),
            OpParam(
                "track", OpParamType.STRING, required = false,
                doc = "Comma-separated entity paths (Parent/Child) whose world position after the last frame the " +
                    "result reports under 'tracked' (null when the entity was removed); a path may name an entity " +
                    "of a scene loaded during the run (ctx.scene.load) or spawned later, and fails the run only " +
                    "when no scene current during the run held it",
            ),
        ) + NetSceneRun.params,
    ) {
        override fun parse(args: OpArgs): Run {
            val frames = args.int("frames", DEFAULT_FRAMES).also { if (it <= 0) throw OpFailure("'frames' must be a positive integer") }
            val dt = args.float("dt", DEFAULT_DT).also { if (it <= 0f) throw OpFailure("'dt' must be a positive number") }
            val track = args.optString("track")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return Run(args.optString("scene"), frames, dt, args.optString("input"), track, NetRunOptions.parse(args))
        }

        override fun run(session: EditorSession, args: Run): OpResult {
            val source = args.scene?.let(session::scene) ?: defaultScene(session)
            val tracks = TrackedPaths(args.track).also { it.observe(source) }
            val paths = session.engine.serializer.assetPaths
            val timeline = args.input?.let { InputTimelines.load(it, session.projectFile.parentFile) }
            val module = session.moduleHost
            CodeOps.loadErrors(session).takeIf { it.isNotEmpty() }?.let { errors ->
                throw OpFailure("Code errors (fix Code/: project scripts load again at the next run, the module at code.build):\n" + errors.joinToString("\n") { "  " + it.copy(path = projectPath(it.path, paths.projectRoot)) })
            }
            val snapshot = ScenePlaySnapshot.capture(source, session.engine.serializer)
            val player = ScenePlayer(args.dt, timeline)
            val host = session.playEngine().engine
            val observe: (Int) -> Unit = { tracks.observe(host.sceneManager.currentScene) }
            var net: NetSceneRun.Played? = null
            val (played, moduleErrors) = session.collectModuleErrors {
                when (val options = args.net) {
                    null -> session.playEngine().play(source.name, snapshot, module) {
                        player.play(it, args.frames, observe)
                    }
                    else -> NetSceneRun.play(session, source, module, options) { player.play(it, args.frames, observe) }
                        .also { net = it }.played
                }
            }
            val errors = (played.scriptErrors + moduleErrors).distinct()
            if (errors.isNotEmpty()) {
                throw OpFailure("Script errors in scene '${source.name}':\n" + errors.joinToString("\n") { "  " + it.copy(path = projectPath(it.path, paths.projectRoot)) })
            }
            net?.failIfAnyFailed(source.name, args.frames)
            tracks.unresolved.takeIf { it.isNotEmpty() }?.let { missing ->
                throw OpFailure(
                    "Tracked entities not found in scene '${source.name}' nor in any scene current during the run: " +
                        missing.joinToString(),
                )
            }
            return OpResult.Ok(buildJsonObject {
                runStats(source, played.run, args.dt)
                if (timeline != null) putStrings("unknownActions", played.run.unknownActions)
                if (args.track.isNotEmpty()) putJsonObject("tracked") {
                    args.track.forEach { path -> put(path, endPosition(played.copy, path)) }
                }
                net?.let { with(NetSceneRun) { putNet(it) } }
            })
        }
    }

    internal class TrackedPaths(paths: List<String>) {
        private val pending = LinkedHashSet(paths)

        val unresolved: List<String> get() = pending.toList()

        fun observe(scene: Scene?) {
            if (scene == null || pending.isEmpty()) return
            pending.removeAll { find(scene, it) != null }
        }
    }

    private fun find(scene: Scene, path: String): GameObject? =
        path.split('/').fold<String, GameObject?>(scene) { node, name ->
            node?.children?.firstOrNull { it.name == name && !it.isDead }
        }

    private fun endPosition(scene: Scene, path: String): JsonElement {
        val node = find(scene, path)
        val position = node?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return JsonNull
        return buildJsonArray { add(JsonPrimitive(position.x)); add(JsonPrimitive(position.y)); add(JsonPrimitive(position.z)) }
    }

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
        val stored = session.project.defaultScene
        val file = ProjectSceneList.resolve(stored, session.project.getProjectDirectory()).absoluteFile.normalize()
        return scenes.firstOrNull { it.sourceFile == file }
            ?: scenes.firstOrNull { it.name == sceneName(stored) }
            ?: scenes.first()
    }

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
