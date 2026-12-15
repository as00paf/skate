package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.scripting.runtime.SceneScripts
import com.pafoid.skate.engine.utils.AssetsPacker
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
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
            return OpResult.Ok(Json.parseToJsonElement(session.engine.serializer.encode(entity)))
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

    data class Run(val scene: String?, val frames: Int, val dt: Float)

    /**
     * Plays a copy of a scene with no window, as Play in the editor does on its snapshot: the copy is decoded from the
     * scene's current state, started and updated [Run.frames] times, then destroyed. The session's scene is not
     * changed, so a run never leaves edits to save.
     */
    val sceneRun = object : Operation<Run>(
        "scene.run", "Runs a copy of a scene headless for some frames, scripts included, and reports engine stats; fails when a script does not compile or throws. The scene is not changed", OpKind.QUERY,
        listOf(
            OpParam("scene", OpParamType.STRING, required = false, doc = "Scene name (default: the project's default scene)"),
            OpParam("frames", OpParamType.INT, required = false, doc = "Frames to run (default $DEFAULT_FRAMES)"),
            OpParam("dt", OpParamType.FLOAT, required = false, doc = "Seconds per frame (default 1/60)"),
        ),
    ) {
        override fun parse(args: OpArgs): Run {
            val frames = args.int("frames", DEFAULT_FRAMES).also { if (it <= 0) throw OpFailure("'frames' must be a positive integer") }
            val dt = args.float("dt", DEFAULT_DT).also { if (it <= 0f) throw OpFailure("'dt' must be a positive number") }
            return Run(args.optString("scene"), frames, dt)
        }

        override fun run(session: EditorSession, args: Run): OpResult {
            val source = args.scene?.let(session::scene) ?: defaultScene(session)
            val serializer = session.engine.serializer
            val copy = ScenePlaySnapshot.capture(source, serializer).decode(serializer)
            session.engine.sceneManager.resolveSceneReferences(copy)
            val paths = serializer.assetPaths
            val scripts = SceneScripts(copy, projectRoot = { paths.projectRoot }, readBytes = paths::readBytes)
            val wallMillis = try {
                copy.start()
                val start = System.nanoTime()
                repeat(args.frames) {
                    copy.update(args.dt)
                    scripts.update(args.dt)
                }
                (System.nanoTime() - start) / 1_000_000.0
            } finally {
                scripts.close()
                copy.destroyScene()
            }
            // A game's smoke test: a script that does not compile or throws fails the run (non-zero exit in the CLI).
            if (scripts.errors.isNotEmpty()) {
                throw OpFailure("Script errors in scene '${source.name}':\n" + scripts.errors.joinToString("\n") { "  " + it.copy(path = projectPath(it.path, paths.projectRoot)) })
            }
            return OpResult.Ok(buildJsonObject {
                put("scene", source.name)
                put("frames", args.frames)
                put("simulatedSeconds", args.frames * args.dt)
                put("wallMillis", wallMillis)
                put("gameObjects", countObjects(source) - 1)
                put("components", countComponents(source))
            })
        }
    }

    const val DEFAULT_FRAMES = 60
    const val DEFAULT_DT = 1f / 60f

    private fun defaultScene(session: EditorSession): Scene {
        val scenes = session.scenes.ifEmpty { throw OpFailure("The project has no open scenes") }
        val name = sceneName(session.project.defaultScene)
        return scenes.firstOrNull { it.name == name } ?: scenes.first()
    }

    /** Project-relative with forward slashes when [path] is inside [root]. */
    private fun projectPath(path: String, root: File?): String =
        root?.let { File(path).relativeToOrNull(it) }?.takeIf { !it.path.startsWith("..") }?.invariantSeparatorsPath ?: path

    private fun countObjects(obj: GameObject): Int = 1 + obj.children.sumOf { countObjects(it) }

    private fun countComponents(obj: GameObject): Int = obj.components.size + obj.children.sumOf { countComponents(it) }

    val all: List<Operation<*>> = listOf(projectInfo, validate, pack, sceneList, sceneEntities, entityGet, logs, sceneRun)

    private fun sceneName(stored: String) = File(stored.replace('\\', '/')).nameWithoutExtension

    private fun JsonObjectBuilder.putStrings(key: String, values: List<String>) {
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
