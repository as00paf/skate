package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.pack.PackedStrings
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PauseMenu
import com.pafoid.skate.engine.ui.definition
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.engine.ui.UiScreenSize
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer
import kotlin.io.path.createTempDirectory

/**
 * Every Marble Run HUD text, in every state the script puts it in, resolves from the strings the template writes and
 * fits its rect at 1080p and 720p, measured and drawn with the engine's default font.
 */
class MarbleRunHudTextTest {
    private val dir = createTempDirectory("marble-hud").toFile()
    private val font = SdfFont(Texture(1, 1, 1, 4), SdfFont.generate(null))

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun strings(): StringManager {
        val ctx = TemplateContext(dir, "Marble", NewProjectSettings(template = MarbleRunTemplate.ID, copyEngineDefaults = false))
        ctx.assetsDir.mkdirs()
        MarbleRunTemplate.writeFiles(ctx)
        return StringManager(mockk<LoggerService>(relaxed = true), logSource = "game").also {
            it.loadStrings(File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).path)
        }
    }

    private fun hud(): GameObject = MarbleRunTemplate.game("marble.kts", "").children.single { it.name == "Hud" }

    private fun GameObject.text(name: String) = children.single { it.name == name }.getComponent<UITextComponent>()!!

    /** The HUD as the script leaves it in each screen; the overlay is shown in every one so its texts are checked too. */
    private fun states(): List<Pair<String, (GameObject) -> Unit>> {
        val levels = MarbleRunTemplate.LEVEL_NAMES.mapIndexed { i, name ->
            "level ${i + 1}" to { h: GameObject ->
                h.text("LevelText").args = listOf("${i + 1}", name)
                h.text("BannerText").args = listOf("${i + 1}")
            }
        }
        val banners = listOf("marble.over", "marble.win").map { key ->
            key to { h: GameObject -> h.text("BannerText").let { it.key = key; it.args = emptyList() } }
        }
        val longest = "longest values" to { h: GameObject ->
            h.text("LivesText").args = listOf("${MarbleRunTemplate.LIVES}")
            h.text("GemsText").args = listOf("9", "9")
            h.text("TimeText").args = listOf("59:59.9")
            h.text("DetailText").args = listOf("59:59.9", "9", "9")
        }
        return listOf("initial" to { _: GameObject -> }) + levels + banners + longest
    }

    @Test
    fun MarbleRun_EveryHudText_ResolvesAndFitsItsRect_InEveryState() {
        val strings = strings()
        val names = MarbleRunTemplate.HUD_TEXTS + MarbleRunTemplate.OVERLAY_TEXTS
        for (screen in listOf(UiScreenSize(1920, 1080), UiScreenSize(1280, 720))) {
            for ((state, apply) in states()) {
                val hud = hud()
                apply(hud)
                hud.children.forEach { it.getComponent<UIElementComponent>()!!.visible = true }
                UiLayoutSystem(screen = { screen }).layoutCanvas(hud, screen)
                val scale = hud.getComponent<UICanvasComponent>()!!.scale
                var glyphs = 0
                for (name in names) {
                    val t = hud.text(name)
                    val shown = if (t.args.isEmpty()) strings.getString(t.key) else strings.getString(t.key, *t.args.toTypedArray())
                    val where = "$name ($state, ${screen.width}x${screen.height}): \"$shown\""
                    assertTrue(!shown.contains("!!") && !shown.contains('%') && shown.isNotBlank(), "unresolved $where")
                    val r = hud.children.single { it.name == name }.getComponent<UIElementComponent>()!!.rect
                    val size = t.fontSize * scale
                    assertTrue(font.measure(shown, size) <= r.w * scale, "too wide for its rect: $where")
                    assertTrue(font.lineHeight(size) <= r.h * scale, "too tall for its rect: $where")
                    assertTrue(r.x >= 0f && r.y >= 0f && (r.x + r.w) * scale <= screen.width && (r.y + r.h) * scale <= screen.height, "off screen: $where at $r")
                    glyphs += shown.count { !it.isWhitespace() }
                }
                val list = UiDrawList()
                UiRenderSystem({ null }, strings, { font }, { null }).draw(list, listOf(hud))
                assertTrue(list.quadCount >= glyphs, "drawn $state: ${list.quadCount} quads for $glyphs glyphs")
            }
        }
    }

    @Test
    fun MarbleRun_ScriptKeys_AreInTheTemplateStrings() {
        val script = MarbleRunTemplate::class.java.getResource(MarbleRunTemplate.SCRIPT_RESOURCE)!!.readText()
        val keys = Regex("\"(marble\\.[a-z_]+)\"").findAll(script).map { it.groupValues[1] }.toSet() - actionIds
        val strings = strings()
        assertEquals(emptyList<String>(), keys.filter { strings.getString(it).startsWith("!!") })
    }

    /** The script's input action ids look like string keys but are not texts. */
    private val actionIds = MarbleRunTemplate.inputActions.actions.map { it.id }.toSet()

    /** The text keys of [root] and its children: HUD texts and pause-menu buttons. */
    private fun keys(root: GameObject): List<String> =
        listOfNotNull(root.getComponent<UITextComponent>()?.key?.takeIf { it.isNotEmpty() }) + root.children.flatMap(::keys)

    @Test
    fun MarbleRun_Export_EveryTextResolvesFromThePack() {
        val ctx = TemplateContext(dir, "Marble", NewProjectSettings(template = MarbleRunTemplate.ID, copyEngineDefaults = false))
        ctx.assetsDir.mkdirs()
        MarbleRunTemplate.writeFiles(ctx)
        MarbleRunTemplate.instructions.writeStrings(ctx.assetsDir)
        // Only the text matters here: the script would be precompiled and the sounds packed for nothing.
        File(ctx.assetsDir, "Scripts").deleteRecursively()
        File(ctx.assetsDir, "Sounds").deleteRecursively()
        val file = File(dir, "Marble.skateproject").also { it.writeText("{}") }
        val packer = AssetsPacker(mockk(relaxed = true))
        assertTrue(packer.pack(Project(name = "Marble", projectPath = file.absolutePath, defaultScene = "", scenesPath = emptyList()), onlyReferenced = false))

        // Read back as GameMain.loadGameStrings does.
        val bin = File(dir, AssetsPacker.BUILDS_DIR + "/" + AssetsPacker.BIN_FILE).readBytes()
        val header = ByteBuffer.wrap(bin, 0, 4).int + 4
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(4, header).toString(Charsets.UTF_8))
        val resolver = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        val packed = StringManager(mockk<LoggerService>(relaxed = true), logSource = "game")
        assertTrue(packed.addStrings(PackedStrings.source(resolver.readAll(PackedStrings::isTable))))

        val script = MarbleRunTemplate::class.java.getResource(MarbleRunTemplate.SCRIPT_RESOURCE)!!.readText()
        val scriptKeys = Regex("\"(marble\\.[a-z_]+)\"").findAll(script).map { it.groupValues[1] }.filterNot { it in actionIds }
        val pauseKeys = PauseMenu.definition(PauseMenu.create()).map { it.textKey }.filter { it.isNotEmpty() } +
            FrameRateOption.VALUES.map(FrameRateOption::labelKey)
        val all = (keys(hud()) + scriptKeys + pauseKeys).distinct()
        assertTrue(all.size > MarbleRunTemplate.HUD_TEXTS.size + MarbleRunTemplate.OVERLAY_TEXTS.size)
        assertEquals(emptyList<String>(), all.filterNot(packed::hasString), "keys the exported game shows raw")
        // The exported text is the template's, not an engine fallback.
        assertEquals(strings().getString("marble.hint"), packed.getString("marble.hint"))
        assertTrue(packed.hasString(Instructions.GOAL_KEY), "the how-to-play panel's text is exported")
    }
}
