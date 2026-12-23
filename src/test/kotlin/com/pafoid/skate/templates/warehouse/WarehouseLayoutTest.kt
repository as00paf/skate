package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CompoundHullCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.SpotCameraTuning
import com.pafoid.skate.engine.gameplay.camera.SpotFollow
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.SkateGameTemplate
import com.pafoid.skate.templates.TemplateContext
import com.pafoid.skate.templates.pathEchoAssets
import com.pafoid.skate.templates.prefabsOver
import com.pafoid.skate.templates.warehouse.WarehouseLayout.BASIN
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.PARK
import com.pafoid.skate.templates.warehouse.WarehouseLayout.TRAIL_PATCHES
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class WarehouseLayoutTest {
    @TempDir
    lateinit var dir: File

    private fun scene(): Scene =
        SkateGameTemplate.buildScenes(TemplateContext(dir, "Park", NewProjectSettings()), prefabsOver(pathEchoAssets()))
            .single()

    private fun all(go: GameObject): List<GameObject> = listOf(go) + go.children.flatMap(::all)

    private fun samples(area: Area): List<Vector3f> {
        val points = ArrayList<Vector3f>()
        var x = area.west + 0.25f
        while (x < area.east) {
            var z = area.south + 0.25f
            while (z < area.north) {
                points += Vector3f(x, 0f, z)
                z += 0.5f
            }
            x += 0.5f
        }
        return points
    }

    @Test
    fun Warehouse_GroundReachesEveryWall_AroundTheParkTheTrailPatchesAndTheBasin() {
        fun uncovered(area: Area, holes: List<Area>) = samples(area).filter { p ->
            (holes + tiles(area, holes)).count { it.contains(p.x, p.z) } != 1
        }
        assertEquals(emptyList<Vector3f>(), uncovered(HALL, listOf(PARK, TRAIL_PATCHES)))
        assertEquals(emptyList<Vector3f>(), uncovered(YARD, listOf(BASIN)))
    }

    @Test
    fun Warehouse_WritesEveryFileItsSceneNames() {
        File(dir, "Assets").mkdirs()
        SkateGameTemplate.writeFiles(TemplateContext(dir, "Park", NewProjectSettings()))
        SkateGameTemplate.ownFiles.forEach { assertTrue(File(dir, it).length() > 0, it) }

        val renders = all(scene()).mapNotNull { it.getComponent<RenderComponent>() }
        val used = renders.flatMap { r ->
            listOf(r.model?.path, r.material?.baseColorTexture?.filePath, r.material?.normalMap?.filePath,
                r.material?.aoTexture?.filePath)
        }.filterNotNull().filter { "warehouse" in it || "yard_" in it }.toSet()
        assertTrue(used.size > 15, used.toString())
        used.forEach { assertTrue(File(it).isFile, it) }
    }

    @Test
    fun Warehouse_SignsHaveAnEnglishAndAFrenchText() {
        File(dir, "Assets").mkdirs()
        SkateGameTemplate.writeFiles(TemplateContext(dir, "Park", NewProjectSettings()))
        val keys = all(scene()).mapNotNull { it.getComponent<WorldTextComponent>()?.key }
        assertEquals(2, keys.size)
        for (file in listOf("strings.properties", "strings_fr.properties")) {
            val lines = File(dir, "Assets/$file").readLines()
            keys.forEach { key -> assertTrue(lines.any { it.startsWith("$key=") && it.length > key.length + 1 }, key) }
        }
    }

    @Test
    fun Warehouse_TheParkIsShaded_AndTheBasinSkaterAndYardAreNot() {
        val scene = scene()
        fun shaded(go: GameObject) = go.getComponent<RenderComponent>()?.material?.aoTexture != null
        val outside = scene.children.filter {
            it.name.startsWith(PrefabsGenerator.SWIM_BASIN) ||
                it.name in listOf("Skater", "Skateboard", Warehouse.YARD_NAME)
        }
        assertEquals(emptyList<String>(), outside.flatMap(::all).filter(::shaded).map { it.name })
        val inside = scene.children - outside.toSet()
        val bright = inside.flatMap(::all).filter { it.getComponent<RenderComponent>() != null && !shaded(it) }
        assertEquals(listOf("Warehouse_Lamps"), bright.map { it.name })
    }

    @Test
    fun Warehouse_TheTrailPatchesKeepTheirSurface_WithAnIndoorMaterial() {
        File(dir, "Assets").mkdirs()
        SkateGameTemplate.writeFiles(TemplateContext(dir, "Park", NewProjectSettings()))
        val scene = scene()
        for ((name, layer) in listOf(PrefabsGenerator.SAND_PATCH to 0, PrefabsGenerator.SNOW_PATCH to 3)) {
            val terrain = requireNotNull(scene.children.single { it.name == name }.getComponent<TerrainComponent>())
            val material = MaterialAsset.load(File(dir, terrain.layers[layer].material))
            assertEquals(terrain.layers[layer].surface, material.surface)
            assertEquals(1, material.textures.size)
        }
    }

    @Test
    fun Warehouse_TheSunsShadowsReachAcrossTheHall() {
        val diagonal = Vector3f(HALL.east - HALL.west, 0f, HALL.north - HALL.south).length()
        assertTrue(requireNotNull(SceneSun.of(scene())).shadowDistance > diagonal)
    }

    @Test
    fun Warehouse_SolidPropsStandAgainstTheWalls() {
        val names = listOf("Warehouse_Props", "Warehouse_Frame", "Yard_Props", "Yard_Container")
        val solids = all(scene()).filter { it.name in names }
        assertEquals(names.size, solids.size)
        solids.forEach { go ->
            val room = if (go.name.startsWith("Yard")) YARD else HALL
            requireNotNull(go.getComponent<CompoundHullCollider3D>()).hulls.forEach { hull ->
                val gap = minOf(
                    hull.minOf { it.x } - room.west, room.east - hull.maxOf { it.x },
                    hull.minOf { it.z } - room.south, room.north - hull.maxOf { it.z },
                )
                assertTrue(gap < 2f, "${go.name} stands $gap m from the nearest wall: $hull")
            }
        }
    }

    @Test
    fun Warehouse_TheSpotCameraFilmsFromTheRidersSideOfTheWall() {
        val spots = scene().findByTag(PrefabsGenerator.CAMERA_SPOT_TAG)
            .map { Vector3f(requireNotNull(it.getComponent<Transform>()).translation) }
        val tuning = SpotCameraTuning()
        for (room in listOf(HALL, YARD)) {
            val outside = samples(room).filter { rider ->
                val spot = spots[SpotFollow.nearest(spots, rider)]
                val eye = SpotFollow.desired(spot, rider, tuning.minDistance, tuning.maxDistance)
                !room.contains(eye.x, eye.z)
            }
            assertEquals(emptyList<Vector3f>(), outside)
        }
    }
}
