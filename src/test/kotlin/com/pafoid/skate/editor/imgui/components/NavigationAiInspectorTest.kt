package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.imgui.theme.ThemeLibrary
import com.pafoid.skate.editor.navigation.NavBakeJob
import com.pafoid.skate.editor.navigation.NavBakes
import com.pafoid.skate.editor.ui.windows.assets.AiProfileFileInspector
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.ai.PatrolMode
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.ai.AiTuning
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Modifier
import java.util.Properties
import java.util.concurrent.CompletableFuture

/**
 * EDT-167 (GPL-74 §5): the Enemy AI inspector's ranged tuning rows, profile save and load and live state; the
 * Navigation inspector's Bake section; the `.aiprofile` file inspector; every string in English and French.
 */
class NavigationAiInspectorTest {
    @TempDir
    lateinit var dir: File

    private val projectDir by lazy { File(dir, "Game").also { ProjectLayout.create(it) } }
    private val paths by lazy { AssetPaths().apply { projectRoot = projectDir.absoluteFile; engineDefaults = EngineDefaultResolver() } }
    private val scene = Scene("Arena")
    private lateinit var engine: Engine

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        setLocale(locale)
    }

    @BeforeEach
    fun setup() {
        ImGui.createContext()
        val io = ImGui.getIO()
        io.iniFilename = null
        io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
        io.setDisplaySize(1600f, 1600f)
        io.deltaTime = 1f / 60f
        ImGuiStyleManager.invalidate()
        ImGuiStyleManager.library = ThemeLibrary.load(File(Assets.Themes.DIR))
        ImGuiStyleManager.sync("dark")
        engine = engine("en")
        InspectorEditTracker.shared.settle(anyItemActive = false) // nothing left over from another test
    }

    private fun engine(locale: String): Engine {
        val s = strings(locale)
        return mockk(relaxed = true) {
            every { stringManager } returns s
            every { sceneManager.currentScene } returns scene
            every { assetsManager.paths } returns paths
        }
    }

    @AfterEach
    fun teardown() {
        AiProfileRows.probe = null
        NavBakes.shared = null
        AiProfiles.clear()
        ImGuiStyleManager.library = ThemeLibrary(emptyList())
        ImGui.destroyContext()
    }

    private fun frame(width: Float = 520f, body: () -> Unit): Float {
        ImGui.newFrame()
        ImGui.setNextWindowPos(0f, 0f)
        ImGui.setNextWindowSize(width, 1500f)
        ImGui.begin("Inspector")
        body()
        val scroll = ImGui.getScrollMaxX()
        ImGui.end()
        ImGui.render()
        return scroll
    }

    private fun enemy(ai: AiComponent = AiComponent()): AiComponent {
        scene.addChild(GameObject("Shooter").addComponent(Transform()).addComponent(ai))
        return ai
    }

    private fun profileFile(name: String, profile: AiProfile): Pair<File, String> {
        val file = File(ProjectLayout.assetsDir(projectDir), "Data/AI/$name.${AiProfile.EXTENSION}").apply { parentFile.mkdirs(); writeText(profile.encode()) }
        return file to com.pafoid.skate.engine.assets.AssetRegistry(projectDir).register(file).value
    }

    // ── Tuning rows ─────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun ProfileRows_CoverEverySetting_EachNumberRanged_AroundItsDefault() {
        val settings = AiProfile::class.java.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.map { it.name }.toSet() - AiProfileFields.NOT_SETTINGS
        assertEquals(settings, AiProfileFields.ALL.map { it.name }.toSet(), "a new profile setting needs its row")
        val defaults = AiProfile()
        AiProfileFields.ALL.filter { it.kind == AiProfileFields.Kind.FLOAT || it.kind == AiProfileFields.Kind.INT }.forEach { spec ->
            assertTrue(spec.range.bounded, "${spec.name} is ranged")
            val v = (spec.get(defaults) as Number).toDouble()
            assertTrue(v in spec.range.min..spec.range.max, "${spec.name}'s default $v is in range")
            assertTrue(spec.range.step > 0.0, "${spec.name} has a drag step")
        }
        assertEquals(360f, AiProfileFields.spec("fieldOfView").with(defaults, 500f).fieldOfView, "clamped")
        assertEquals(1, AiProfileFields.spec("burstShots").with(defaults, 0).burstShots)
        assertEquals(0f, AiProfileFields.spec("fleeHealth").with(defaults, -2f).fleeHealth)
        assertEquals(PatrolMode.RANDOM, AiProfileFields.spec("patrolMode").with(defaults, PatrolMode.RANDOM).patrolMode)
        assertEquals(defaults, AiProfile(), "with() copies")
    }

    @Test
    fun Edit_AChangedRowOverridesTheProfile_OthersKeepIt() {
        val profile = AiProfile(sightRange = 40f, preferredRange = 12f, strafe = true)
        val own = AiProfile()
        val shown = AiTuning.resolve(profile, own)
        val edited = AiProfileFields.spec("aimError").with(shown, 7f)
        val next = AiProfileFields.edit(own, shown, edited)
        assertEquals(listOf("aimError"), AiProfileFields.overrides(next).map { it.name })
        val played = AiTuning.resolve(profile, next)
        assertEquals(7f, played.aimError)
        assertEquals(40f, played.sightRange, "the profile's value stays")
        assertTrue(played.strafe)
        assertEquals(listOf("aimError", "strafe"), AiProfileFields.changed(shown, AiProfileFields.spec("strafe").with(edited, false)).map { it.name })
    }

    @Test
    fun AiInspector_DrawsEveryTuningRow_AndTheLiveState_InBothLanguages() {
        val (_, guid) = profileFile("shooter", AiProfile(preferredRange = 12f))
        val ai = enemy(AiComponent(tuningAsset = guid, tuning = AiProfile(aimError = 6f)))
        ai.state = AiState.CHASE
        ai.targetName = "Player"
        ai.seesTarget = true
        listOf("en", "fr").forEach { locale ->
            engine = engine(locale)
            val drawn = mutableListOf<String>()
            AiProfileRows.probe = { drawn += it }
            val scroll = frame { (ai as com.pafoid.skate.engine.ecs.components.Component).imgui(engine) }
            assertEquals(AiProfileFields.ALL.map { it.name }, drawn, locale)
            assertEquals(0f, scroll, "nothing wider than the inspector ($locale)")
        }
        // Drawing changes nothing: no edit to undo.
        assertTrue(InspectorEditTracker.shared.settle(anyItemActive = false).isEmpty())
        assertEquals(6f, ai.tuning.aimError)
    }

    @Test
    fun SaveAsNewProfile_WritesTheShownValues_AndTheAiUsesIt_OneUndoStep() {
        val ai = enemy(AiComponent(tuning = AiProfile(sightRange = 30f, strafe = true)))
        val tracker = InspectorEditTracker { 0L }
        val shown = AiTuning.resolve(null, ai.tuning)
        var file: File? = null
        tracker.track(ai) { file = ai.saveAsNewProfile(projectDir, shown) }
        val saved = file!!
        assertEquals(File(ProjectLayout.assetsDir(projectDir), "Data/AI/Shooter.${AiProfile.EXTENSION}"), saved)
        assertEquals(shown, AiProfile.decode(saved.readText()))
        assertTrue(ai.tuningAsset.isNotBlank())
        assertEquals(AiProfile(), ai.tuning, "the profile holds the values now")
        assertEquals(shown, AiTuning.resolve(AiProfiles.get(ai.tuningAsset, paths), ai.tuning), "it plays the same")

        val edits = tracker.settle(anyItemActive = false)
        assertEquals(1, edits.size)
        assertEquals(setOf("tuningAsset", "tuning"), edits.single().changes.keys.map { it.name }.toSet())
        EditComponentFieldsCommand(ai, edits.single().changes).undo()
        assertEquals("", ai.tuningAsset)
        assertEquals(AiProfile(sightRange = 30f, strafe = true), ai.tuning)

        assertEquals(File(ProjectLayout.assetsDir(projectDir), "Data/AI/Shooter 2.${AiProfile.EXTENSION}"), newProfileFile(projectDir, "Shooter"), "numbered when taken")
    }

    @Test
    fun SaveProfile_WritesIntoItsFile_AndDropsTheOverrides_UseProfileValuesToo() {
        val (file, guid) = profileFile("rusher", AiProfile(preferredRange = 0f, fleeHealth = 0f))
        val ai = enemy(AiComponent(tuningAsset = guid, tuning = AiProfile(fleeHealth = 0.25f)))
        val target = ai.profileFile(paths)!!
        assertEquals(file.canonicalFile, target.file.canonicalFile)
        val shown = AiTuning.resolve(AiProfiles.get(guid, paths), ai.tuning)
        assertTrue(ai.saveProfile(target.file, shown))
        assertEquals(0.25f, AiProfile.decode(file.readText()).fleeHealth)
        assertEquals(AiProfile(), ai.tuning)
        assertEquals(0.25f, AiTuning.resolve(AiProfiles.get(guid, paths), ai.tuning).fleeHealth, "the cache read the file again")

        ai.tuning = AiProfile(idleTime = 9f)
        ai.useProfileValues()
        assertEquals(AiProfile(), ai.tuning)

        var failure: Throwable? = null
        assertFalse(ai.saveProfile(File(projectDir, "nope/\u0000bad.aiprofile"), shown) { failure = it })
        assertNotNull(failure)
    }

    // ── Navigation ──────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun NavigationInspector_DrawsStateCountsProgressAndOutcome_InBothLanguages() {
        val world = FakeNavWorld().apply { floor(3f) }
        val nav = NavigationComponent(size = Vector3f(6f, 4f, 6f), cellSize = 0.5f)
        val owner = GameObject("Navigation").addComponent(Transform()).addComponent(nav)
        scene.addChild(owner)
        world.solids.forEach { scene.addChild(it.go) }
        val gate = CompletableFuture<Unit>()
        val bakes = NavBakes({ world }, { paths }, { n, g -> n.navData = g }, launch = { work -> NavBakeJob.THREAD(Runnable { gate.get(); work.run() }) })
        NavBakes.shared = bakes

        listOf("en", "fr").forEach { locale ->
            engine = engine(locale)
            assertEquals(0f, frame { (nav as com.pafoid.skate.engine.ecs.components.Component).imgui(engine) }, "not baked ($locale)")
        }
        assertTrue(bakes.start(scene, owner))
        assertEquals(0f, frame { (nav as com.pafoid.skate.engine.ecs.components.Component).imgui(engine) }, "baking: progress bar and Cancel")
        gate.complete(Unit)
        val deadline = System.nanoTime() + 10_000_000_000L
        while (bakes.job(nav) != null) {
            bakes.update(scene)
            check(System.nanoTime() < deadline)
        }
        assertTrue(bakes.outcome(nav) is NavBakes.Outcome.Saved)
        listOf("en", "fr").forEach { locale ->
            engine = engine(locale)
            assertEquals(0f, frame { (nav as com.pafoid.skate.engine.ecs.components.Component).imgui(engine) }, "baked ($locale)")
        }
        assertEquals(NavBaker.bake(nav.bakeSettings(Vector3f()), world, world.isStatic).walkableCount, nav.bakedCells)
        assertTrue(InspectorEditTracker.shared.settle(anyItemActive = false).isEmpty(), "drawing changes nothing")
    }

    // ── .aiprofile files ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun ProfileFile_EditRevertApply_AndAnUnreadableFile() {
        val (file, _) = profileFile("guard", AiProfile(sightRange = 20f))
        val inspector = AiProfileFileInspector(strings("en"))
        assertTrue(inspector.handles(file))
        assertFalse(inspector.handles(File(file.parentFile, "guard.json")))
        val drawn = mutableListOf<String>()
        AiProfileRows.probe = { drawn += it }
        assertEquals(0f, frame { inspector.render(file) })
        assertEquals(AiProfileFields.ALL.size, drawn.size)
        assertEquals(20f, inspector.draft.profile.sightRange)

        inspector.draft.edit(AiProfileFields.spec("sightRange").with(inspector.draft.profile, 35f))
        assertTrue(inspector.draft.dirty)
        inspector.draft.revert()
        assertFalse(inspector.draft.dirty)
        inspector.draft.edit(AiProfileFields.spec("hearing").with(inspector.draft.profile, false))
        assertTrue(inspector.apply(file))
        assertFalse(inspector.draft.dirty)
        assertFalse(AiProfile.decode(file.readText()).hearing)

        val broken = File(file.parentFile, "broken.${AiProfile.EXTENSION}").apply { writeText("not json") }
        frame { inspector.render(broken) }
        assertNotNull(inspector.draft.error)
    }

    // ── Strings ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun Strings_EveryKeyInEnglishAndFrench() {
        fun table(fr: Boolean) = Properties().apply {
            File(Assets.Strings.EDITOR_STRINGS).listFiles()!!.filter { it.extension == "properties" && it.name.endsWith("_fr.properties") == fr }
                .forEach { f -> f.reader(Charsets.UTF_8).use { load(it) } }
        }
        val en = table(fr = false)
        val fr = table(fr = true)
        val nav = "component.NavigationComponent.bake"
        val ai = "component.AiComponent"
        val keys = AiProfileFields.ALL.flatMap { listOf(it.labelKey, it.labelKey + ".tooltip") } +
            AiProfileFields.Group.entries.flatMap { listOf(AiProfileFields.groupKey(it), AiProfileFields.groupKey(it) + ".tooltip") } +
            listOf(nav, "$nav.tooltip", "$nav.state", "$nav.state.tooltip", "$nav.cells", "$nav.cells.tooltip", "$nav.cells.value",
                "$nav.button", "$nav.button.tooltip", "$nav.progress", "$nav.progress.tooltip", "$nav.cancel", "$nav.cancel.tooltip",
                "$nav.clear", "$nav.clear.tooltip", "$nav.saved", "$nav.failed", "$nav.cancelled", "$nav.unavailable", "$nav.playing", "$nav.disabled") +
            listOf("NOT_BAKED", "BAKED", "STALE").flatMap { listOf("$nav.state.$it", "$nav.state.$it.tooltip") } +
            listOf("$ai.profile", "$ai.profile.tooltip", "$ai.profile.overrides", "$ai.profile.invalid", "$ai.profile.save", "$ai.profile.save.tooltip",
                "$ai.profile.save.failed", "$ai.profile.saveNew", "$ai.profile.saveNew.tooltip", "$ai.profile.useProfile", "$ai.profile.useProfile.tooltip",
                "$ai.runtime", "$ai.runtime.tooltip", "$ai.targetName.none", "$ai.seesTarget.yes", "$ai.seesTarget.no") +
            listOf("state", "stateTime", "targetName", "seesTarget", "lastKnownPosition").flatMap { listOf("$ai.$it", "$ai.$it.tooltip") } +
            listOf("aiprofile.file.hint", "aiprofile.file.invalid", "tooltip.viewport_toolbar.navigation_debug",
                "component.NavigationComponent", "component.NavAgentComponent", "component.AiComponent")
        keys.forEach { key ->
            assertTrue(en.containsKey(key), "English $key")
            assertTrue(fr.containsKey(key), "French $key")
        }
        listOf("$nav.button", "$ai.profile.save", "$ai.runtime", "component.AiProfile.group.sight").forEach {
            assertNotEquals(en.getProperty(it), fr.getProperty(it), "$it is translated")
        }
        assertEquals("Baking: 42 %", String.format(en.getProperty("$nav.progress"), 42))
    }
}
