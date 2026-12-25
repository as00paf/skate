package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.automation.UiItem
import com.pafoid.skate.editor.automation.UiPath
import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

private const val MISSING = "0123456789abcdef0123456789abcdef"

class MissingAssetRowsTest {
    @TempDir
    lateinit var dir: File

    private val root by lazy { File(dir, "Game").absoluteFile.also { ProjectLayout.create(it) } }
    private val paths by lazy {
        AssetPaths().apply {
            projectRoot = root
            engineDefaults = EngineDefaultResolver()
        }
    }

    @AfterEach
    fun teardown() {
        UiProbe.active = false
    }

    private fun FieldRig.items(): List<UiItem> {
        frames(2)
        UiProbe.endFrame()
        frames()
        UiProbe.endFrame()
        return UiProbe.lastFrame
    }

    private fun open(component: Component): FieldRig = FieldRig(component) { component.imgui(it) }.also { rig ->
        every { rig.engine.assetsManager.paths } returns paths
        UiProbe.active = true
    }

    private fun List<UiItem>.keyed(key: String) = filter { it.node.matchesKey(key) }

    @Test
    fun AMissingFile_IsReported_AndAnotherCanBePicked() {
        val cases = listOf(
            AudioComponent(soundFilePath = MISSING),
            AudioComponent(soundFilePath = File(root, "Assets/Sounds/gone.wav").path),
            RenderComponent(materialPath = MISSING),
            RenderComponent(material = Material(), materialPath = MISSING),
            ParticleEmitter(texturePath = MISSING),
        )
        for (component in cases) {
            val items = open(component).use { it.items() }
            val name = component.javaClass.simpleName
            val problem = items.keyed("asset_ref.problem").singleOrNull()?.node?.text.orEmpty()
            assertTrue(MISSING in problem || "gone.wav" in problem, "$name says: $problem")
            assertTrue(items.keyed("inspector.asset_ref.pick").isNotEmpty(), "$name offers a list")
        }
    }

    @Test
    fun NoFile_IsNotAProblem() {
        for (component in listOf(AudioComponent(), RenderComponent(), ParticleEmitter())) {
            val items = open(component).use { it.items() }
            assertEquals(emptyList<UiItem>(), items.keyed("asset_ref.problem"), component.javaClass.simpleName)
        }
    }

    @Test
    fun PickingASound_ReplacesTheMissingOne() {
        val sound = File(root, "Assets/Sounds/pick_me.wav").apply {
            parentFile.mkdirs()
            writeText("x")
        }
        val source = AudioComponent(soundFilePath = MISSING)
        open(source).use { rig ->
            val list = rig.items().keyed("inspector.asset_ref.pick").first()
            rig.clickAt(list.centerX, list.centerY)
            UiProbe.reveal = UiPath(listOf(UiPath.POPUP, sound.name))
            rig.items()
            UiProbe.reveal = null
            val row = rig.items().single {
                it.scope.firstOrNull()?.matchesKey(UiPath.POPUP) == true && it.shows(sound.name)
            }
            assertTrue(row.visible, "the list was scrolled to the sound: $row")
            rig.clickAt(row.centerX, row.centerY)

            assertEquals(sound, File(source.soundFilePath))
            assertEquals(emptyList<UiItem>(), rig.items().keyed("asset_ref.problem"))
        }
    }

    @Test
    fun PickingNone_ClearsTheModel() {
        val model = `3dModel`(path = File(root, "Assets/Models/crate.glb").path)
        val component = RenderComponent(model = model)
        open(component).use { rig ->
            val session = checkNotNull(EditorViews.session)
            val files = MaterialFiles(session, { root }, { null }, mockk(relaxed = true)).also { it.start() }
            val list = rig.items().keyed("inspector.asset_ref.pick").first()
            rig.clickAt(list.centerX, list.centerY)
            val none = rig.items().keyed("inspector.asset_ref.none").single()
            rig.clickAt(none.centerX, none.centerY)
            assertNull(component.model)

            session.undo()
            assertSame(model, component.model)
            files.close()
        }
    }

    @Test
    fun AMissingRandomClip_IsReported() {
        val items = open(AudioComponent(clips = listOf(MISSING))).use { rig ->
            val header = rig.items().keyed("clips").single()
            rig.clickAt(header.centerX, header.centerY)
            rig.items()
        }
        assertTrue(MISSING in items.keyed("asset_ref.problem").single().node.text)
    }
}
