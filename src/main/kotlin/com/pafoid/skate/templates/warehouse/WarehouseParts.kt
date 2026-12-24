package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.templates.warehouse.WarehouseDressing.container
import com.pafoid.skate.templates.warehouse.WarehouseDressing.hallProps
import com.pafoid.skate.templates.warehouse.WarehouseDressing.yardProps
import com.pafoid.skate.templates.warehouse.WarehouseGround.ground
import com.pafoid.skate.templates.warehouse.WarehouseMurals.mainMural
import com.pafoid.skate.templates.warehouse.WarehouseMurals.sideMural
import com.pafoid.skate.templates.warehouse.WarehouseMurals.yardMural
import com.pafoid.skate.templates.warehouse.WarehouseSteel.frame
import com.pafoid.skate.templates.warehouse.WarehouseSteel.lampGlow
import com.pafoid.skate.templates.warehouse.WarehouseSteel.yardLampGlow
import com.pafoid.skate.templates.warehouse.WarehouseSteel.yardSteel
import com.pafoid.skate.templates.warehouse.WarehouseWalls.cladding
import com.pafoid.skate.templates.warehouse.WarehouseWalls.fence
import com.pafoid.skate.templates.warehouse.WarehouseWalls.glass
import com.pafoid.skate.templates.warehouse.WarehouseWalls.plinth
import com.pafoid.skate.templates.warehouse.WarehouseWalls.sheeting
import org.joml.Vector3f

internal class WarehousePart(
    val name: String,
    val look: WarehouseLooks.() -> RenderComponent,
    val ground: Area? = null,
    val build: SolidMesh.() -> Unit,
) {
    val model get() = name.lowercase()
    val solid: SolidMesh by lazy { SolidMesh().apply(build) }
}

internal object WarehouseParts {
    val HALL_LIGHT = Vector3f(0.95f, 0.97f, 1f)
    val YARD_LIGHT = Vector3f(1f, 0.72f, 0.42f)

    val HALL_PARTS = tiles("Warehouse_Ground", WarehouseGround.HALL_GROUND) { hallConcrete() } + listOf(
        WarehousePart("Warehouse_Plinth", { hallConcrete() }) { plinth() },
        WarehousePart("Warehouse_Sheeting", { RenderComponent(material = indoors(sheet())) }) { sheeting() },
        WarehousePart("Warehouse_Frame", { RenderComponent(material = indoors(paint)) }) { frame() },
        WarehousePart("Warehouse_Glass", { glass() }) { glass() },
        WarehousePart("Warehouse_Lamps", { glow(HALL_LIGHT) }) { lampGlow() },
        WarehousePart("Warehouse_Props", { RenderComponent(material = indoors(paint)) }) { hallProps() },
        WarehousePart("Warehouse_Mural", { indoorMural(WarehouseTextures.MURAL) }) { mainMural() },
        WarehousePart("Warehouse_Mural_Burst", { indoorMural(WarehouseTextures.MURAL_BURST) }) { sideMural() },
    )

    val YARD_PARTS = tiles("Yard_Ground", WarehouseGround.YARD_GROUND) { tarmac() } + listOf(
        WarehousePart("Yard_Fence", { yardConcrete() }) { fence() },
        WarehousePart("Yard_Cladding", { RenderComponent(material = sheet()) }) { cladding() },
        WarehousePart("Yard_Container", { RenderComponent(material = sheet()) }) { container() },
        WarehousePart("Yard_Steel", { RenderComponent(material = paint) }) { yardSteel() },
        WarehousePart("Yard_Props", { RenderComponent(material = paint) }) { yardProps() },
        WarehousePart("Yard_Lamps", { glow(YARD_LIGHT) }) { yardLampGlow() },
        WarehousePart("Yard_Mural", { RenderComponent(material = picture(WarehouseTextures.MURAL_BURST)) }) {
            yardMural()
        },
    )

    private fun tiles(name: String, tiles: List<Area>, look: WarehouseLooks.() -> RenderComponent) =
        tiles.mapIndexed { i, tile -> WarehousePart("${name}_${i + 1}", look, tile) { ground(tile) } }

    private fun WarehouseLooks.indoorMural(name: String) = RenderComponent(material = indoors(picture(name)))

    private fun glow(color: Vector3f) = RenderComponent(
        material = Material(emissiveFactor = Vector3f(color).mul(3f)), castShadow = false,
    )
}
