package com.pafoid.skate.engine.modules

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.items.ItemSets
import com.pafoid.skate.engine.net.PredictionModel
import com.pafoid.skate.engine.net.PredictionModels
import com.pafoid.skate.engine.net.PredictionStep
import com.pafoid.skate.engine.ui.GameOption
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@Serializable
class HookLedgerProbe(var speed: Float = 1f) : Component()

class HookLedgerTest {

    private class ProbeSystem : System()
    private class OtherSystem : System()
    private class Ping(val n: Int) : Event("ping")

    private object ProbeModel : PredictionModel {
        override val step: PredictionStep get() = throw UnsupportedOperationException()
        override fun demoInput(view: GameObject, tick: Int) = ByteArray(0)
    }

    private val events = EventSystem()
    private val systems = SystemManager()
    private val options = GameOptions()
    private val targets = HookLedger.EngineTargets(systems, events, options)
    private val handlerErrors = mutableListOf<Pair<String, Throwable>>()
    private val ledger = HookLedger { owner, e -> handlerErrors += owner to e }

    private fun option(id: String) = GameOption(id, listOf("a", "b"), "a", { it }, {})

    @AfterEach
    fun cleanUp() {
        ledger.owners.forEach { ledger.release(it) }
        ComponentRegistry.unregister(HookLedgerProbe::class)
        listOf("test.preset", "test.engine").forEach(ActionPresets::unregister)
        ItemSets.unregister("test.items")
        PredictionModels.unregister("test.model")
    }

    private fun registerAll(hooks: GameHooks) {
        hooks.component { HookLedgerProbe() }
        hooks.actionPreset("test.preset") {}
        hooks.itemSet("test.items", listOf("Items/a.item"))
        hooks.predictionModel("test.model", ProbeModel)
    }

    @Test
    fun register_reachesEveryRegistryUnderItsOwner() {
        val received = mutableListOf<Int>()
        val result = ledger.record("Code/Game.kt", targets) { hooks ->
            registerAll(hooks)
            hooks.system(ProbeSystem())
            hooks.option(option("test.option"))
            hooks.on<Ping> { received += it.n }
        }

        assertTrue(result.isSuccess, "$result")
        assertTrue(ComponentRegistry.isRegistered(HookLedgerProbe::class))
        assertTrue("test.preset" in ActionPresets.ids)
        assertTrue("test.items" in ItemSets.ids)
        assertEquals(ProbeModel, PredictionModels["test.model"])
        assertTrue(systems.systems.any { it is ProbeSystem })
        assertTrue("test.option" in options)
        events.publish(Ping(7))
        assertEquals(listOf(7), received)
        assertEquals(setOf("Code/Game.kt"), ledger.owners)
        assertEquals(7, ledger.entries("Code/Game.kt").size)
    }

    @Test
    fun release_undoesEverything_andLeavesOtherOwners() {
        val received = mutableListOf<String>()
        ledger.record("a", targets) { hooks ->
            registerAll(hooks)
            hooks.system(ProbeSystem())
            hooks.option(option("test.option"))
            hooks.on<Ping> { received += "a" }
        }
        ledger.record("b", targets) { hooks -> hooks.on<Ping> { received += "b" } }

        assertEquals(7, ledger.release("a"))

        assertFalse(ComponentRegistry.isRegistered(HookLedgerProbe::class))
        assertFalse("test.preset" in ActionPresets.ids)
        assertFalse("test.items" in ItemSets.ids)
        assertNull(PredictionModels["test.model"])
        assertTrue(systems.systems.none { it is ProbeSystem })
        assertFalse("test.option" in options)
        events.publish(Ping(1))
        assertEquals(listOf("b"), received, "only a's handler is gone")
        assertEquals(setOf("b"), ledger.owners)
        assertEquals(0, ledger.release("a"), "releasing twice is harmless")
    }

    @Test
    fun releaseAndRollback_undoNewestFirst() {
        val undone = mutableListOf<String>()
        ledger.record("m") { ledger.track("x", "1") { undone += "1" }; ledger.track("x", "2") { undone += "2" } }
        ledger.record("other") { ledger.track("x", "o") { undone += "o" } }
        ledger.record("m") { ledger.track("x", "3") { undone += "3" } }

        ledger.release("m")
        assertEquals(listOf("3", "2", "1"), undone)

        undone.clear()
        ledger.record("m") {
            ledger.track("x", "4") { undone += "4" }
            ledger.track("x", "5") { error("undo failed") }
            ledger.track("x", "6") { undone += "6" }
            throw IllegalStateException("fail")
        }
        assertEquals(listOf("6", "4"), undone, "a failing undo does not stop the rest")
        assertEquals(setOf("other"), ledger.owners)
    }

