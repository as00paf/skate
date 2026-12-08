package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Properties

class IkSetupInspectorTest {
    private fun table(file: String) = Properties().also { p ->
        listOf(file, file.replace("animation", "components")).forEach { f ->
            Files.newBufferedReader(Paths.get("src/main/resources/editor/strings/$f")).use(p::load)
        }
    }

    @Test
    fun IkSetupInspector_NewChainsGetUniqueNamesAndALeftLegSetup() {
        val first = IkChainEditing.newChain(emptyList(), "Chain")
        val second = IkChainEditing.newChain(listOf(first), "Chain")
        assertEquals("Chain", first.name)
        assertEquals("Chain 2", second.name)
        assertEquals(listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT), first.slots)
    }

    @Test
    fun IkSetupInspector_KindChangeResizesSlotsAndOverrides() {
        val limb = IkChainDef("Leg", slots = listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT), boneNames = listOf("a", "b", "c"))
        val look = IkChainEditing.withKind(limb, IkChainKind.LOOK)
        assertEquals(IkChainKind.LOOK, look.kind)
        assertEquals(listOf(HumanoidBone.LEFT_UPPER_LEG), look.slots)
        assertEquals(listOf("a"), look.boneNames)

        val back = IkChainEditing.withKind(look, IkChainKind.LIMB)
        assertEquals(3, back.slots.size)
        assertEquals(HumanoidBone.LEFT_UPPER_LEG, back.slots[0])
        assertEquals(listOf("a", "", ""), back.boneNames)
    }

    /** ANI-46: HIPS shows one bone (the hips by default), CHAIN its start and end (spine to neck by default). */
    @Test
    fun IkSetupInspector_HipsAndChainKinds_GetTheirBones() {
        val look = IkChainDef("Look", IkChainKind.LOOK, listOf(HumanoidBone.HEAD))
        assertEquals(1, IkChainEditing.boneCount(IkChainKind.HIPS))
        assertEquals(2, IkChainEditing.boneCount(IkChainKind.CHAIN))
        val chain = IkChainEditing.withKind(look, IkChainKind.CHAIN)
        assertEquals(listOf(HumanoidBone.HEAD, HumanoidBone.NECK), chain.slots, "keeps what fits, the default fills the rest")
        val hips = IkChainEditing.withKind(IkChainDef("H", IkChainKind.CHAIN, emptyList()), IkChainKind.HIPS)
        assertEquals(listOf(HumanoidBone.HIPS), hips.slots)
        assertEquals("component.IkChainDef.bone.chain.1", IkChainEditing.boneRoleKey(IkChainKind.CHAIN, 1))
        assertEquals(2f, IkChainEditing.range("maxReach").clamp(9f))
        assertEquals(180f, IkChainEditing.range("maxBendDegrees").clamp(400f))
    }

    @Test
    fun IkSetupInspector_BoneOverridesPadToTheKindAndClearBackToSlots() {
        val chain = IkChainDef("Leg", slots = listOf(HumanoidBone.LEFT_UPPER_LEG, HumanoidBone.LEFT_LOWER_LEG, HumanoidBone.LEFT_FOOT))
        val named = IkChainEditing.withBoneName(chain, 1, "knee")
        assertEquals(listOf("", "knee", ""), named.boneNames)
        assertEquals(emptyList<String>(), IkChainEditing.withBoneName(named, 1, "").boneNames)
        assertEquals(chain, IkChainEditing.withBoneName(chain, 3, "x"))
        assertEquals(HumanoidBone.RIGHT_FOOT, IkChainEditing.withSlot(chain, 2, HumanoidBone.RIGHT_FOOT).slots[2])
    }

    @Test
    fun IkSetupInspector_RenameRefusesBlankAndDuplicateNames() {
        val chains = listOf(IkChainDef("A"), IkChainDef("B"))
        assertEquals("C", IkChainEditing.rename(chains, 0, " C ")?.name)
        assertNull(IkChainEditing.rename(chains, 0, "B"))
        assertNull(IkChainEditing.rename(chains, 0, "  "))
        assertNotNull(IkChainEditing.rename(chains, 0, "A"))
    }

    @Test
    fun IkSetupInspector_NumbersAreBoundedByTheirRange() {
        val weight = IkChainEditing.range("weight")
        assertEquals(0f, weight.clamp(-1f))
        assertEquals(1f, weight.clamp(3f))
        assertEquals(0f, IkChainEditing.range("rampSeconds").clamp(-2f))
        assertEquals(180f, IkChainEditing.range("maxAngleDegrees").clamp(400f))
        assertTrue(IkChainEditing.range("rampSeconds").bounded)
    }

    @Test
    fun IkSetupInspector_EveryChainFieldAndEnumIsLabelledAndTooltippedInEnglishAndFrench() {
        val fields = listOf("name", "kind", "slots", "boneNames", "target", "pole", "goal", "weight", "rampSeconds", "alignRotation", "maxAngleDegrees", "axis", "maxReach", "maxBendDegrees", "enabled")
        for (file in listOf("animation.properties", "animation_fr.properties")) {
            val keys = table(file)
            for (f in fields) {
                assertTrue(keys.containsKey("component.IkChainDef.$f"), "$file: label $f")
                assertTrue(keys.containsKey("component.IkChainDef.$f.tooltip"), "$file: tooltip $f")
            }
            for (b in HumanoidBone.entries) assertTrue(keys.containsKey("enum.HumanoidBone.${b.name}"), "$file: ${b.name}")
            for (k in IkChainKind.entries) assertTrue(keys.containsKey("enum.IkChainKind.${k.name}"), "$file: ${k.name}")
        }
        val declared = IkChainDef::class.java.declaredFields.map { it.name }.filter { it != "Companion" && !it.startsWith("$") }
        assertTrue(declared.all { it in fields }, "a chain field is missing from the inspector: ${declared - fields.toSet()}")
    }

    @Test
    fun IkSetupInspector_PresetsPreviewAndCreateTargetAreTranslated() {
        val keys = listOf(
            "component.IkSetup.preset", "component.IkSetup.preset.tooltip", "component.IkSetup.preset.custom",
            "enum.IkPreset.HUMANOID_WALKER", "enum.IkPreset.SKATER", "enum.IkPreset.PARKOUR",
            "component.IkSetup.preview", "component.IkSetup.preview.tooltip",
            "component.IkSetup.createTarget", "component.IkSetup.createTarget.tooltip",
            "command.CreateIkTargetCommand", "command.ToggleIkDebugCommand",
        )
        val en = table("animation.properties")
        val fr = table("animation_fr.properties")
        for (k in keys) {
            assertTrue(en.containsKey(k), "EN $k")
            assertTrue(fr.containsKey(k), "FR $k")
            assertTrue(en.getProperty(k) != fr.getProperty(k), "FR $k is translated")
        }
    }

    @Test
    fun IkSetupInspector_APresetChoiceIsOneUndoableEdit() {
        val setup = IkSetup(mutableListOf(IkChainDef("Mine")))
        val tracker = InspectorEditTracker { 0L }
        tracker.track(setup) { setup.chains.clear(); setup.chains += IkPreset.SKATER.chains }
        val edit = tracker.settle(anyItemActive = false).single()
        val command = EditComponentFieldsCommand(edit.component, edit.changes)
        command.undo()
        assertEquals(listOf(IkChainDef("Mine")), setup.chains)
        command.execute()
        assertEquals(IkPreset.SKATER.chains, setup.chains)
    }
}
