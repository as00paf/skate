package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.GameIdKind
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.operations.changed
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.assets.serialization.engineJson
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.gameplay.weapons.WeaponSlot
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.WeaponSamples
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.buildJsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

@OptIn(ExperimentalSerializationApi::class)
class WeaponRowsTest {
    private val rows = WeaponRows.sections.flatMap { it.rows }

    private fun shownFor(w: WeaponDefinition) = WeaponRows.sections.flatMap { it.rowsFor(w) }.map { it.path }.toSet()

    private fun sample(id: String) = WeaponSamples.weaponSet().weapons.single { it.id == id }

    private fun leaves(type: SerialDescriptor, prefix: String = ""): List<String> =
        (0 until type.elementsCount).flatMap { i ->
            val path = prefix + type.getElementName(i)
            val field = type.getElementDescriptor(i)
            if (field.kind == StructureKind.CLASS) leaves(field, "$path.") else listOf(path)
        }

    @Test
    fun Rows_CoverEveryFieldOfADefinition() {
        val paths = rows.map { it.path }
        val weapon = WeaponSet.serializer().descriptor.getElementDescriptor(0).getElementDescriptor(0)
        val missing = leaves(weapon).filter { field ->
            field !in WITHOUT_READER && paths.none { it == field || it.startsWith("$field.") }
        }
        assertEquals(emptyList<String>(), missing, "Weapon fields with no row in WeaponRows")
        assertEquals(paths.distinct(), paths)
    }

    @Test
    fun EveryRow_SurvivesEditSaveLoadAndUndo(@TempDir dir: File) {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = File(ProjectCreator(Serializer()).create("Rows", dir, settings, prefabs).getOrThrow().projectPath)
        val session = headlessEditorSession(project.parentFile)
        try {
            val base = sample(WeaponSamples.SMOKE)
            define(session, base)
            val known = GameDataIds(session).of(GameIdKind.PREFAB)
            for (row in rows) {
                val expected = edited(row, base, sample(WeaponSamples.FRAG).ammoType, known)
                assertNotEquals(base, expected, row.path)
                define(session, expected)
                val file = WeaponOps.weaponsFile(session)
                assertEquals(expected, WeaponSet.decode(file.readText()).weapons.single(), row.path)
                assertEquals(expected, session.engine.weapons.all.single(), row.path)
                assertTrue(session.undo(), row.path)
                assertEquals(base, WeaponSet.decode(file.readText()).weapons.single(), row.path)
            }
        } finally {
            session.close()
        }
    }

    private fun define(session: EditorSession, w: WeaponDefinition) {
        val set = engineJson.encodeToJsonElement(WeaponSet.serializer(), WeaponSet(listOf(w)))
        val result = WeaponOps.define.invoke(session, buildJsonObject { put("set", set) })
        assertTrue(result.changed, result.toString())
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> edited(
        row: WeaponRow<T>,
        w: WeaponDefinition,
        ammo: String,
        prefabs: Set<String>,
    ): WeaponDefinition {
        val value: Any = when (val old = row.get(w) as Any) {
            is String -> when {
                row.path == "ammoType" -> ammo
                row.path.endsWith("prefab", ignoreCase = true) -> prefabs.first { it != old }
                else -> "$old.changed"
            }
            is Float -> old + 0.25f
            is Int -> old + 1
            is Boolean -> !old
            is Enum<*> -> old.declaringJavaClass.enumConstants.let { it[(old.ordinal + 1) % it.size] }
            else -> error("${row.path} has an unknown type")
        }
        val changed = row.set(w, value as T)
        assertEquals(value, row.get(changed), row.path)
        return changed
    }

    @Test
    fun Pistol_ShowsNoProjectileFields() {
        val shown = shownFor(sample(WeaponSamples.PISTOL))
        assertEquals(emptyList<String>(), shown.filter { it.startsWith("projectile.") })
        assertTrue("sounds.explosion" !in shown && "muzzleOffset" !in shown)
        assertTrue(shown.containsAll(listOf("weaponClass", "recoil", "aim.zoom", "aim.moveScale", "range")))
    }

    @Test
    fun Throwables_ShowOnlyWhatTheyUse() {
        val smoke = shownFor(sample(WeaponSamples.SMOKE))
        assertTrue(smoke.containsAll(listOf("projectile.bounciness", "projectile.area.blocksSight", "aim.zoom")))
        assertTrue(listOf("projectile.flash.seconds", "projectile.splashDamage", "range").none { it in smoke })
        val c4 = shownFor(sample(WeaponSamples.C4))
        assertTrue("projectile.splashDamage" in c4 && "sounds.explosion" in c4)
        assertTrue(listOf("projectile.bounciness", "aim.zoom", "projectile.area.seconds").none { it in c4 })
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> set(path: String, w: WeaponDefinition, value: T): WeaponDefinition =
        (rows.single { it.path == path } as WeaponRow<T>).set(w, value)

    @Test
    fun BouncingWithNothingToSetItOff_GetsAFuse() {
        val shell = WeaponDefinition("shell", kind = WeaponKind.PROJECTILE, projectile = ProjectileDefinition())
        val bouncing = set("projectile.contact", shell, ProjectileContact.BOUNCE)
        assertEquals(WeaponRows.DEFAULT_FUSE, bouncing.projectile.fuseSeconds)
        assertEquals(emptyList<String>(), WeaponSet(listOf(bouncing)).validate())

        val c4 = sample(WeaponSamples.C4)
        assertEquals(WeaponRows.DEFAULT_FUSE, set("projectile.remote", c4, false).projectile.fuseSeconds)
        assertEquals(0f, set("projectile.contact", c4, ProjectileContact.BOUNCE).projectile.fuseSeconds)
    }

    @Test
    fun Strings_AreInEnglishAndFrench() {
        val fields = rows.flatMap { listOf("weapons.field.${it.path}", "weapons.field.${it.path}.tooltip") }
        val choices = rows.flatMap { row ->
            val value = row.get(WeaponDefinition("w")) as? Enum<*>
            value?.declaringJavaClass?.enumConstants.orEmpty().map { "weapons.${row.path}.${it.name}" }
        }
        val keys = fields + choices + WeaponRows.sections.mapNotNull { it.titleKey } +
            WeaponSlot.entries.map { "weapons.slot.${it.name}" } + "weapons.slot" + "weapons.slot.tooltip"
        for (file in listOf("core", "core_fr")) {
            val strings = Properties().apply {
                WeaponRowsTest::class.java.getResourceAsStream("/editor/strings/$file.properties").use { load(it) }
            }
            assertEquals(emptyList<String>(), keys.filter { strings.getProperty(it).isNullOrBlank() }, file)
        }
    }

    private companion object {
        val WITHOUT_READER = setOf("effects", "id")
    }
}
