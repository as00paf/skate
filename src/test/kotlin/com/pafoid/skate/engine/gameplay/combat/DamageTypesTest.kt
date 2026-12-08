package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.physics3d.destruction.DAMAGE_TYPE_IMPACT
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** GPL-45: the damage types a project declares in `*.damage.json`, after the engine's own. */
class DamageTypesTest {

    @Test
    fun `the built-in types are the ones the engine sends`() {
        assertEquals(listOf("physical", "impact"), DamageTypes.BUILT_IN.map { it.id })
        assertEquals(DAMAGE_TYPE_IMPACT, DamageTypes.IMPACT)
        assertEquals(com.pafoid.skate.engine.events.HitEvent(null, com.pafoid.skate.engine.ecs.GameObject("t"), 1f).type, DamageTypes.PHYSICAL)
        assertEquals(listOf("physical", "impact"), DamageTypes.ids(null), "no project: the built-in types")
    }

    @Test
    fun `the project's files add their types once, in path order, skipping unreadable files`(@TempDir root: File) {
        val data = File(root, "Assets/Data").apply { mkdirs() }
        File(data, "b.damage.json").writeText(DamageTypeSet(listOf(DamageTypeDef("cold"), DamageTypeDef("fire"))).toJson())
        File(data, "a.damage.json").writeText(DamageTypeSet(listOf(DamageTypeDef("fire", "damage.fire"), DamageTypeDef("physical"))).toJson())
        File(data, "broken.damage.json").writeText("{ nope")
        File(data, "notes.json").writeText(DamageTypeSet(listOf(DamageTypeDef("ignored"))).toJson())
        File(data, "sub").mkdirs()
        File(data, "sub/c.damage.json").writeText(DamageTypeSet(listOf(DamageTypeDef("poison"))).toJson())

        assertEquals(listOf("physical", "impact", "fire", "cold", "poison"), DamageTypes.ids(root))
        assertEquals("damage.fire", DamageTypes.all(root).single { it.id == "fire" }.nameKey, "the first file's definition")
        assertEquals(4, DamageTypes.projectFiles(root).size)
    }

    @Test
    fun `a set adds free ids, edits and removes types, and reports what stops a save`() {
        var set = DamageTypeSet().added().added()
        assertEquals(listOf("damage", "damage2"), set.ids)
        assertEquals("damage2", DamageTypeSet(listOf(DamageTypeDef("damage"))).added().ids.last())
        set = set.replaced(0, DamageTypeDef("fire", "damage.fire")).removed(1)
        assertEquals(listOf(DamageTypeDef("fire", "damage.fire")), set.types)
        assertEquals(set, set.removed(5), "an index out of range changes nothing")
        assertTrue(set.problems().isEmpty())

        val bad = DamageTypeSet(listOf(DamageTypeDef(""), DamageTypeDef("ice cold"), DamageTypeDef("fire"), DamageTypeDef("fire")))
        assertEquals(
            listOf(DamageTypeSet.Problem.BLANK_ID to 0, DamageTypeSet.Problem.SPACE_IN_ID to 1, DamageTypeSet.Problem.DUPLICATE_ID to 3),
            bad.problems(),
        )
        assertEquals(set, DamageTypeSet.fromJson(set.toJson()))
        assertTrue(DamageTypeSet.handles(File("Elements.Damage.JSON")))
        assertFalse(DamageTypeSet.handles(File("damage.json")))
    }
}
