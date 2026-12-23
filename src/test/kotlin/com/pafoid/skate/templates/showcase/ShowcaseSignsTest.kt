package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextBlock
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import com.pafoid.skate.engine.render.text.WorldTextLayout
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.templates.blankAssets
import com.pafoid.skate.templates.showcase.ShowcaseLayout.Footprint
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

class ShowcaseSignsTest {

    private val assets = blankAssets()
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)

    private val tables: Map<String, Properties> = run {
        val dir = File(Assets.Strings.GAME_STRINGS)
        val french = StringTables.baseTables(dir).map { StringTables.localized(it, "fr") }.filter { it.exists() }
        val frenchOnly = Properties().apply { french.forEach { putAll(StringTables.read(it)) } }
        mapOf("en" to StringTables.merged(dir), "fr" to frenchOnly)
    }

    private fun group(area: FeatureShowcase.Area) = scene.children.single { it.name == FeatureShowcase.areaName(area) }

    private fun label(area: FeatureShowcase.Area) =
        group(area).children.single { it.name == ShowcaseSigns.labelName(area) }

    private fun named(name: String) = requireNotNull(scene.findFirstByName(name)) { "no '$name' in the showcase" }

    private fun GameObject.transform() = requireNotNull(getComponent<Transform>()) { "$name has no Transform" }

    private fun GameObject.text() = requireNotNull(getComponent<WorldTextComponent>()) { "$name has no text" }

    private fun string(language: String, key: String) =
        requireNotNull(tables.getValue(language).getProperty(key)) { "$key has no $language text" }

    private fun blocks(go: GameObject): Map<String, WorldTextBlock> {
        val text = go.text()
        return tables.keys.associateWith {
            WorldTextLayout.layout(FONT, string(it, text.key), text.alignX, text.alignY)
        }
    }

    private fun onFloor(go: GameObject, block: WorldTextBlock): Footprint {
        val at = go.transform().translation
        val size = go.text().size
        return Footprint(
            at.x + block.minX * size, at.x + block.maxX * size, at.z - block.maxY * size, at.z - block.minY * size,
        )
    }

    private fun covers(outer: Footprint, inner: Footprint) =
        outer.minX <= inner.minX && outer.maxX >= inner.maxX && outer.minZ <= inner.minZ && outer.maxZ >= inner.maxZ

    @Test
    fun `every area has one floor label with its own short name in English and French`() {
        FeatureShowcase.AREAS.forEach { area ->
            val text = label(area).text()
            assertEquals("showcase.sign.${area.key}", text.key)
            assertEquals(WorldTextFacing.FLOOR, text.facing, area.key)
            tables.keys.forEach { assertTrue(string(it, text.key).length in 1..MAX_NAME, "${area.key} $it") }
        }
        tables.keys.forEach { language ->
            val names = FeatureShowcase.AREAS.map { string(language, ShowcaseSigns.key(it.key)) }
            assertEquals(names.size, names.toSet().size, "$language names $names")
        }
    }

    @Test
    fun `each floor label lies on the zone floor just past its pad's near edge, inside the area's focus view`() {
        FeatureShowcase.AREAS.forEach { area ->
            val go = label(area)
            assertTrue(go.transform().translation.y in 0f..FLUSH, "${area.key} at ${go.transform().translation}")
            blocks(go).forEach { (language, block) ->
                val box = onFloor(go, block)
                val placement = ShowcaseLayout.placement(area.key)
                assertTrue(box.minZ >= area.center.z + area.size.z, "${area.key} $language starts on the pad")
                assertTrue(covers(placement.footprint, box), "${area.key} $language is ${box.maxX - box.minX} m wide")
                val floor = ShowcaseLayout.floor(placement.zone)
                assertTrue(covers(floor, box), "${area.key} $language off the zone floor")
            }
        }
    }

    @Test
    fun `nothing of an area stands on its floor label`() {
        val blocked = FeatureShowcase.AREAS.flatMap { area ->
            val go = label(area)
            val boxes = blocks(go).values.map { onFloor(go, it) }
            group(area).children.filter { it.getComponent<RenderComponent>() != null }.filter { other ->
                val t = other.transform()
                val body = Footprint(
                    t.translation.x - t.scale.x, t.translation.x + t.scale.x,
                    t.translation.z - t.scale.z, t.translation.z + t.scale.z,
                )
                t.translation.y + t.scale.y > 0f && boxes.any { it.gapTo(body) < 0f }
            }.map { "${area.key}: ${it.name}" }
        }
        assertEquals(emptyList<String>(), blocked)
    }

    @Test
    fun `the world text demo shows each facing, an outline and a sign behind glass`() {
        assertEquals(WorldTextFacing.FLOOR, named(ShowcaseSigns.FLOOR_TEXT).text().facing)
        assertEquals(WorldTextFacing.TRANSFORM, named(ShowcaseSigns.FIXED_SIGN).text().facing)
        assertEquals(WorldTextFacing.CAMERA, named(ShowcaseSigns.CAMERA_SIGN).text().facing)
        assertEquals(1f, named(ShowcaseSigns.OUTLINED_SIGN).text().outline)
        assertEquals(0f, named(ShowcaseSigns.FIXED_SIGN).text().outline)
        val glass = named(ShowcaseSigns.GLASS).transform()
        assertTrue(named(ShowcaseSigns.GLASS_SIGN).transform().translation.z < glass.translation.z - glass.scale.z)
    }

    @Test
    fun `the demo's signs fit their board, wall and pane in English and French`() {
        val stripes = (1..STRIPES).map { named("[World text] Stripe $it").transform() }
        val wall = stripes.minOf { it.translation.x - it.scale.x } to stripes.maxOf { it.translation.x + it.scale.x }
        fun edges(name: String) =
            named(name).transform().let { it.translation.x - it.scale.x to it.translation.x + it.scale.x }
        val backings = mapOf(
            ShowcaseSigns.FIXED_SIGN to edges("[World text] Board"),
            ShowcaseSigns.SCRIPT_SIGN to edges(ShowcaseSigns.SCRIPT_BOARD),
            ShowcaseSigns.OUTLINED_SIGN to wall,
            ShowcaseSigns.GLASS_SIGN to edges(ShowcaseSigns.GLASS),
        )
        backings.forEach { (name, backing) ->
            val sign = named(name)
            blocks(sign).forEach { (language, block) ->
                val x = sign.transform().translation.x
                val size = sign.text().size
                val fits = x + block.minX * size >= backing.first && x + block.maxX * size <= backing.second
                assertTrue(fits, "$name $language is ${(block.maxX - block.minX) * size} m wide on $backing")
            }
        }
    }

    @Test
    fun `the script sign switches between a counting string key and plain text, each in its colour`() {
        val go = named(ShowcaseSigns.SCRIPT_SIGN)
        val sign = go.text()
        assertEquals("showcase.worldtext.script" to listOf("0"), sign.key to sign.args)
        val script = requireNotNull(go.getComponent<ScriptComponent>()).also { it.init(go) }
        assertEquals("P/Assets/Scripts/${ShowcaseSigns.SCRIPT}", script.path.replace('\\', '/'))
        val source = requireNotNull(javaClass.getResource("/templates/showcase/${ShowcaseSigns.SCRIPT}")).readText()
        val errors = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            sceneRoot = { scene },
            onError = { errors += it.toString() },
            readSource = { source },
        )
        val seen = (0..3).map {
            repeat(if (it == 0) 1 else 4) { runtime.update(listOf(script), 0.5f) }
            Triple(sign.key.ifEmpty { sign.text }, sign.args, Vector4f(sign.color))
        }
        runtime.stop()

        assertEquals(emptyList<String>(), errors)
        val green = Vector4f(0.4f, 1f, 0.5f, 1f)
        val yellow = Vector4f(1f, 0.85f, 0.3f, 1f)
        val expected = listOf(
            Triple("showcase.worldtext.script", listOf("1"), green),
            Triple("2 s", listOf("1"), yellow),
            Triple("showcase.worldtext.script", listOf("2"), green),
            Triple("6 s", listOf("2"), yellow),
        )
        assertEquals(expected, seen)
    }

    private companion object {
        const val MAX_NAME = 14
        const val FLUSH = 0.01f
        const val STRIPES = 4
        val FONT = SdfFont.generate(null)
    }
}
