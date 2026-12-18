package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.animation.AnimatorControllerCatalog
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.components.IkSetupStarters.Starter
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBody
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/** The guided setup cards of IkSetup, Ragdoll and Animator : when each shows, what its buttons add. */
class GuidedSetupCardsTest {
    private val asserts = mutableListOf<String>()
    private val requested = mutableSetOf<String>()
    private val strings = keyStrings(requested, known = false)
    private val engine = mockk<Engine>(relaxed = true) {
        every { stringManager } returns strings
        every { eventSystem } returns EventSystem()
        every { logger } returns LoggerService().apply { consoleSink = { _, _ -> } }
    }

    @AfterEach
    fun teardown() {
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        MImGui.strings = null
    }

    /** A humanoid with a skeleton; [more] adds its other components (by their own type, so none replaces another). */
    private fun character(more: GameObject.() -> Unit) =
        GameObject("Hero").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .apply(more)

    @Test
    fun TheStarters_AddFeetLookAndHands_OnHumanoidSlots() {
        val feet = IkSetupStarters.chains(Starter.FEET)
        assertEquals(listOf("Left foot", "Right foot"), feet.map { it.name })
        assertTrue(feet.all { it.kind == IkChainKind.LIMB && it.target.isNotBlank() })
        assertEquals(setOf(HumanoidBone.LEFT_FOOT, HumanoidBone.RIGHT_FOOT), feet.map { it.slots.last() }.toSet())

        val look = IkSetupStarters.chains(Starter.LOOK).single()
        assertEquals(IkChainKind.LOOK, look.kind)
        assertEquals("Look target", look.target)

        val hands = IkSetupStarters.chains(Starter.HANDS)
        assertEquals(setOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND), hands.map { it.slots.last() }.toSet())
        assertEquals(listOf("Left hand target", "Right hand target"), hands.map { it.target })
        assertEquals(listOf("left hand", "right hand"), hands.map { it.goal }, "gameplay (traversal) still drives them")
    }

    @Test
    fun AStarter_AddsOnlyTheChainsNotThereYet() {
        val feet = IkSetupStarters.added(emptyList(), Starter.FEET)
        assertEquals(2, feet.size)
        assertEquals(feet, IkSetupStarters.added(feet, Starter.FEET), "a second click adds nothing")
        assertFalse(IkSetupStarters.canAdd(feet, Starter.FEET))
        val all = Starter.entries.fold(emptyList<IkChainDef>(), IkSetupStarters::added)
        assertEquals(listOf("Left foot", "Right foot", "Look", "Left hand", "Right hand"), all.map { it.name })
        assertTrue(Starter.entries.none { IkSetupStarters.canAdd(all, it) })
    }

    @Test
    fun FeetAndLook_MakeTheHumanoidWalkerPreset() {
        val chains = IkSetupStarters.added(IkSetupStarters.added(emptyList(), Starter.FEET), Starter.LOOK)
        assertEquals(IkPreset.HUMANOID_WALKER.chains, chains)
    }

    @Test
    fun TheIkCard_ShowsOnlyForASetupWithNoChains() {
        assertTrue(IkSetupStarters.needsSetup(IkSetup()))
        assertFalse(IkSetupStarters.needsSetup(IkSetup(IkPreset.SKATER.chains.toMutableList())))
    }

    @Test
    fun TheIkSummary_CountsAndNamesTheChains() {
        val sm = mockk<StringManager> {
            every { getString("ik.setup.card.summary", *anyVararg()) } answers {
                @Suppress("UNCHECKED_CAST")
                (args[1] as Array<Any?>).joinToString("|")
            }
        }
        assertEquals("3|Left foot, Right foot, Look", IkSetupStarters.summary(sm, IkPreset.HUMANOID_WALKER.chains))
    }

    @Test
    fun TheRagdollCard_ShowsWhileTheRagdollIsAutomatic() {
        assertTrue(RagdollProfileEdits.needsSetup(RagdollComponent()))
        val tuned = RagdollProfile(arrayListOf(RagdollBody("Hips")))
        assertFalse(RagdollProfileEdits.needsSetup(RagdollComponent(profile = tuned)))
        assertFalse(RagdollProfileEdits.needsSetup(RagdollComponent(profileRef = "Data/hero.ragdoll.json")))
    }

    @Test
    fun TheRagdollRows_AreItsSavedTuningFields() {
        val declared = RagdollComponent::class.java.declaredFields.map { it.name }
        assertTrue(declared.containsAll(RagdollProfileEdits.TUNING_FIELDS), "$declared")
        assertFalse("state" in RagdollProfileEdits.TUNING_FIELDS, "runtime state is not a tuning row")
    }

    @Test
    fun TheAnimatorCard_ShowsWithNoControllerAndNoClip_AndOffersTheBundledControllers() {
        assertTrue(AnimatorSetup.needsSetup(Animator()))
        assertFalse(AnimatorSetup.needsSetup(Animator().apply { controllerPath = AnimatorControllerCatalog.HUMANOID }))
        assertEquals(AnimatorControllerCatalog.BUNDLED.toSet(), AnimatorSetup.controllers.map { it.second }.toSet())
        assertEquals(AnimatorControllerCatalog.HUMANOID, AnimatorSetup.controllers.first().second, "humanoid first")
    }

    @Test
    fun TheThreeCards_DrawWithBalancedStacks_AndEveryKeyIsTranslated() {
        MImGui.strings = strings
        val ik = IkSetup().also { character { addComponent(Animator()); addComponent(it) } }
        val ragdoll = RagdollComponent().also { character { addComponent(it) } }
        val animator = Animator().also { a ->
            character { addComponent(RenderComponent(model = mockk(relaxed = true))); addComponent(a) }
        }
        for (width in listOf(460f, 220f)) {
            ImGuiTestHarness.use(themes = false, asserts = asserts) {
                repeat(2) {
                    ImGuiTestHarness.windowFrame("Properties##cards", 0f, 0f, width, 900f) {
                        ik.imgui(engine)
                        ragdoll.imgui(engine)
                        animator.imgui(engine)
                    }
                }
            }
        }
        assertTrue(asserts.isEmpty(), "$asserts")
        val runtimeRows = requested.filter { it.startsWith("component.RagdollComponent.state") }
        assertEquals(emptyList<String>(), runtimeRows, "no runtime rows")
        val cards = listOf("ik.setup.card", "ragdoll.setup.card", "animator.setup.card").flatMap {
            SetupCard.Keys(it).let { k -> listOf(k.title, k.what, k.hint) }
        }
        val buttons = Starter.entries.map(IkSetupStarters::key) + AnimatorSetup.controllers.map { it.first } +
            AnimatorSetup.OWN_KEY + "component.RagdollComponent.fromSkeleton"
        val drawn = cards + buttons + SetupCard.DOCS_KEY + SetupCard.ADVANCED_KEY
        assertEquals(emptyList<String>(), drawn.filter { it !in requested })

        val tables = listOf("", "_fr").associateWith { lang ->
            Properties().also { table ->
                File("src/main/resources/editor/strings")
                    .listFiles { f -> f.name.endsWith("$lang.properties") && isLocale(f.name) == lang.isNotEmpty() }!!
                    .forEach { f -> f.reader(Charsets.UTF_8).use(table::load) }
            }
        }
        val ours = cards + buttons.flatMap { listOf(it, "$it.tooltip") } +
            SetupCard.DOCS_KEY + "${SetupCard.DOCS_KEY}.tooltip" +
            SetupCard.ADVANCED_KEY + "ik.setup.card.summary" + "ik.setup.card.add" + "vehicle.setup.card.what"
        tables.forEach { (lang, table) ->
            assertEquals(emptyList<String>(), ours.filter { !table.containsKey(it) }, "missing in '$lang'")
        }
    }

    private companion object {
        val LOCALE = Regex("_[a-z]{2}\\.properties$")

        fun isLocale(name: String) = LOCALE.containsMatchIn(name)
    }
}
