package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.fracture.FractureAssetSource
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.navigation.NavFormat
import com.pafoid.skate.engine.assets.navigation.NavFormatTest
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GuidFieldRenameTest {
    @TempDir
    lateinit var dir: File

    private val root by lazy { File(dir, "Game").absoluteFile.also { ProjectLayout.create(it) } }
    private val paths by lazy { newPaths() }

    private fun newPaths() = AssetPaths().apply {
        projectRoot = root
        engineDefaults = EngineDefaultResolver()
    }

    @BeforeEach
    @AfterEach
    fun resetCaches() {
        NavAssets.clear()
        AiProfiles.clear()
        FractureAssets.source = FractureAssetSource.NONE
    }

    private fun file(path: String): File = File(root, path).also { it.parentFile.mkdirs() }

    private fun guidOf(file: File): String = requireNotNull(AssetMeta.read(file)) { "$file has no sidecar" }.guid.value

    private inline fun <reified T : Component> reopenedAfterRename(component: T, from: File, to: File): T {
        val scene = Scene("Main").apply { addChild(GameObject("Owner").addComponent(component)) }
        val text = Serializer(paths).encodeFile(FileKind.SCENE, scene)
        assertTrue("\"${guidOf(from)}\"" in text, "saved as the file's GUID: $text")
        assertFalse(from.name in text, text)
        assertTrue(AssetRegistry(root).also { it.scan() }.move(from, to))
        val reopened = Serializer(newPaths()).decodeFile<Scene>(FileKind.SCENE, text).children.single()
        return requireNotNull(reopened.getComponent<T>())
    }

    @Test
    fun Fracture_RenamedFile_ReopenedSceneStillShatters() {
        val from = file("Assets/Models/crate.skfracture").apply { writeText(FractureFormat.encode(FractureData())) }
        val to = file("Assets/Models/Broken/box.skfracture")

        val reopened = reopenedAfterRename(DestructibleComponent(fracture = from.path), from, to)

        assertEquals(guidOf(to), reopened.fracture)
        FractureAssets.source = FractureAssetSource.forRegistry(AssetRegistry(root))
        assertNotNull(FractureAssets.get(reopened.fracture), FractureAssets.failure(reopened.fracture))
    }

    @Test
    fun NavData_RenamedFile_ReopenedSceneStillHasItsGrid() {
        val from = file("Scenes/Main.nav").also { NavFormat.write(it, NavFormatTest.grid()) }
        val to = file("Scenes/Arena.nav")

        val reopened = reopenedAfterRename(NavigationComponent(navData = from.path), from, to)

        assertEquals(guidOf(to), reopened.navData)
        val grid = requireNotNull(NavAssets.get(reopened.navData, newPaths()))
        NavFormatTest.assertSameGrid(NavFormatTest.grid(), grid)
    }

    @Test
    fun TuningAsset_RenamedFile_ReopenedSceneStillPlaysTheProfile() {
        val profile = AiProfile(preferredRange = 12f)
        val from = file("Assets/Data/AI/shooter.aiprofile").apply { writeText(profile.encode()) }
        val to = file("Assets/Data/AI/Enemies/sniper.aiprofile")

        val reopened = reopenedAfterRename(AiComponent(tuningAsset = from.path), from, to)

        assertEquals(guidOf(to), reopened.tuningAsset)
        assertEquals(profile, AiProfiles.get(reopened.tuningAsset, newPaths()))
    }

    @Test
    fun PathOf_FollowsARename_AndADeletedFileThatComesBack() {
        val from = file("Assets/Data/a.aiprofile").apply { writeText("{}") }
        val guid = paths.guidReference(from.path)
        assertEquals("Assets/Data/a.aiprofile", paths.pathOf(guid))

        val to = file("Assets/Data/b.aiprofile")
        assertTrue(AssetRegistry(root).also { it.scan() }.move(from, to))
        assertEquals("Assets/Data/b.aiprofile", paths.pathOf(guid))

        val sidecar = AssetMeta.sidecarOf(to)
        val saved = sidecar.readText()
        assertTrue(to.delete() && sidecar.delete())
        repeat(3) { assertNull(paths.pathOf(guid)) }
        to.writeText("{}")
        sidecar.writeText(saved)
        assertEquals("Assets/Data/b.aiprofile", paths.pathOf(guid))
    }

    @Test
    fun PathOf_AnotherFileAtADeletedFilesPath_IsNotTheDeletedOne() {
        val file = file("Assets/Data/a.aiprofile").apply { writeText("{}") }
        val guid = paths.guidReference(file.path)
        assertNotNull(paths.pathOf(guid))
        assertTrue(file.delete() && AssetMeta.sidecarOf(file).delete())
        assertNull(paths.pathOf(guid))

        file.writeText("{}")
        val other = paths.guidReference(file.path)

        assertNull(paths.pathOf(guid))
        assertEquals("Assets/Data/a.aiprofile", paths.pathOf(other))
    }

    @Test
    fun GuidReference_KeepsGuidsEngineDefaultsAndUnknownFiles() {
        val model = file("Assets/Models/rock.obj").apply { writeText("v 0 0 0\n") }
        val guid = paths.guidReference(model.path)

        assertEquals(guidOf(model), guid)
        assertEquals(guid, paths.guidReference("Assets/Models/rock.obj"))
        listOf(guid, "engine:Models/cube.obj", "Assets/Models/gone.obj", "").forEach {
            assertEquals(it, paths.guidReference(it))
        }
    }

    @Test
    fun ShownJson_NamesTheFile_AndEditedJsonTakesItBack() {
        val nav = file("Scenes/Main.nav").apply { writeText("x") }
        val guid = paths.guidReference(nav.path)
        val held = Json.parseToJsonElement("""{"navData":"$guid","size":1}""")

        val shown = paths.shownJson(held) as JsonObject

        assertEquals("Scenes/Main.nav", shown.getValue("navData").jsonPrimitive.content)
        assertEquals(held, paths.editedJson(shown))
    }
}
