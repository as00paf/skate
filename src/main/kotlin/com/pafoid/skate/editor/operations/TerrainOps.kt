package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.terrain.ApplyTerrainPresetCommand
import com.pafoid.skate.editor.commands.terrain.ClearTrailsCommand
import com.pafoid.skate.editor.commands.terrain.CreateTerrainAssetCommand
import com.pafoid.skate.editor.commands.terrain.RerollTerrainCommand
import com.pafoid.skate.editor.commands.terrain.SetTerrainStampsCommand
import com.pafoid.skate.editor.commands.terrain.TerrainStrokeCommand
import com.pafoid.skate.editor.commands.terrain.UsePaintedBiomesCommand
import com.pafoid.skate.editor.terrain.TerrainBrush
import com.pafoid.skate.editor.terrain.TerrainEditRecorder
import com.pafoid.skate.editor.terrain.TerrainEditRecorder.Snapshot
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.engine.assets.terrain.TerrainAssets
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.random.resolveSeed
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.terrain.BiomeSource
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.TerrainStamp
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put
import org.joml.Vector3f
import java.io.File

private val SCENE = OpParam("scene", OpParamType.STRING, required = true, doc = "Scene name")
private val ENTITY = OpParam("entity", OpParamType.ENTITY, required = true, doc = "Path of the entity with the TerrainComponent, Parent/Child")
private val TARGET = listOf(SCENE, ENTITY)

/**
 * Terrain editing: presets, stamps, the `.skterrain` asset, reroll, trails, painted biomes and brush
 * strokes. The editor passes the inspected [TerrainComponent] and its [TerrainEditing]; the tools name the scene and
 * entity. A tool call runs on a session with no `TerrainSystem`, so the stroke operations build the terrain themselves.
 */
object TerrainOps {
    /** [terrain] is the editor's component; the tools address it by [scene] and [entity]. */
    data class Target(val scene: String = "", val entity: String = "", val terrain: TerrainComponent? = null) {
        val fromTool: Boolean get() = terrain == null
    }

    data class Preset(val target: Target, val preset: TerrainPreset)
    data class Stamps(val target: Target, val stamps: List<TerrainStamp>)
    data class Reroll(val target: Target, val discardEdits: Boolean, val editing: TerrainEditing? = null)

    /** [editing] is the editor's own (its data folder, registry and toast); tools get one for the session. */
    data class WithEditing(val target: Target, val editing: TerrainEditing? = null)

    /** A stroke the editor's brush already applied: the touched chunks before and after. */
    class Recorded(val before: Map<Pair<Int, Int>, Snapshot>, val after: Map<Pair<Int, Int>, Snapshot>)

    /**
     * One brush stroke: [tool] at each of [points] (terrain-local x, z) for [step] seconds, or the editor's
     * [recorded] stroke. [height] is the Flatten target (default: the ground under the first point).
     */
    data class Stroke(
        val target: Target,
        val tool: TerrainTool,
        val points: List<Pair<Float, Float>> = emptyList(),
        val radius: Float = TerrainToolState().radius,
        val strength: Float = TerrainToolState().strength,
        val step: Float = DEFAULT_STEP,
        val noiseScale: Float = TerrainToolState().noiseScale,
        val biome: Int = 0,
        val height: Float? = null,
        val recorded: Recorded? = null,
        val editing: TerrainEditing? = null,
    )

    val applyPreset = object : Operation<Preset>(
        "terrain.applyPreset", "Replaces a terrain's recipe with a preset's", OpKind.EDIT,
        TARGET + OpParam("preset", OpParamType.STRING, required = true, doc = TerrainPreset.entries.joinToString("|") { it.name }),
    ) {
        override fun parse(args: OpArgs) = Preset(args.target(), args.enum("preset"))
        override fun run(session: EditorSession, args: Preset): OpResult {
            val terrain = session.terrain(args.target)
            if (terrain.recipe == args.preset.recipe()) return edited(false)
            session.execute(ApplyTerrainPresetCommand(terrain, args.preset))
            return edited(true)
        }
    }

