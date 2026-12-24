package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.pack.PackedGuids
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.material.MaterialSchema
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors

class AssetPathsTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun AssetPaths_RelativizesOnlyPathsInsideTheProject() {
        val root = File(dir, "Game").also { it.mkdirs() }
        val inside = File(root, "Assets/Textures/rock.png").absolutePath
        assertEquals("Assets/Textures/rock.png", AssetPaths.relativize(inside, root))
        assertEquals("Assets/Textures/rock.png", AssetPaths.relativize(File(root, "Assets/../Assets/Textures/rock.png").path, root))
        val outside = File(dir, "Other/rock.png").absolutePath
        assertEquals(outside, AssetPaths.relativize(outside, root))
        assertEquals("assets/models/cube.obj", AssetPaths.relativize("assets/models/cube.obj", root), "already relative")
        assertEquals(inside, AssetPaths.relativize(inside, null), "no project open")
    }

    @Test
    fun AssetPaths_AbsoluteOnlyForFilesThatExistInTheProject() {
        val root = File(dir, "Game")
        val rock = File(root, "Assets/rock.png").also { it.parentFile.mkdirs(); it.writeText("x") }
        assertEquals(rock.absoluteFile.normalize().path, AssetPaths.absolute("Assets/rock.png", root))
        assertEquals(rock.absoluteFile.normalize().path, AssetPaths.absolute("Assets\\rock.png", root))
        assertEquals("idle", AssetPaths.absolute("idle", root), "plain strings are not paths")
        assertEquals("assets/models/cube.obj", AssetPaths.absolute("assets/models/cube.obj", root), "engine paths keep working")
        assertEquals("C:\\elsewhere\\a.png", AssetPaths.absolute("C:\\elsewhere\\a.png", root))
    }

    @Test
    fun AssetPaths_IsAbsoluteRecognisesWindowsAndUnixForms() {
        listOf("C:\\a\\b.png", "c:/a/b.png", "/home/a.png", "\\\\server\\share\\a.png").forEach { assertTrue(AssetPaths.isAbsolute(it), it) }
        listOf("Assets/a.png", "a.png", "..\\a.png", "").forEach { assertFalse(AssetPaths.isAbsolute(it), it) }
    }

    @Test
    fun AssetPaths_RewriteTouchesPathKeysOnlyAndRecursesIntoObjectsAndLists() {
        val json = Json.parseToJsonElement(
            """{"name":"C:/p/x.png","children":[{"components":[{"path":"C:/p/m.obj","clips":["C:/p/a.ogg","C:/p/b.ogg"]}]}],
               "skyTexture":{"filePath":"C:/p/sky.png","width":2}}"""
        )
        val out = AssetPaths.rewrite(json) { it.removePrefix("C:/p/") }.jsonObject
        assertEquals("C:/p/x.png", out["name"].orFail().jsonPrimitive.content, "not a path key")
        val c = out["children"].orFail().jsonArray[0].jsonObject["components"].orFail().jsonArray[0].jsonObject
        assertEquals("m.obj", c["path"].orFail().jsonPrimitive.content)
        assertEquals(listOf("a.ogg", "b.ogg"), c["clips"].orFail().jsonArray.map { it.jsonPrimitive.content })
        assertEquals("sky.png", out["skyTexture"].orFail().jsonObject["filePath"].orFail().jsonPrimitive.content)
        assertEquals(2, out["skyTexture"].orFail().jsonObject["width"].orFail().jsonPrimitive.content.toInt())
    }

    @Test
    fun AssetPaths_ReadsProjectFilesThroughRelativePaths() {
        val root = File(dir, "Game")
        File(root, "Configs/skater.json").also { it.parentFile.mkdirs(); it.writeText("{}") }
        val paths = AssetPaths().apply { projectRoot = root }
        assertEquals("{}", paths.readText("Configs/skater.json"))
        assertNull(paths.readText("Configs/missing.json"))
        assertEquals(File(root, "Configs/skater.json").absoluteFile.normalize().path, paths.localPath("Configs/skater.json"))
    }

    /** Every kind of saved reference, pointing at real files inside [root]. */
    private fun files(root: File): Map<String, File> = listOf(
        "model" to "Assets/Models/board.obj",
        "grip" to "Assets/Textures/grip.png",
        "sky" to "Assets/Textures/sky.png",
        "spark" to "Assets/Textures/spark.png",
        "song" to "Assets/Music/song.ogg",
        "sfx" to "Assets/Sounds/pop.wav",
        "clip" to "Assets/Animations/idle.fbx",
        "controller" to "Assets/Controllers/skater.controller.json",
        "material" to "Assets/Materials/rock.skmat",
        "script" to "Scripts/spin.kts",
    ).associate { (k, rel) -> k to File(root, rel).also { it.parentFile.mkdirs(); it.writeText(k) } }

    private fun scene(f: Map<String, File>): Scene {
        val p = { key: String -> f.getValue(key).absolutePath }
        val board = GameObject("Board")
            .addComponent(RenderComponent(`3dModel`(p("model")), Material(baseColorTexture = Texture(filePath = p("grip"))), materialPath = p("material")))
            .addComponent(Animator(mutableListOf(Animation("idle", duration = 1f, path = p("clip")))).apply { controllerPath = p("controller") })
            .addComponent(AudioComponent(soundFilePath = p("song")).apply { clips = listOf(p("sfx")) })
            .addComponent(ScriptComponent(path = p("script")))
            .addComponent(ParticleEmitter().apply { texturePath = p("spark") })
        val paint = Material(baseColorTexture = Texture(filePath = p("grip")))
        board.addChild(GameObject("Decal").addComponent(RenderComponent(material = paint)))
        return Scene("Main").apply {
            addComponent(EnvironmentComponent(skyTexture = Texture(filePath = p("sky"))))
            addChild(board)
        }
    }

    @Test
    fun SavedScene_SurvivesMovingTheProjectFolder() {
        val before = File(dir, "Before/Game")
        val f = files(before)
        MaterialAsset(
            name = "Rock",
            params = mapOf(MaterialSchema.Companion.Param.BASE_COLOR to listOf(0.2f, 0.4f, 0.6f, 1f)),
            textures = mapOf(MaterialSchema.Companion.Tex.BASE_COLOR to "Assets/Textures/grip.png"),
        ).save(f.getValue("material"))

        val saved = Serializer(AssetPaths().apply { projectRoot = before }).encodeFile(FileKind.SCENE, scene(f))
        assertFalse(saved.contains(before.absolutePath.replace("\\", "\\\\")), "no absolute project paths in the saved scene")
        File(before, "Scenes/Main.scene").also { it.parentFile.mkdirs() }.writeText(saved)

        val after = File(dir, "Moved/Somewhere/Game")
        before.copyRecursively(after)
        before.parentFile.deleteRecursively()

        val paths = AssetPaths().apply { projectRoot = after }
        val loaded = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, File(after, "Scenes/Main.scene").readText())
        val inAfter = { path: String? ->
            assertNotNull(path)
            val file = File(path.orFail())
            assertTrue(file.isAbsolute && file.isFile && file.startsWith(after.absoluteFile), "$path is not a file in the moved project")
        }
        val board = loaded.children.single()
        val render = board.requireComponent<RenderComponent>()
        inAfter(render.model?.path)
        inAfter(render.materialPath)
        inAfter(board.children.single().requireComponent<RenderComponent>().material?.baseColorTexture?.filePath)
        val animator = board.requireComponent<Animator>()
        inAfter(animator.controllerPath); inAfter(animator.animations.single().path)
        val audio = board.requireComponent<AudioComponent>()
        inAfter(audio.soundFilePath); audio.clips.forEach(inAfter)
        inAfter(board.requireComponent<ScriptComponent>().path)
        inAfter(board.requireComponent<ParticleEmitter>().texturePath)
        inAfter(loaded.requireComponent<EnvironmentComponent>().skyTexture?.filePath)

        assertNull(render.resolveMaterialAsset(paths::readText) { Texture(filePath = paths.absolute(it)) })
        inAfter(render.material?.baseColorTexture?.filePath)
        assertEquals(0.4f, render.material.orFail().baseColor.y, 1e-6f)
        assertEquals("controller", paths.readText(animator.controllerPath.orFail()))
    }

    @Test
    fun SavedScene_JsonStillParsesWithoutAProject() {
        val root = File(dir, "Game")
        val f = files(root)
        val saved = Serializer(AssetPaths().apply { projectRoot = root }).encodeFile(FileKind.SCENE, scene(f))
        val loaded = Serializer().decodeFile<Scene>(FileKind.SCENE, saved)
        val board = loaded.children.single()
        val guid = requireNotNull(AssetMeta.read(f.getValue("model"))) { "no model .meta" }.guid.value
        assertEquals(guid, board.getComponent<RenderComponent>()?.model?.path, "saved by GUID, unresolved")
        val scriptGuid = requireNotNull(AssetMeta.read(f.getValue("script"))) { "no script .meta" }.guid.value
        assertEquals(scriptGuid, board.getComponent<ScriptComponent>()?.path, "scripts too")
        val sparkGuid = requireNotNull(AssetMeta.read(f.getValue("spark"))) { "no texture .meta" }.guid.value
        assertEquals(sparkGuid, board.getComponent<ParticleEmitter>()?.texturePath, "textures too (GUI-58)")
        val songGuid = requireNotNull(AssetMeta.read(f.getValue("song"))) { "no sound .meta" }.guid.value
        assertEquals(songGuid, board.getComponent<AudioComponent>()?.soundFilePath, "sounds too (AUD-37)")
        val element = Json.parseToJsonElement(saved)
        assertTrue(element is JsonObject)
    }

    private fun boardScene(model: File) = Scene("Main").apply {
        addChild(GameObject("Board").addComponent(RenderComponent(`3dModel`(model.absolutePath))))
    }

    private fun Scene.modelPath(): String? = children.single().getComponent<RenderComponent>()?.model?.path

    @Test
    fun SavedScene_ModelGuid_CreatesAMissingSidecar_EngineModelsStayReferences() {
        val root = File(dir, "Game")
        val board = files(root).getValue("model")
        assertNull(AssetMeta.read(board))
        val paths = AssetPaths().apply { projectRoot = root }
        val scene = boardScene(board).apply {
            addChild(GameObject("Cube").addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE))))
        }
        val saved = Json.parseToJsonElement(Serializer(paths).encodeFile(FileKind.SCENE, scene)).toString()
        val guid = AssetMeta.read(board)?.guid?.value
        assertNotNull(guid, "saving gave the model a sidecar")
        assertTrue(saved.contains("\"$guid\""))
        assertTrue(saved.contains("\"${EngineDefaults.Models.CUBE}\""), saved)
    }

    @Test
    fun LoadedScene_ModelRenamedWhileOpen_SavesTheGuidItWasLoadedWith() {
        val root = File(dir, "Game")
        val board = files(root).getValue("model")
        val paths = AssetPaths().apply { projectRoot = root }
        val file = File(root, "Scenes/Main.scene").apply { parentFile.mkdirs() }
        file.writeText(Serializer(paths).encodeFile(FileKind.SCENE, boardScene(board)))
        val open = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, file.readText())
        val guid = requireNotNull(AssetMeta.read(board)) { "no .meta for $board" }.guid

        val renamed = File(board.parentFile, "deck.obj")
        assertTrue(board.renameTo(renamed) && AssetMeta.sidecarOf(board).renameTo(AssetMeta.sidecarOf(renamed)))
        file.writeText(Serializer(paths).encodeFile(FileKind.SCENE, open))

        assertTrue(file.readText().contains("\"${guid.value}\""), "the stale path is saved as the GUID it came from")
        val reopened = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, file.readText())
        assertEquals(renamed.absoluteFile.normalize().path, reopened.modelPath(), "found at its new path")
    }

    @Test
    fun SavedScene_MissingModel_NeverGetsTheGuidOfAFileAnotherProjectOrGameLoaded() {
        val relative = "Assets/Models/${dir.name}.glb"
        val gameGuid = AssetId.generate()
        val table = mapOf(gameGuid.value to relative)
        val pack = mockk<AssetsResolver> {
            every { initialized } returns true
            every { find(any()) } returns null
            every { find(PackedGuids.PACK_PATH) } returns mockk()
            every { resolveBytes(PackedGuids.PACK_PATH) } returns PackedGuids.encode(table)
        }
        val game = AssetPaths().apply { this.pack = pack }
        assertEquals(relative, game.resolveReference(gameGuid.value))

        val paths = AssetPaths().apply { projectRoot = File(dir, "Game").also { it.mkdirs() } }
        val saved = Serializer(paths).encodeFile(FileKind.SCENE, boardScene(File(paths.projectRoot, relative)))
        val reopened = Serializer(paths).decodeFile<Scene>(FileKind.SCENE, saved)

        assertEquals(relative, reopened.modelPath())
        val again = Serializer(paths).encodeFile(FileKind.SCENE, reopened)
        assertEquals(Json.parseToJsonElement(saved), Json.parseToJsonElement(again))
    }

    @Test
    fun ExportedGame_ResolvesTheModelGuid_ThroughThePacksTable() {
        val projectDir = File(dir, "Game").also { ProjectLayout.create(it) }
        val model = File(ProjectLayout.assetsDir(projectDir), "Models/board.obj").apply { parentFile.mkdirs() }
        model.writeText("v 0 0 0\n")
        val paths = AssetPaths().apply { projectRoot = projectDir.absoluteFile }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene")
        sceneFile.writeText(Serializer(paths).encodeFile(FileKind.SCENE, boardScene(model)))
        val projectFile = File(projectDir, "Game.skateproject").apply { writeText("{}") }
        val project = Project(
            name = "Game", projectPath = projectFile.absolutePath,
            defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath),
        )
        val out = File(dir, "out")
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"))
        assertTrue(packer.pack(project, outputDir = out))
        projectDir.renameTo(File(dir, "Hidden"))

        val bin = File(out, AssetsPacker.BIN_FILE).readBytes()
        val headerSize = ByteBuffer.wrap(bin.copyOfRange(0, Int.SIZE_BYTES)).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, headerSize).toString(Charsets.UTF_8))
        val game = AssetPaths().apply {
            pack = AssetsResolver(Serializer(), LoggerService()).apply { initialize(atlas, bin, headerSize) }
            engineDefaults = EngineDefaultResolver(File(dir, "no-engine"))
        }
        val text = game.readText("Scenes/Main.scene") ?: error("scene not packed: ${atlas.values.flatten()}")
        assertEquals("Assets/Models/board.obj", Serializer(game).decodeFile<Scene>(FileKind.SCENE, text).modelPath())
        assertNotNull(game.readBytes("Assets/Models/board.obj"), "the model named only by GUID is packed")
        val guid = requireNotNull(AssetMeta.read(File(dir, "Hidden/Assets/Models/board.obj"))) { "no .meta" }.guid.value
        assertEquals("v 0 0 0\n", game.readText(guid), "a GUID reads the packed file it names")
        assertNull(game.readBytes(AssetId.generate().value), "an unknown GUID reads nothing")
    }

    @Test
    fun ReadBytes_ModelGuid_ReadsTheFileItsSidecarNames() {
        val root = File(dir, "Game")
        val board = files(root).getValue("model")
        val paths = AssetPaths().apply { projectRoot = root }
        Serializer(paths).encodeFile(FileKind.SCENE, boardScene(board))
        val guid = requireNotNull(AssetMeta.read(board)) { "no .meta for $board" }.guid.value
        assertArrayEquals(board.readBytes(), paths.readBytes(guid))
        assertNull(paths.readBytes(AssetId.generate().value))
    }

    @Test
    fun SavedScene_ReadsEachSidecarOnce_AndTheNextSaveSeesAChangedOne() {
        val root = File(dir, "Game")
        val ice = File(root, "Assets/ice.skmat").also { it.parentFile.mkdirs(); it.writeText("{}") }
        val mesh = File(root, "Assets/rock.glb").also { it.writeText("x") }
        val reads = ArrayList<String>()
        val paths = AssetPaths().apply {
            projectRoot = root
            val read = readGuid
            readGuid = { file -> read(file).also { reads += file.name } }
        }
        val objects = listOf(ice.path, "Assets/ice.skmat", ice.path).joinToString { path ->
            """{"materialPath": ${JsonPrimitive(path)}, "path": "Assets/rock.glb", "meshRef": "Assets/rock.glb"}"""
        }
        val scene = Json.parseToJsonElement("[$objects]")
        fun savedMaterials() = paths.referenceJson(scene).jsonArray
            .map { it.jsonObject.getValue("materialPath").jsonPrimitive.content }.toSet()

        val first = AssetMeta.readOrCreate(ice).guid.value
        assertEquals(setOf(first), savedMaterials())
        assertEquals(listOf(ice.name, mesh.name), reads.sorted())

        val sidecar = AssetMeta.sidecarOf(ice)
        val modified = sidecar.lastModified()
        val changed = AssetId.generate().value
        sidecar.writeText(sidecar.readText().replace(first, changed))
        sidecar.setLastModified(modified)
        assertEquals(setOf(changed), savedMaterials(), "same size and time as before")
    }

    @Test
    fun GuidReference_NewFileOnSeveralThreads_GivesEachTheGuidOfItsSidecar() {
        val root = File(dir, "Game")
        val files = (0 until 200).map { i ->
            File(root, "Assets/Scripts/s$i.lua").also { it.parentFile.mkdirs(); it.writeText("x") }
        }
        val paths = AssetPaths().apply { projectRoot = root }
        val registry = AssetRegistry(root)
        val readers = listOf<(File) -> String>(
            { paths.guidReference(it.path) },
            { paths.guidReference(it.path) },
            { registry.register(it).value },
        )
        val pool = Executors.newFixedThreadPool(readers.size)
        try {
            files.forEach { file ->
                val together = CyclicBarrier(readers.size)
                val reads = readers.map { read ->
                    pool.submit<String> {
                        together.await()
                        read(file)
                    }
                }
                val given = reads.map { it.get() }
                val saved = requireNotNull(AssetMeta.read(file)) { "no .meta for $file" }.guid.value
                assertEquals(List(readers.size) { saved }, given, file.name)
            }
        } finally {
            pool.shutdownNow()
        }
    }
}

private inline fun <reified T : Component> GameObject.requireComponent(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
