package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.water.WaterSchema
import com.pafoid.skate.templates.MarbleRunTemplate.Floor
import com.pafoid.skate.templates.MarbleRunTemplate.LEVELS
import com.pafoid.skate.templates.MarbleRunTemplate.Level
import com.pafoid.skate.templates.MarbleRunTemplate.Ramp
import org.joml.Vector3f
import java.io.File
import kotlin.random.Random

internal class MarbleRunScenery(private val assetsPrefix: String) {

    private val stone
        get() = Material(
            baseColorTexture = Texture(filePath = "${assetsPrefix}Textures/$STONE_TEXTURE"),
            normalMap = Texture(filePath = "${assetsPrefix}Textures/$STONE_NORMAL_TEXTURE"),
            roughnessFactor = 0.72f,
        )

    fun slab(piece: String) = render(slabModel(piece))

    private fun render(model: String, material: Material = stone) =
        RenderComponent(`3dModel`(assetsPrefix + "Models/$model.obj"), material)

    fun hazard(model: String) =
        render(model, Material(roughnessFactor = 0.35f, emissiveFactor = Vector3f(0.18f, 0.01f, 0.005f)))

    fun gem() = render("gem", Material(roughnessFactor = 0.08f, emissiveFactor = Vector3f(0.03f, 0.34f, 0.42f)))

    fun goalPad() = render("goal_pad", Material(roughnessFactor = 0.4f, emissiveFactor = Vector3f(0.35f, 0.19f, 0.01f)))

    fun marble() = Material(
        baseColorTexture = Texture(filePath = "${assetsPrefix}Textures/$MARBLE_TEXTURE"), roughnessFactor = 0.12f,
    )

    private fun prop(name: String, position: Vector3f, render: RenderComponent) =
        GameObject(name).addComponent(Transform(position)).addComponent(render)

    fun around(level: Level): GameObject {
        val n = level.number
        val x = level.start.x
        val group = GameObject("Scenery_$n").addComponent(Transform())
        (level.floors.map(Floor::name) + level.ramps.map(Ramp::name)).forEach {
            group.addChild(prop("Pier_$it", Vector3f(x, 0f, 0f), render(pierModel(it))))
        }
        level.crushers.forEach {
            val frame = Material(roughnessFactor = 0.4f, metallicFactor = 0.2f)
            group.addChild(
                prop("Frame_${it.name}", Vector3f(it.center.x, 0f, it.center.z), render("crusher_frame", frame)),
            )
        }
        columns(level).forEach(group::addChild)
        val end = level.floors.minOf(Floor::zTo)
        val side = if (n % 2 == 0) 10.5f else -10.5f
        group.addChild(prop("Lighthouse_$n", Vector3f(x + side, 0f, end - 38f), render("lighthouse")))
        return group
    }

    private fun columns(level: Level): List<GameObject> {
        val random = Random(COLUMN_SEED + level.number)
        fun between(low: Float, high: Float) = low + random.nextFloat() * (high - low)
        val rows = generateSequence(-3f) { it - 9f }.takeWhile { it > level.floors.minOf(Floor::zTo) - 14f }
        val spots = rows.flatMap { z -> ObjMesh.SIDES.map { it to z } }.filter { random.nextFloat() < 0.8f }
        return spots.mapIndexed { i, (side, z) ->
            val width = between(0.75f, 1.2f)
            val position = Vector3f(level.start.x + side * between(8.5f, 17.5f), 0f, z + between(0f, 4f))
            GameObject("Column_${level.number}_${i + 1}")
                .addComponent(Transform(position, Vector3f(width, 1f, width), Vector3f(0f, between(0f, 360f), 0f)))
                .addComponent(render(COLUMNS.keys.random(random)))
        }.toList()
    }

    fun goal(level: Level): List<GameObject> {
        val n = level.number
        val gold = Material(roughnessFactor = 0.45f, emissiveFactor = Vector3f(0.12f, 0.07f, 0.01f))
        return listOf(
            prop("GoalPost_$n", Vector3f(level.goal).add(0f, 0f, -1.6f), render("goal_arch", gold)),
            GameObject("GoalGlow_$n").addComponent(Transform(Vector3f(level.goal).add(0f, 0.15f, 0f)))
                .addComponent(MarbleRunEffects.goalSparks()),
            GameObject("GoalLight_$n").addComponent(Transform(Vector3f(level.goal).add(0f, 1.6f, 0f)))
                .addComponent(
                    PointLightComponent(Vector3f(1f, 0.7f, 0.3f), intensity = 2.2f, linear = 0.35f, quadratic = 0.44f),
                ),
        )
    }

