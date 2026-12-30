package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.meshColliderFromModel
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.ecs.systems.PrefabFileResolver
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * `MeshCollider3D.meshRef` and `DestructibleComponent.brokenPrefab` are saved as GUIDs, so renaming their files keeps
 * a scene working.
 */
class PhysicsAssetRenameTest {
    @TempDir
    lateinit var root: File

    private val model by lazy {
        File(root, "Assets/Models/rock.obj").apply { parentFile.mkdirs(); writeText("v 0 0 0\n") }
    }
    private val prefab by lazy {
        File(root, "Assets/Prefabs/crate_broken.prefab").also { file ->
            val serializer = Serializer()
            val broken = GameObject("CrateBroken").addComponent(Transform())
            PrefabStore(serializer).save(PrefabService(serializer).createAsset("crate_broken", broken), file)
        }
    }
    private val paths by lazy { AssetPaths().apply { projectRoot = root } }
    private val sceneFile by lazy { File(root, "Scenes/Main.scene").apply { parentFile.mkdirs() } }

    @AfterEach
    fun resetMeshes() {
        CollisionMeshes.source = CollisionMeshSource.NONE
    }

    /** Values as the inspector's picker and drops write them: an absolute model path, an absolute prefab path. */
    private fun crateScene(meshRef: String = model.absolutePath) = Scene("Main").apply {
        addChild(
            GameObject("Crate")
                .addComponent(Transform())
                .addComponent(MeshCollider3D(emptyList(), emptyList(), Vector3f(), meshRef))
                .addComponent(DestructibleComponent(mode = DestructionMode.SWAP, brokenPrefab = prefab.absolutePath)),
        )
    }

    private fun save(scene: Scene) = sceneFile.writeText(Serializer(paths).encodeFile(FileKind.SCENE, scene))

    private fun load(): GameObject =
        Serializer(paths).decodeFile<Scene>(FileKind.SCENE, sceneFile.readText()).children.single()

    private fun guidOf(file: File): String = requireNotNull(AssetMeta.read(file)) { "$file has no sidecar" }.guid.value

    private inline fun <reified T : Component> GameObject.component(): T =
        requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

    private fun File.normalized(): String = absoluteFile.normalize().path

    @Test
    fun SavedScene_StoresTheMeshAndBrokenPrefabGuids_NotTheirPaths() {
        save(crateScene())
        val text = sceneFile.readText()

        assertTrue(text.contains("\"${guidOf(model)}\""), "meshRef is saved as the model's GUID")
        assertTrue(text.contains("\"${guidOf(prefab)}\""), "brokenPrefab is saved as the prefab's GUID")
        assertFalse(text.contains("rock.obj"), text)
        assertFalse(text.contains("crate_broken.prefab"), text)
    }

    @Test
    fun RenamedModelAndPrefab_ReopenedScene_StillFindsBoth() {
        save(crateScene())
        val registry = AssetRegistry(root).also { it.scan() }
        val renamedModel = File(root, "Assets/Models/Rocks/boulder.obj")
        val renamedPrefab = File(root, "Assets/Prefabs/Broken/crate_pieces.prefab")
        assertTrue(registry.move(model, renamedModel) && registry.move(prefab, renamedPrefab))

        val crate = load()
        assertEquals(guidOf(renamedModel), crate.component<MeshCollider3D>().meshRef, "meshRef stays a GUID in memory")
        val read = mutableListOf<String>()
        val corners = listOf(Vector3f(), Vector3f(1f, 0f, 0f), Vector3f(0f, 0f, 1f))
        val triangle = ColliderShape.TriangleMesh(corners, listOf(0, 1, 2))
        CollisionMeshes.source = ModelCollisionMeshSource(registry::resolve, paths::localPath) { path ->
            read += path
            triangle
        }
        val shape = crate.component<MeshCollider3D>().toShapeOrNull()
        assertNotNull(shape, "the collider builds from the renamed model")
        assertEquals(renamedModel.normalized(), File(read.single()).normalized())

        val brokenPrefab = crate.component<DestructibleComponent>().brokenPrefab
        assertEquals(renamedPrefab.normalized(), File(brokenPrefab).normalized(), "brokenPrefab follows the rename")
        val swapped = PrefabFileResolver(Serializer(paths), paths::localPath, {}).instantiate(brokenPrefab)
        assertEquals("CrateBroken", swapped?.name, "the broken prefab instantiates from its new path")
    }

    @Test
    fun BrokenPrefabRenamedWhileOpen_SavesTheGuidItWasLoadedWith() {
        save(crateScene())
        val open = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())
        val guid = guidOf(prefab)
        assertTrue(AssetRegistry(root).also { it.scan() }.move(prefab, File(prefab.parentFile, "renamed.prefab")))

        save(open)

        assertTrue(sceneFile.readText().contains("\"$guid\""), "the stale path is saved as the GUID it came from")
        val reopened = load().component<DestructibleComponent>().brokenPrefab
        assertEquals(File(prefab.parentFile, "renamed.prefab").normalized(), File(reopened).normalized())
    }

    @Test
    fun MeshRef_GuidOrRelativePath_SavesTheGuid_UnknownValuesStay() {
        val guid = guidOf(model.also { AssetRegistry(root).scan() })
        save(Scene("Main").apply {
            addChild(GameObject("ByGuid").addComponent(meshColliderFromModel(guid)))
            addChild(GameObject("ByPath").addComponent(meshColliderFromModel("Assets/Models/rock.obj")))
            addChild(GameObject("Missing").addComponent(meshColliderFromModel("Assets/Models/gone.obj")))
            addChild(GameObject("Inline").addComponent(MeshCollider3D()))
        })

        val loaded = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, sceneFile.readText())
        val refs = loaded.children.associate { it.name to it.component<MeshCollider3D>().meshRef }
        val expected = mapOf(
            "ByGuid" to guid, "ByPath" to guid, "Missing" to "Assets/Models/gone.obj", "Inline" to null,
        )
        assertEquals(expected, refs)
    }
}
