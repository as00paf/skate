package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.ReplayRig
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShowcaseReplayTest {
    private val rig = ReplayRig(LuaScriptHost(), ShowcaseReplay.SCRIPT, script())
        .apply { scene.addChild(ShowcaseReplay.panel()) }

    private val status get() = named(ShowcaseReplay.STATUS).requireComponent<UITextComponent>()
    private val key get() = status.key.removePrefix("showcase.replay.")
    private val cancelShown get() = named(ShowcaseReplay.CANCEL).requireComponent<UIElementComponent>().visible

    private fun named(name: String) = rig.scene.getAllChildren().first { it.name == name }

    private fun click(button: String) = rig.click(named(button))

    @AfterEach
    fun close() {
        rig.close()
        assertEquals(emptyList(), rig.errors)
    }

    @Test
    fun ReplayStation_SavesTheLastFiveSeconds_ShowingTheProgress() {
        rig.run(SECOND * 8)
        assertEquals("ready", key)
        assertFalse(cancelShown)

        click(ShowcaseReplay.SAVE)
        rig.run(2)
        assertTrue(cancelShown)
        assertEquals("progress", key)
        assertTrue(status.args[1].startsWith("@showcase.replay."), "${status.args}")
        val clip = requireNotNull(rig.scene.replay) { "not in replay mode" }
        assertEquals(5.0, clip.outMark - clip.inMark, 0.05)

        rig.run(SECOND)
        assertEquals("saved" to rig.videos, key to status.args)
        assertEquals(1, rig.videos.size)
        assertFalse(cancelShown)
        assertNull(rig.scene.replay, "the game goes on")
    }

    @Test
    fun ReplayStation_CancelLeavesNoVideo_AndAFullDiskIsSaid() {
        rig.run(SECOND * 3)
        click(ShowcaseReplay.SAVE)
        rig.run(2)
        click(ShowcaseReplay.CANCEL)
        rig.run(2)
        assertEquals("cancelled", key)
        assertFalse(cancelShown)
        assertEquals(emptyList(), rig.videos)

        rig.freeBytes = 0
        click(ShowcaseReplay.SAVE)
        rig.run(SECOND)
        assertEquals("nospace", key)
    }

    private companion object {
        const val SECOND = 60

        fun script(): String {
            val path = "/templates/showcase/${ShowcaseReplay.SCRIPT}"
            return requireNotNull(FeatureShowcase::class.java.getResource(path)) { "no $path" }.readText()
        }
    }
}
