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
    private const val RIFLE = "Rifle.glb"

    private class Credit(val file: String, val slug: String, val title: String)

    private val CREDITS = listOf(
        Credit(PISTOL, "service_pistol", "Service Pistol"),
        Credit(RIFLE, "bolt_action_rifle_7_62", "Bolt Action Rifle 7.62"),
    )

    private val FILES: Map<String, String> = mapOf(
        WeaponSamples.PISTOL to PISTOL,
        WeaponSamples.RIFLE to RIFLE,
        WeaponSamples.SNIPER to RIFLE,
        WeaponSamples.SHOTGUN to "Shotgun.obj",
        WeaponSamples.LAUNCHER to "Launcher.obj",
        WeaponSamples.SMG to "Smg.obj",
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
            ledger.upsert(entry(credit, copy(credit.file, models)))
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

    private fun entry(credit: Credit, id: AssetId) = LedgerEntry(
        assetIds = listOf(id.value),
        provider = "polyhaven",
        sourceId = credit.slug,
        variant = "gltf-1k",
        title = credit.title,
        sourceUrl = "https://polyhaven.com/a/${credit.slug}",
        authors = listOf(LedgerAuthor("Mateusz Sadek")),
        license = LedgerLicense("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
        modifications = listOf("One gun kept from the set, merged into one mesh, textures reduced to 512 px"),
        retrievedAt = "2026-12-23T00:00:00Z",
        folders = listOf("Assets/${AssetFolder.MODELS.dirName}/${credit.file}"),
    )
}
