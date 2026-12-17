package com.pafoid.skate.engine.gameplay.skate

import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** Skate is a documented engine feature: `docs/skating.md` names every part a user can meet. */
class SkatingDocTest {

    private val root = File(System.getProperty("user.dir"))
    private val doc by lazy { File(root, "docs/skating.md").readText() }

    private val featureSource by lazy { File(root, "$ENGINE/gameplay/skate/player/SkateFeature.kt").readText() }

    @Test
    fun Doc_NamesEverySkateComponent() {
        val components = ComponentType.entries.filter { it.name.startsWith("SKATE") }
            .map { it.instantiate()!!.javaClass.simpleName }
        assertEquals(3, components.size, "found $components")
        val missing = components.filter { "`$it`" !in doc }
        assertTrue(missing.isEmpty(), "docs/skating.md does not name the skate components $missing")
    }

    @Test
    fun Doc_NamesEverySystemTheFeatureInstalls() {
        val systems = SYSTEM.findAll(featureSource).map { it.groupValues[1] }.toSortedSet()
        assertTrue("SkateStateSystem" in systems && systems.size >= 8, "the source scan found $systems")
        val missing = systems.filter { "`$it`" !in doc }
        assertTrue(missing.isEmpty(), "docs/skating.md does not name the installed systems $missing")
    }

    @Test
    fun Doc_NamesTheSkateGameOptions() {
        val missing = listOf(SkateControls.OPTION_ID, SkateControls.DEVICE_OPTION_ID).filter { "`$it`" !in doc }
        assertTrue(missing.isEmpty(), "docs/skating.md does not name the options $missing")
    }

    @Test
    fun Doc_LinksResolve() {
        val missing = LINK.findAll(doc).map { it.groupValues[1] }.filterNot { File(root, "docs/$it").isFile }.toList()
        assertTrue(missing.isEmpty(), "docs/skating.md links to missing pages $missing")
    }

    private companion object {
        const val ENGINE = "engine-runtime/src/main/kotlin/com/pafoid/skate/engine"

        /** `addSystem(SkateStateSystem(...))` or `addSystem(states)` after `val states = SkateStateSystem(`. */
        val SYSTEM = Regex("""\b([A-Z]\w*System)\(""")
        val LINK = Regex("""\]\(([\w-]+\.md)\)""")
    }
}