    companion object {
        private const val STONE_TEXTURE = "causeway_stone.png"
        private const val STONE_NORMAL_TEXTURE = "causeway_stone_normal.png"
        private const val MARBLE_TEXTURE = "marble_swirl.png"
        private const val COLUMN_SEED = 41

        private val COLUMNS: Map<String, () -> ObjMesh> = mapOf(
            "column_low" to { MarbleRunProps.column(-3.4f, broken = false) },
            "column_tall" to { MarbleRunProps.column(1.2f, broken = false) },
            "column_broken_low" to { MarbleRunProps.column(-2.2f, broken = true) },
            "column_broken_tall" to { MarbleRunProps.column(2.2f, broken = true) },
        )

        private val PROPS: Map<String, () -> ObjMesh> = COLUMNS + mapOf<String, () -> ObjMesh>(
            "lighthouse" to MarbleRunProps::lighthouse,
            "goal_arch" to MarbleRunProps::goalArch,
            "goal_pad" to { MarbleRunProps.goalPad(MarbleRunTemplate.GOAL_HALF) },
            "crusher_frame" to MarbleRunProps::crusherFrame,
            "gem" to MarbleRunProps::gem,
            "spikes" to { MarbleRunProps.spikes(LEVELS.flatMap(Level::spikes).first().half) },
            "crusher" to { MarbleRunProps.hazardBlock(LEVELS.flatMap(Level::crushers).first().half) },
            "pusher" to { MarbleRunProps.hazardBlock(LEVELS.flatMap(Level::pushers).first().half) },
        )

        fun slabModel(piece: String) = piece.lowercase()

        fun pierModel(piece: String) = "pier_${piece.lowercase()}"

        private val pieces get() =
            LEVELS.flatMap { level -> level.floors.map(Floor::name) + level.ramps.map(Ramp::name) }

        val files: List<String>
            get() = (pieces.map(::slabModel) + pieces.map(::pierModel) + PROPS.keys).map { "Assets/Models/$it.obj" } +
                listOf(STONE_TEXTURE, STONE_NORMAL_TEXTURE, MARBLE_TEXTURE).map { "Assets/Textures/$it" } +
                MarbleRunEffects.SEA_MATERIAL

        fun models(): Map<String, ObjMesh> =
            LEVELS.flatMap(::courseModels).toMap() + PROPS.mapValues { (_, build) -> build() }

        private fun courseModels(level: Level): List<Pair<String, ObjMesh>> {
            val starts = level.floors.map(Floor::zFrom) + level.ramps.map(Ramp::zFrom)
            val ends = level.floors.map(Floor::zTo) + level.ramps.map(Ramp::zTo)
            val first = starts.max()
            val last = ends.min()
            fun gapBefore(z: Float) = z != first && z !in ends
            fun gapAfter(z: Float) = z != last && z !in starts
            val floors = level.floors.flatMap { f ->
                val middle = (f.zFrom + f.zTo) / 2f
                val slab = MarbleRunSlab(MarbleRunTemplate.halfExtents(f), gapBefore(f.zFrom), gapAfter(f.zTo), middle)
                val pushed = level.pushers.any { it.center.z == middle }
                val underside = f.top - MarbleRunTemplate.SLAB_THICKNESS
                listOf(
                    slabModel(f.name) to slab.build(railAcross = pushed),
                    pierModel(f.name) to MarbleRunPier(f.halfWidth, underside, underside, f.zFrom, f.zTo).build(),
                )
            }
            val ramps = level.ramps.flatMap { r ->
                val low = r.bottom - MarbleRunTemplate.SLAB_THICKNESS
                val high = r.top - MarbleRunTemplate.SLAB_THICKNESS
                listOf(
                    slabModel(r.name) to MarbleRunSlab(
                        MarbleRunTemplate.halfExtents(r), gapBefore(r.zFrom), gapAfter(r.zTo),
                    ).build(),
                    pierModel(r.name) to MarbleRunPier(r.halfWidth, low, high, r.zFrom, r.zTo).build(),
                )
            }
            return floors + ramps
        }

        fun write(assetsDir: File) {
            models().forEach { (name, mesh) -> mesh.write(File(assetsDir, "Models/$name.obj")) }
            val textures = File(assetsDir, "Textures")
            MarbleRunTextures.write(
                File(textures, STONE_TEXTURE), File(textures, STONE_NORMAL_TEXTURE), File(textures, MARBLE_TEXTURE),
            )
            File(assetsDir, "Materials").mkdirs()
            lagoon().save(File(assetsDir, MarbleRunEffects.SEA_MATERIAL.removePrefix("Assets/")))
        }

        private fun lagoon() = MaterialAsset(name = "Lagoon", schema = WaterSchema.ID, params = mapOf(
            WaterSchema.Param.SHALLOW_COLOR to listOf(0.22f, 0.78f, 0.74f),
            WaterSchema.Param.DEEP_COLOR to listOf(0.005f, 0.17f, 0.25f),
            WaterSchema.Param.ABSORPTION_DISTANCE to listOf(7f),
            WaterSchema.Param.ROUGHNESS to listOf(0.07f),
            WaterSchema.Param.NORMAL_SCALE to listOf(0.3f, 0.22f),
            WaterSchema.Param.NORMAL_TILING to listOf(0.05f, 0.13f),
            WaterSchema.Param.FOAM_DISTANCE to listOf(0.7f),
        ))
    }
}
