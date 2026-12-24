package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.ImGuiTestHarness
import com.pafoid.skate.editor.imgui.keyStrings
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserListing
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import imgui.ImGui
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Field

class GuidAssetFieldTest {
    @TempDir
    lateinit var dir: File

    @JvmField
    @RegisterExtension
    val imGuiContext = ImGuiTestHarness.PerTest(800f, 600f)

    private val root by lazy { File(dir, "Game").absoluteFile.also { ProjectLayout.create(it) } }
    private val paths by lazy {
        AssetPaths().apply {
            projectRoot = root
            engineDefaults = EngineDefaultResolver()
        }
    }

    private class Case(val component: Component, name: String, val path: String) {
        val field: Field = component.javaClass.getDeclaredField(name).apply { isAccessible = true }
        val kind: AssetFolder = requireNotNull(AssetRefs.kindOf(field))
    }

    private val cases = listOf(
        Case(MeshCollider3D(), "meshRef", "Assets/Models/ramp.obj"),
        Case(DestructibleComponent(), "fracture", "Assets/Models/crate.skfracture"),
        Case(NavigationComponent(), "navData", "Scenes/Main.nav"),
        Case(AiComponent(), "tuningAsset", "Assets/Data/AI/guard.aiprofile"),
    )

    private fun create(path: String): File = File(root, path).apply {
        parentFile.mkdirs()
        writeText("x")
    }

    private fun requestedKeys(case: Case): Set<String> {
        val requested = mutableSetOf<String>()
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns keyStrings(requested)
            every { assetsManager.paths } returns paths
        }
        repeat(2) {
            ImGuiTestHarness.windowFrame("Inspector", 0f, 0f, width = 500f, height = 400f) {
                StringFields.imgui(engine, case.component, case.field, "Asset")
            }
        }
        return requested
    }

    @Test
    fun EachField_OffersItsFile_StoresTheGuid_AndShowsThePath() {
        cases.forEach { case ->
            val file = create(case.path)
            val accept = AssetRefs.nameFilterOf(case.field)
            val offered = AssetRefs.candidates(AssetBrowserListing(), root, case.kind, accept)
            val picked = offered.single { File(it).absoluteFile == file.absoluteFile }

            val stored = GuidAssetValues.stored(paths, case.field, picked)

            assertEquals(AssetMeta.read(file)?.guid?.value, stored, case.path)
            assertEquals(case.path, GuidAssetValues.shown(paths, case.field, stored))
            assertEquals(picked, GuidAssetValues.pickerPath(paths, case.field, stored), "highlighted in the list")
            assertEquals(stored, GuidAssetValues.stored(paths, case.field, case.path), "typed as shown")
            assertEquals(picked, AssetRefs.dropValue(case.kind, picked), "accepted as a drop")
        }
    }

    @Test
    fun EachField_ShowsTheNewPathAfterARename_WithoutAWarning() {
        cases.forEach { case ->
            val file = create(case.path)
            val guid = GuidAssetValues.stored(paths, case.field, file.path)
            case.field.set(case.component, guid)
            val renamed = File(file.parentFile, "renamed.${file.extension}")
            assertTrue(AssetRegistry(root).also { it.scan() }.move(file, renamed))

            val newPath = renamed.relativeTo(root).invariantSeparatorsPath
            assertEquals(newPath, GuidAssetValues.shown(paths, case.field, guid))
            val warnings = requestedKeys(case).filter { "missing" in it || "wrong_kind" in it }
            assertEquals(emptyList<String>(), warnings, case.path)
            assertEquals(guid, case.field.get(case.component), "drawing the field does not edit it")
        }
    }

    @Test
    fun EachField_MissingAsset_KeepsTheGuidVisible_AndSaysSo() {
        val unknown = "0123456789abcdef0123456789abcdef"
        cases.forEach { case ->
            case.field.set(case.component, unknown)

            assertEquals(unknown, GuidAssetValues.shown(paths, case.field, unknown))
            assertTrue("inspector.asset_ref.missing_guid" in requestedKeys(case), case.path)
        }
    }

    @Test
    fun MissingAssetMessage_FitsANarrowInspector_InBothLanguages() {
        val case = cases.last()
        case.field.set(case.component, "0123456789abcdef0123456789abcdef")
        for (locale in listOf("en", "fr")) {
            val strings = StringManager(mockk(relaxed = true), "en").apply {
                loadStrings(Assets.Strings.EDITOR_STRINGS)
                setLocale(locale)
            }
            val engine = mockk<Engine>(relaxed = true) {
                every { stringManager } returns strings
                every { assetsManager.paths } returns paths
            }
            var overflow = 0f
            repeat(3) {
                ImGuiTestHarness.windowFrame("Narrow", 0f, 0f, width = 180f, height = 500f) {
                    StringFields.imgui(engine, case.component, case.field, "Asset")
                    overflow = ImGui.getScrollMaxX()
                }
            }
            assertEquals(0f, overflow, locale)
        }
    }

    @Test
    fun Problem_NamesAFileOfAnotherKindByItsPath() {
        val guid = paths.guidReference(create("Assets/Data/notes.json").path)
        val strings = keyStrings(mutableListOf())

        assertNull(AssetRefPicker.problem(strings, paths, guid, AssetFolder.DATA))
        assertEquals("inspector.asset_ref.wrong_kind", AssetRefPicker.problem(strings, paths, guid, AssetFolder.MODELS))
    }

    @Test
    fun Problem_NoneMutesASound_AndIsAMissingFileOfAnyOtherKind() {
        val strings = keyStrings(mutableListOf())

        assertNull(AssetRefPicker.problem(strings, paths, "none", AssetFolder.SOUNDS))
        val texture = AssetRefPicker.problem(strings, paths, "none", AssetFolder.TEXTURES)
        assertEquals("inspector.asset_ref.missing", texture)
    }

    @Test
    fun WeatherMap_PickedTexture_IsSavedAsItsGuid_AndSurvivesARename() {
        val field = CloudLayerComponent::class.java.getDeclaredField("weatherMap")
        val file = create("Assets/Textures/storm.png")
        val kind = requireNotNull(AssetRefs.kindOf(field))
        val offered = AssetRefs.candidates(AssetBrowserListing(), root, kind, AssetRefs.nameFilterOf(field))
        val picked = offered.single { File(it).absoluteFile == file.absoluteFile }
        val layer = CloudLayerComponent(weatherMap = GuidAssetValues.stored(paths, field, picked))
        val scene = Scene("Sky").apply { addComponent(layer) }

        val saved = Serializer(paths).encodeFile(FileKind.SCENE, scene)

        assertTrue("\"${AssetMeta.read(file)?.guid?.value}\"" in saved, saved)
        assertFalse(file.name in saved, saved)
        val renamed = File(root, "Assets/Textures/Skies/dusk.png").apply { parentFile.mkdirs() }
        assertTrue(AssetRegistry(root).also { it.scan() }.move(file, renamed))
        val newPaths = AssetPaths().apply { projectRoot = root }
        val reopened = Serializer(newPaths).decodeFile<Scene>(FileKind.SCENE, saved).getComponent<CloudLayerComponent>()
        assertEquals(renamed, reopened?.weatherMap?.let(::File))
    }

    @Test
    fun PathValuedFields_KeepTheirPath() {
        val field = DestructibleComponent::class.java.getDeclaredField("brokenPrefab")
        val path = create("Assets/Prefabs/crate.prefab").path

        assertFalse(GuidAssetValues.holdsGuid(field))
        assertEquals(path, GuidAssetValues.stored(paths, field, path))
        assertEquals(path, GuidAssetValues.shown(paths, field, path))
    }
}
