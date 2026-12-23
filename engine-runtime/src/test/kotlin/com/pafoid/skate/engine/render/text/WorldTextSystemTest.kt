package com.pafoid.skate.engine.render.text

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.ui.UiFonts
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit

class WorldTextSystemTest {
    private val strings = testStrings()
    private val default = testFont()
    private val custom = testFont()
    private val fonts = UiFonts({ atlasOf(it) }, { error("no GL") }, {})
    private val list = WorldTextList()
    private val scene = Scene()
    private val system = WorldTextSystem({ list }, strings, fonts).also { it.init(scene) }

    private fun add(text: WorldTextComponent, parent: GameObject = scene): GameObject =
        GameObject("sign").addComponent(Transform()).addComponent(text).also { parent.addChild(it) }

    private fun atlasOf(path: String?) = when (path) {
        null -> default
        "custom.ttf" -> custom
        else -> error("no file")
    }

    private fun widthOf(text: WorldTextComponent): Float? {
        system.render(1f)
        return text.label?.block?.let { it.maxX - it.minX }
    }

    @Test
    fun WorldText_KeyWinsOverPlainText_AndPlainTextShowsWithoutAKey() {
        val text = WorldTextComponent(key = "sign", text = "aaaa")
        add(text)
        assertEquals(1.5f, widthOf(text))

        text.key = ""
        assertEquals(2f, widthOf(text))

        text.key = "sign"
        assertEquals(1.5f, widthOf(text))
    }

    @Test
    fun WorldText_LanguageSwitch_ShowsOnTheNextFrame_AlsoInKeyArguments() {
        val sign = WorldTextComponent(key = "sign")
        val withArgs = WorldTextComponent(key = "sign.args", args = listOf("@item"))
        add(sign)
        add(withArgs)
        assertEquals(1.5f, widthOf(sign))
        assertEquals(1.75f, widthOf(withArgs))

        strings.setLocale("fr")
        assertEquals(3f, widthOf(sign))
        assertEquals(1.75f, widthOf(withArgs))
        assertEquals(3, withArgs.label?.block?.glyphCount)
    }

    @Test
    fun WorldText_ArgumentsChangedInPlace_AreResolvedAgain() {
        val args = mutableListOf("a")
        val text = WorldTextComponent(key = "sign.args", args = args)
        add(text)
        assertEquals(1.25f, widthOf(text))

        args[0] = "bb"
        assertEquals(2.75f, widthOf(text))
    }

    @Test
    fun WorldText_MissingKey_ShowsThePlaceholderUntilATableDefinesIt() {
        val text = WorldTextComponent(key = "late")
        add(text)
        widthOf(text)
        assertEquals("!!late!!".length, text.label?.block?.glyphCount)

        strings.addStrings(StringSource.memory("late", mapOf("late.properties" to "late=ab".toByteArray())))
        assertEquals(1.5f, widthOf(text))
    }

    @Test
    fun WorldText_Unchanged_KeepsItsLabelAndLayout() {
        val text = WorldTextComponent(key = "sign.args", args = listOf("@item"))
        add(text)
        system.render(1f)
        val label = list.labels.single()
        val block = label.block

        system.render(1f)
        assertSame(label, list.labels.single())
        assertSame(block, label.block)

        text.alignX = 0f
        system.render(1f)
        assertNotSame(block, label.block)
        assertEquals(0f, label.block.minX, 1e-6f)
    }

    @Test
    fun WorldText_RecordsColourOutlineAndPlacement() {
        val red = Vector4f(1f, 0f, 0f, 0.5f)
        val text = WorldTextComponent(text = "a", size = 0.5f, color = red, outline = 3f)
        text.facing = WorldTextFacing.CAMERA
        val go = add(text)
        val transform = go.components.filterIsInstance<Transform>().single()
        transform.worldMatrix.translation(4f, 5f, 6f)
        system.render(1f)

        val label = list.labels.single()
        assertSame(go, label.entity)
        assertEquals(Vector4f(1f, 0f, 0f, 0.5f), label.color)
        assertEquals(1f, label.outline)
        assertTrue(label.facesCamera)
        assertEquals(4f, label.matrix.m30())
        assertEquals(0.5f, label.matrix.m11())
        assertEquals(1, list.glyphCount)
    }

