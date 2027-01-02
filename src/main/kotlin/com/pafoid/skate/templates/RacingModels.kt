package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import java.io.File

internal object RacingModels {
    const val CAR = "SportsCar"
    const val WHEEL_LEFT = "FrontLeftWheel"
    const val WHEEL_RIGHT = "FrontRightWheel"
    const val TAXI = "Taxi"
    const val PARKED = "NormalCar1"
    const val STREET = "Street_Straight"
    const val STREET_CORNER = "Street_Curve"
    const val STREETLIGHT = "Streetlight_Single"
    const val TRAFFIC_LIGHT = "TrafficLight"
    const val WARNING_SIGN = "Sign_Triangle"

    private const val RESOURCES = "/templates/racing/models"

    private class Pack(
        val slug: String,
        val title: String,
        val archive: String,
        val url: String,
        val models: List<String>,
    )

    private val PACKS = listOf(
        Pack(
            "lowpoly-cars", "Cars", "Realistic Car Pack - Nov 2018.zip",
            "https://quaternius.itch.io/lowpoly-cars",
            listOf(CAR, WHEEL_LEFT, WHEEL_RIGHT, TAXI, PARKED) + RacingRival.entries.map { it.model },
        ),
        Pack(
            "lowpoly-modular-street-pack", "Modular Streets", "Street Pack by @Quaternius.zip",
            "https://opengameart.org/content/lowpoly-modular-street-pack",
            listOf(STREET, STREET_CORNER, STREETLIGHT, TRAFFIC_LIGHT, WARNING_SIGN),
        ),
    )

    private val folder = AssetFolder.MODELS.dirName

    val PATHS: List<String>
        get() = PACKS.flatMap(Pack::models).map { "Assets/$folder/$it.glb" } +
            (RacingRoad.parts().map { it.name } + RacingBuildings.MODELS.keys).map { "Assets/$folder/$it.obj" }

    fun write(projectDir: File, assetsDir: File) {
        val models = File(assetsDir, folder).also { it.mkdirs() }
        RacingRoad.parts().forEach { it.mesh.write(File(models, "${it.name}.obj")) }
        RacingBuildings.MODELS.forEach { (name, build) -> build().write(File(models, "$name.obj")) }
        val ledger = PACKS.fold(AttributionLedger.load(projectDir)) { all, pack -> all.upsert(copy(pack, models)) }
        AttributionLedger.save(projectDir, ledger)
    }

    private fun copy(pack: Pack, models: File): LedgerEntry {
        val files = pack.models.map { name ->
            val resource = "$RESOURCES/$name.glb"
            val source = checkNotNull(javaClass.getResourceAsStream(resource)) { "Missing $resource" }
            val file = File(models, "$name.glb")
            source.use { input -> file.outputStream().use(input::copyTo) }
            file
        }
        return LedgerEntry(
            assetIds = files.map { AssetMeta.readOrCreate(it).guid.value },
            provider = "quaternius",
            sourceId = pack.slug,
            variant = pack.archive,
            title = pack.title,
            sourceUrl = pack.url,
            authors = listOf(LedgerAuthor("Quaternius", "https://quaternius.com")),
            license = LedgerLicense("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
            modifications = listOf("Converted from OBJ to GLB; racing car: separate wheels, more colours"),
            retrievedAt = "2026-12-30T00:00:00Z",
            folders = files.map { "Assets/$folder/${it.name}" },
        )
    }

    fun guid(assetsPrefix: String, name: String): String =
        AssetMeta.readOrCreate(File("$assetsPrefix$folder/$name.obj")).guid.value
}
