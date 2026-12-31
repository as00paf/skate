package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.attribution.LedgerAuthor
import com.pafoid.skate.engine.assets.attribution.LedgerEntry
import com.pafoid.skate.engine.assets.attribution.LedgerLicense
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import java.io.File

internal object WeaponModels {
    private const val RESOURCES = "/templates/fps/models"
    private const val PISTOL = "Pistol.glb"
    private const val BOLT_ACTION = "Rifle.glb"
    private const val RIFLE = "AssaultRifle.glb"
    private const val SMG = "Smg.glb"
    private const val SHOTGUN = "Shotgun.glb"

    private val CC0 = LedgerLicense("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/")

    private class Credit(val files: List<String>, val work: LedgerEntry)

    private fun polyHaven(file: String, slug: String, title: String) = Credit(
        listOf(file),
        LedgerEntry(
            assetIds = emptyList(), provider = "polyhaven", sourceId = slug, variant = "gltf-1k", title = title,
            sourceUrl = "https://polyhaven.com/a/$slug", authors = listOf(LedgerAuthor("Mateusz Sadek")), license = CC0,
            modifications = listOf("One gun kept from the set, merged into one mesh, textures reduced to 512 px"),
            retrievedAt = "2026-12-23T00:00:00Z",
        ),
    )

    private val CREDITS = listOf(
        polyHaven(PISTOL, "service_pistol", "Service Pistol"),
        polyHaven(BOLT_ACTION, "bolt_action_rifle_7_62", "Bolt Action Rifle 7.62"),
        Credit(
            listOf(RIFLE, SMG, SHOTGUN),
            LedgerEntry(
                assetIds = emptyList(), provider = "quaternius", sourceId = "50-lowpoly-guns",
                variant = "Ultimate Gun Pack by Quaternius.zip", title = "Ultimate Guns Pack",
                sourceUrl = "https://quaternius.itch.io/50-lowpoly-guns",
                authors = listOf(LedgerAuthor("Quaternius", "https://quaternius.com")), license = CC0,
                modifications = listOf("Three guns converted from OBJ to GLB, turned to face +Z and scaled to metres"),
                retrievedAt = "2026-12-30T00:00:00Z",
            ),
        ),
    )

    private val FILES: Map<String, String> = mapOf(
        WeaponSamples.PISTOL to PISTOL,
        WeaponSamples.RIFLE to RIFLE,
        WeaponSamples.SNIPER to BOLT_ACTION,
        WeaponSamples.SHOTGUN to SHOTGUN,
        WeaponSamples.LAUNCHER to "Launcher.obj",
        WeaponSamples.SMG to SMG,
        WeaponSamples.ROCKET to "RocketLauncher.obj",
        WeaponSamples.FRAG to "Frag.obj",
        WeaponSamples.FLASH to "Flash.obj",
        WeaponSamples.SMOKE to "Smoke.obj",
        WeaponSamples.MOLOTOV to "Molotov.obj",
        WeaponSamples.C4 to "C4.obj",
    )

    private val DRAWN: Map<String, () -> ObjMesh> = WeaponShapes.ALL.mapKeys { (weapon, _) -> FILES.getValue(weapon) }

    val PATHS: List<String> = FILES.values.distinct().map { "Assets/${AssetFolder.MODELS.dirName}/$it" }

    fun write(projectDir: File) {
        val models = File(projectDir, "Assets/${AssetFolder.MODELS.dirName}").also { it.mkdirs() }
        DRAWN.forEach { (name, draw) -> draw().write(File(models, name)) }
        val ledger = CREDITS.fold(AttributionLedger.load(projectDir)) { ledger, credit ->
            ledger.upsert(entry(credit, credit.files.map { copy(it, models) }))
        }
        AttributionLedger.save(projectDir, ledger)
    }

    fun model(assetsPrefix: String, weapon: String): `3dModel`? =
        FILES[weapon]?.let { `3dModel`("$assetsPrefix${AssetFolder.MODELS.dirName}/$it") }

    fun heldName(weapon: String) = "Gun_$weapon"

    fun held(assetsPrefix: String, weapons: Collection<String> = FILES.keys): List<GameObject> =
        weapons.map { held(assetsPrefix, it, WeaponGrips.of(it)) }

    fun carried(assetsPrefix: String, weapon: String): GameObject {
        val grips = WeaponGrips.of(weapon)
        grips.weaponId = ""
        return held(assetsPrefix, weapon, grips)
    }

    private fun held(assetsPrefix: String, weapon: String, grips: HeldWeaponComponent) = GameObject(heldName(weapon))
        .addComponent(Transform(Vector3f()))
        .addComponent(RenderComponent(model(assetsPrefix, weapon), castShadow = grips.weaponId.isEmpty()))
        .addComponent(grips)
        .also { it.isVisible = false }

    private fun copy(name: String, models: File): AssetId {
        val source = checkNotNull(javaClass.getResourceAsStream("$RESOURCES/$name")) { "Missing $RESOURCES/$name" }
        val file = File(models, name)
        source.use { input -> file.outputStream().use(input::copyTo) }
        AssetMeta.read(file)?.let { return it.guid }
        val id = AssetId.generate()
        AssetMeta.write(file, AssetMeta(guid = id, importer = AssetMeta.importerFor(file)))
        return id
    }

    private fun entry(credit: Credit, ids: List<AssetId>) = credit.work.copy(
        assetIds = ids.map { it.value },
        folders = credit.files.map { "Assets/${AssetFolder.MODELS.dirName}/$it" },
    )
}