    @Test
    fun WorldText_FontAsset_IsUsed_AndABrokenOneFallsBackToTheDefault() {
        val good = WorldTextComponent(text = "a", fontPath = "custom.ttf")
        val broken = WorldTextComponent(text = "a", fontPath = "gone.ttf")
        add(good)
        add(broken)
        system.render(1f)
        assertSame(custom, good.label?.font)
        assertSame(default, broken.label?.font)

        good.fontPath = null
        system.render(1f)
        assertSame(default, good.label?.font)
    }

    @Test
    fun WorldText_HiddenDisabledTransparentOrEmpty_IsNotRecorded() {
        val hiddenParent = GameObject("parent").addComponent(Transform())
        hiddenParent.isVisible = false
        scene.addChild(hiddenParent)
        add(WorldTextComponent(text = "a"), hiddenParent)
        add(WorldTextComponent(text = "a").also { it.enabled = false })
        add(WorldTextComponent(text = "a", color = Vector4f(1f, 1f, 1f, 0f)))
        add(WorldTextComponent(text = "a", size = 0f))
        val empty = WorldTextComponent()
        add(empty)
        system.render(1f)
        assertEquals(0, list.labels.size)
        assertEquals(0, list.glyphCount)

        hiddenParent.isVisible = true
        system.render(1f)
        assertEquals(1, list.labels.size)
    }

    @Test
    fun WorldText_NoSceneText_LoadsNoFont() {
        val untouched = UiFonts({ error("loaded") }, { error("no GL") }, {})
        WorldTextSystem({ list }, strings, untouched).also { it.init(Scene()) }.render(1f)
        assertEquals(0, list.labels.size)
    }

    @Test
    fun WorldText_LabelIsNullBeforeTheFirstFrame() {
        assertNull(WorldTextComponent(text = "a").label)
    }

    /**
     * The scene query's iterator is the only allocation, whatever the number of labels. Measured in a fresh JVM: other
     * tests' inline mocks make the classes on this path allocate.
     */
    @Test
    fun WorldText_SteadyFrames_AllocateNothingPerLabel() {
        val javaBin = File(System.getProperty("java.home"), "bin/java").path
        val probe = WorldTextAllocationProbe::class.java.name
        val process = ProcessBuilder(javaBin, "-cp", System.getProperty("java.class.path"), probe)
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS))
        val allocated = output.lines().last().toLongOrNull()
        if (allocated == -1L) return
        assertTrue(allocated != null && allocated <= 64 * 1000, "1000 frames of 30 labels allocated: $output")
    }
}

/** Prints the bytes 1000 unchanged frames of 30 labels allocate; -1 when the JVM cannot count them. */
object WorldTextAllocationProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        if (bean == null || !bean.isThreadAllocatedMemorySupported) { println(-1); return }
        val strings: StringManager = testStrings()
        val list = WorldTextList()
        val scene = Scene()
        repeat(30) { i ->
            val withKey = WorldTextComponent(key = "sign.args", args = listOf("@item"))
            val text = if (i % 2 == 0) withKey else WorldTextComponent(text = "ab $i")
            scene.addChild(GameObject("sign$i").addComponent(Transform()).addComponent(text))
        }
        val fonts = UiFonts({ testFont() }, { error("no GL") }, {})
        val system = WorldTextSystem({ list }, strings, fonts).also { it.init(scene) }
        repeat(20_000) { system.render(1f) }
        val id = Thread.currentThread().id
        val before = bean.getThreadAllocatedBytes(id)
        repeat(1_000) { system.render(1f) }
        println(bean.getThreadAllocatedBytes(id) - before)
    }
}