    @Test
    fun duplicateFromAnotherOwner_isRefusedNamingBothOwners() {
        ledger.record("Code/Game.kt", targets) { it.actionPreset("test.preset") {}; it.system(ProbeSystem()) }

        val preset = ledger.record("Code/rules.kts", targets) { it.actionPreset("test.preset") {} }
        val conflict = assertInstanceOf(HookConflictException::class.java, preset.exceptionOrNull())
        assertEquals("Code/rules.kts", conflict.owner)
        assertEquals("Code/Game.kt", conflict.holder)
        val message = conflict.message.orFail()
        assertTrue(message.contains("'Code/rules.kts'") && message.contains("'Code/Game.kt'"), message)

        val system = ledger.record("Code/rules.kts", targets) { it.system(ProbeSystem()) }
        assertEquals("Code/Game.kt", (system.exceptionOrNull() as HookConflictException).holder)
        assertEquals(1, systems.systems.count { it is ProbeSystem }, "the first system stays, nothing replaced")
        assertTrue(ledger.entries("Code/rules.kts").isEmpty())
    }

    @Test
    fun duplicateOfAnEngineRegistration_namesTheEngine() {
        ActionPresets.register("test.engine") {}
        systems.addSystem(OtherSystem())
        options.register(option("test.option"))

        listOf<(HookLedger) -> Unit>(
            { it.actionPreset("test.engine") {} },
            { it.system(OtherSystem()) },
            { it.option(option("test.option")) },
        ).forEach { block ->
            val e = ledger.record("Code/Game.kt", targets, block).exceptionOrNull() as HookConflictException
            assertEquals(HookConflictException.ENGINE, e.holder)
            assertTrue(e.message.orFail().endsWith("by the engine"), e.message)
        }
        assertTrue("test.engine" in ActionPresets.ids, "the engine's preset is not released by the refused owner")
    }

    @Test
    fun failingOwner_rollsBackOnlyThatCallsRegistrations() {
        ledger.record("m") { it.itemSet("test.items", listOf("x")) }

        val boom = IllegalArgumentException("boom")
        val result = ledger.record("m", targets) { hooks ->
            hooks.component { HookLedgerProbe() }
            hooks.predictionModel("test.model", ProbeModel)
            hooks.system(ProbeSystem())
            throw boom
        }

        assertEquals(boom, result.exceptionOrNull())
        assertFalse(ComponentRegistry.isRegistered(HookLedgerProbe::class))
        assertNull(PredictionModels["test.model"])
        assertTrue(systems.systems.none { it is ProbeSystem })
        assertTrue("test.items" in ItemSets.ids, "the earlier register call is kept")
        assertEquals(listOf("item set:test.items"), ledger.entries("m"))
    }

    @Test
    fun aModuleThatThrowsInRegister_isRolledBack() {
        val module = object : GameModule {
            override fun register(hooks: GameHooks) {
                hooks.actionPreset("test.preset") {}
                error("bad module")
            }
        }
        val result = ledger.register("Code/Game.kt", module)
        assertEquals("bad module", result.exceptionOrNull()?.message)
        assertFalse("test.preset" in ActionPresets.ids)
        assertTrue(ledger.owners.isEmpty())
    }

    @Test
    fun engineHooksOutsideInstall_fail_andHooksOutsideRecord_throw() {
        val result = ledger.record("m") { it.system(ProbeSystem()) }
        assertInstanceOf(IllegalStateException::class.java, result.exceptionOrNull())
        assertTrue(runCatching { ledger.itemSet("test.items", emptyList()) }.isFailure)
        assertFalse("test.items" in ItemSets.ids)
    }

    @Test
    fun throwingHandler_isReportedUnderItsOwner_andOthersStillRun() {
        val received = mutableListOf<Int>()
        ledger.record("bad", targets) { hooks -> hooks.on<Ping> { throw StackOverflowError("deep") } }
        ledger.record("good", targets) { hooks -> hooks.on<Ping> { received += it.n } }

        events.publish(Ping(3))

        assertEquals(listOf(3), received)
        assertEquals("bad", handlerErrors.single().first)
    }

    @Test
    fun releasedRegistration_canBeRegisteredByAnotherOwner() {
        ledger.record("a") { it.predictionModel("test.model", ProbeModel) }
        ledger.release("a")
        assertTrue(ledger.record("b") { it.predictionModel("test.model", ProbeModel) }.isSuccess)
        assertEquals(listOf("prediction model:test.model"), ledger.entries("b"))
    }
}