    val setStamps = object : Operation<Stamps>(
        "terrain.setStamps", "A terrain's stamps (the whole list, terrain-local metres)", OpKind.EDIT,
        TARGET + OpParam("stamps", OpParamType.JSON, required = true, doc = "{\"stamps\": [...]}: the stamps, as in the scene file"),
    ) {
        override fun parse(args: OpArgs): Stamps {
            val value = args.json("stamps")
            val list = (value as? JsonObject)?.get("stamps") ?: value ?: throw OpFailure("Missing 'stamps'")
            val stamps = try {
                Json.decodeFromJsonElement(ListSerializer(TerrainStamp.serializer()), list)
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'stamps' is not valid: ${e.message}")
            }
            return Stamps(args.target(), stamps)
        }

        override fun run(session: EditorSession, args: Stamps): OpResult {
            val command = SetTerrainStampsCommand(session.terrain(args.target), args.stamps)
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val createAsset = object : Operation<WithEditing>(
        "terrain.createAsset", "Creates the terrain's .skterrain asset under Assets/Data (needed to keep sculpted or painted data)", OpKind.FILE, TARGET,
    ) {
        override fun parse(args: OpArgs) = WithEditing(args.target())
        override fun run(session: EditorSession, args: WithEditing): OpResult {
            val terrain = session.terrain(args.target)
            if (terrain.asset.isNotBlank()) return assetResult(false, terrain, null)
            val editing = args.editing ?: session.terrainEditing()
            val command = CreateTerrainAssetCommand(terrain, editing::createAsset)
            session.execute(command)
            return assetResult(true, terrain, command.folder)
        }
    }

    val reroll = object : Operation<Reroll>(
        "terrain.reroll", "Rerolls a terrain (next seed offset); discardEdits also deletes its sculpted and painted chunks", OpKind.EDIT,
        TARGET + OpParam("discardEdits", OpParamType.BOOL, required = false, doc = "Delete the sculpted and painted chunks too (default false)"),
    ) {
        override fun parse(args: OpArgs) = Reroll(args.target(), args.bool("discardEdits", false))
        override fun run(session: EditorSession, args: Reroll): OpResult {
            val terrain = session.terrain(args.target)
            val editing = args.editing ?: session.terrainEditing()
            val folder = terrain.asset.takeIf { it.isNotBlank() }?.let { runCatching { TerrainAssets.source.folder(it) }.getOrNull() }
            session.execute(RerollTerrainCommand(terrain, args.discardEdits, folder, editing::save))
            return edited(true)
        }
    }

    val clearTrails = object : Operation<Target>("terrain.clearTrails", "Clears a terrain's trails (ruts, footprints)", OpKind.EDIT, TARGET) {
        override fun parse(args: OpArgs) = args.target()
        override fun run(session: EditorSession, args: Target): OpResult {
            val command = ClearTrailsCommand(session.terrain(args))
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val usePaintedBiomes = object : Operation<WithEditing>(
        "terrain.usePaintedBiomes", "Switches a terrain to painted biomes, starting from the biomes it shows now", OpKind.EDIT, TARGET,
    ) {
        override fun parse(args: OpArgs) = WithEditing(args.target())
        override fun run(session: EditorSession, args: WithEditing): OpResult {
            val terrain = session.terrain(args.target)
            if (terrain.biomeSource == BiomeSource.PAINTED) return edited(false)
            val editing = args.editing ?: session.terrainEditing()
            if (args.target.fromTool) {
                // The painted ids live in the asset: without one the switch would not survive a save
                ensureAsset(session, terrain, editing)
                session.buildTerrain(terrain)
            }
            session.execute(UsePaintedBiomesCommand(terrain, editing::save))
            return edited(true)
        }
    }

    val stroke = object : Operation<Stroke>(
        "terrain.stroke",
        "One sculpt or paint stroke along terrain-local points; creates the terrain asset first if needed", OpKind.EDIT,
        TARGET + listOf(
            OpParam("tool", OpParamType.STRING, required = true, doc = BRUSHES.joinToString("|") { it.name.lowercase() }),
            OpParam("points", OpParamType.JSON, required = true, doc = "{\"points\": [[x, z], ...]}: terrain-local metres, one brush step each"),
            OpParam("radius", OpParamType.FLOAT, required = false, doc = "Brush radius in metres (default 5)"),
            OpParam("strength", OpParamType.FLOAT, required = false, doc = "Raise/Lower: metres per second; others: blend rate per second (default 2)"),
            OpParam("step", OpParamType.FLOAT, required = false, doc = "Seconds of brush per point (default $DEFAULT_STEP)"),
            OpParam("noiseScale", OpParamType.FLOAT, required = false, doc = "Noise: bump size in metres (default 8)"),
            OpParam("biome", OpParamType.INT, required = false, doc = "Paint: biome index (default 0)"),
            OpParam("height", OpParamType.FLOAT, required = false, doc = "Flatten: target height (default: the ground under the first point)"),
        ),
    ) {
        override fun parse(args: OpArgs): Stroke {
            val raw = args.string("tool")
            val tool = BRUSHES.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: throw OpFailure("'tool' must be one of ${BRUSHES.joinToString { it.name.lowercase() }}")
            val defaults = TerrainToolState()
            return Stroke(
                target = args.target(),
                tool = tool,
                points = points(args.json("points")),
                radius = args.float("radius", defaults.radius).coerceIn(TerrainToolState.MIN_RADIUS, TerrainToolState.MAX_RADIUS),
                strength = args.float("strength", defaults.strength).coerceIn(TerrainToolState.MIN_STRENGTH, TerrainToolState.MAX_STRENGTH),
                step = args.float("step", DEFAULT_STEP).also { if (it <= 0f || !it.isFinite()) throw OpFailure("'step' must be more than 0") },
                noiseScale = args.float("noiseScale", defaults.noiseScale).coerceIn(TerrainToolState.MIN_NOISE_SCALE, TerrainToolState.MAX_NOISE_SCALE),
                biome = args.int("biome", 0),
                height = args.optFloat("height"),
            )
        }

        override fun run(session: EditorSession, args: Stroke): OpResult {
            val terrain = session.terrain(args.target)
            val editing = args.editing ?: session.terrainEditing()
            val painted = args.tool == TerrainTool.PAINT_BIOME
            val recorded = args.recorded ?: paint(session, terrain, editing, args) ?: return edited(false)
            // Already applied (by the brush, or above): one undo step that restores the chunks and saves the asset
            session.undoRedo.pushCommand(TerrainStrokeCommand(terrain, recorded.before, recorded.after, painted, editing::save))
            editing.save(terrain)
            return OpResult.Ok(buildJsonObject {
                put("changed", true)
                put("chunks", recorded.before.size)
            })
        }
    }

    /** The tools' stroke: builds the terrain, makes sure it has an asset, then applies [args] point by point. */
    private fun paint(session: EditorSession, terrain: TerrainComponent, editing: TerrainEditing, args: Stroke): Recorded? {
        if (args.recorded == null && !args.target.fromTool) throw OpFailure("An editor stroke passes its recorded chunks")
        if (args.points.isEmpty()) throw OpFailure("'points' is empty")
        if (args.tool == TerrainTool.PAINT_BIOME && args.biome !in terrain.biomes.indices) {
            throw OpFailure("'biome' must be 0..${terrain.biomes.size - 1}")
        }
        ensureAsset(session, terrain, editing)
        session.buildTerrain(terrain)
        if (args.tool == TerrainTool.PAINT_BIOME && terrain.biomeSource != BiomeSource.PAINTED) {
            session.execute(UsePaintedBiomesCommand(terrain, editing::save))
            // The source is part of the build key: rebuild, which loads the painted ids just saved
            session.buildTerrain(terrain)
        }
        val runtime = terrain.runtime
        val field = runtime.heightField ?: throw OpFailure("Terrain '${terrain.gameObject?.name}' has no height field")
        val recorder = TerrainEditRecorder()
        val (x0, z0) = args.points.first()
        val start = Vector3f(x0, field.heightAt(x0, z0), z0)
        val flattenTo = args.height ?: start.y
        var changed = 0
        for ((x, z) in args.points) {
            changed += if (args.tool == TerrainTool.PAINT_BIOME) {
                TerrainBrush.paint(runtime, x, z, args.radius, args.biome, recorder)
            } else {
                TerrainBrush.sculpt(
                    runtime, args.tool, x, z, args.radius, args.strength, args.step, flattenTo, recorder,
                    noiseScale = args.noiseScale, rampFrom = start, rampTo = args.height ?: field.heightAt(x, z),
                )
            }
        }
        if (changed == 0 || recorder.isEmpty) return null
        runtime.markEdited()
        return Recorded(LinkedHashMap(recorder.before), recorder.after(runtime))
    }

    private fun ensureAsset(session: EditorSession, terrain: TerrainComponent, editing: TerrainEditing) {
        if (terrain.asset.isNotBlank()) return
        session.execute(CreateTerrainAssetCommand(terrain, editing::createAsset))
        if (terrain.asset.isBlank()) throw OpFailure("Terrain '${terrain.gameObject?.name}' has no asset and none could be created")
    }

    private fun assetResult(changed: Boolean, terrain: TerrainComponent, folder: File?) = OpResult.Ok(buildJsonObject {
        put("changed", changed)
        put("asset", terrain.asset)
        folder?.let { put("folder", it.path) }
    })

    /** The folder a [createAsset] result reports, for the editor's toast. */
    fun createdFolder(result: OpResult): File? =
        ((result as? OpResult.Ok)?.data as? JsonObject)?.get("folder")?.let { (it as? JsonPrimitive)?.content }?.let(::File)

    val all: List<Operation<*>> = listOf(applyPreset, setStamps, createAsset, reroll, clearTrails, usePaintedBiomes, stroke)
}

/** Default seconds of brush per stroke point: two editor frames at 60 fps. */
const val DEFAULT_STEP = 1f / 30f

private val BRUSHES = TerrainTool.entries.filter { it.sculpt || it == TerrainTool.PAINT_BIOME }

private fun OpArgs.target() = TerrainOps.Target(string("scene"), string("entity"))

private fun EditorSession.terrain(target: TerrainOps.Target): TerrainComponent {
    target.terrain?.let { return it }
    val entity = entity(scene(target.scene), target.entity)
    val terrain = entity.getComponent<TerrainComponent>() ?: throw OpFailure("'${target.entity}' has no TerrainComponent")
    if (!terrain.enabled) throw OpFailure("The terrain on '${target.entity}' is disabled")
    return terrain
}

/** The tools' terrain service: the project's Assets/Data folder and registry, errors to the log. */
private fun EditorSession.terrainEditing() = TerrainEditing(
    dataDir = { File(project.getProjectDirectory().absoluteFile, "Assets/Data") },
    register = { folder -> projects.assetRegistry()?.register(folder) },
    session = { this },
    onError = { engine.logger.log(it, LogLevel.ERROR) },
)

/**
 * What the `TerrainSystem` does each frame, once: applies the asset's document, builds the chunks for the current key
 * and loads the saved ones. Streamed terrains build chunks around a camera, which a session has not.
 */
private fun EditorSession.buildTerrain(terrain: TerrainComponent) {
    if (terrain.isStreamed()) throw OpFailure("Terrain '${terrain.gameObject?.name}' streams its chunks: sculpt and paint it in the editor")
    TerrainAssets.beforeBuild(terrain)
    val built = terrain.runtime.ensureBuilt(terrain.key(resolveSeed(project.randomSeed)), parallel = false)
    TerrainAssets.afterBuild(terrain, built)
}

private fun points(value: JsonElement?): List<Pair<Float, Float>> {
    val list = ((value as? JsonObject)?.get("points") ?: value) as? JsonArray ?: throw OpFailure("'points' must be a list of [x, z]")
    return list.map { p ->
        val xz = (p as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.floatOrNull }
        if (xz == null || xz.size != 2 || !xz.all { it.isFinite() }) throw OpFailure("Each point is [x, z] in metres, not $p")
        xz[0] to xz[1]
    }
}
