package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.material.MaterialSchema.Companion.Param
import com.pafoid.skate.engine.render.material.MaterialSchema.Companion.Tex
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.templates.Instructions
import java.io.File

internal object WarehouseFiles {
    const val YARD_KEY = "skatepark.sign.yard"
    const val PARK_KEY = "skatepark.sign.park"
    const val SAND = "Assets/Materials/warehouse_sand.skmat"
    const val SNOW = "Assets/Materials/warehouse_snow.skmat"

    private val PARTS = WarehouseParts.HALL_PARTS + WarehouseParts.YARD_PARTS
    private val STRINGS = mapOf(YARD_KEY to "Pool yard", PARK_KEY to "Skatepark")
    private val STRINGS_FR = mapOf(YARD_KEY to "Cour et bassin", PARK_KEY to "Skatepark")

    val paths: List<String>
        get() = PARTS.map { "Assets/Models/${it.model}.obj" } +
            WarehouseTextures.files.map { "Assets/Textures/$it" } + listOf(SAND, SNOW)

    fun write(assetsDir: File) {
        PARTS.forEach { it.solid.mesh.write(File(assetsDir, "Models/${it.model}.obj")) }
        WarehouseTextures.write(File(assetsDir, "Textures"))
        val sand = ground("Indoor sand", listOf(0.76f, 0.7f, 0.5f, 1f), 0.95f, SurfaceTypes.SAND.id)
        val snow = ground("Indoor snow", listOf(0.92f, 0.94f, 0.97f, 1f), 0.6f, SurfaceTypes.SNOW.id)
        for ((path, material) in listOf(SAND to sand, SNOW to snow)) {
            material.save(File(assetsDir, path.removePrefix("Assets/")).also { it.parentFile.mkdirs() })
        }
        appendStrings(File(assetsDir, ProjectLayout.STRINGS_FILE), STRINGS)
        appendStrings(File(assetsDir, Instructions.FR_STRINGS_FILE), STRINGS_FR)
    }

    private fun ground(name: String, color: List<Float>, roughness: Float, surface: String) = MaterialAsset(
        name = name, params = mapOf(Param.BASE_COLOR to color, Param.ROUGHNESS_FACTOR to listOf(roughness)),
        textures = mapOf(Tex.AO to "Assets/Textures/${WarehouseTextures.SHADE}"), surface = surface,
    )

    private fun appendStrings(file: File, strings: Map<String, String>) =
        file.appendText(strings.entries.joinToString("\n", postfix = "\n") { "${it.key}=${it.value}" })
}
