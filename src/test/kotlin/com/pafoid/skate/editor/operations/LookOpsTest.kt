package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.render.DrawDistance
import com.pafoid.skate.editor.commands.render.WeatherLook
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.getAllComponents
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.post.PostProcessComponent
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.post.PostProcessParam
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LookOpsTest {
    private val dir = createTempDirectory("skate-look-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Look", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private val OpResult.changed: Boolean
        get() = (((this as? OpResult.Ok)?.data as? JsonObject)?.get("changed") as? JsonPrimitive)?.booleanOrNull == true

    private fun ok(op: Operation<*>, args: String): OpResult = call(op, args).also { assertTrue(it is OpResult.Ok, "${op.id} $args: $it") }

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private inline fun <reified T : Component> first(): Triple<Scene, String, GameObject> =
        firstWhere(T::class.simpleName.orEmpty()) { it.getComponent<T>() != null }

    private fun firstWhere(what: String, has: (GameObject) -> Boolean): Triple<Scene, String, GameObject> {
        for (scene in session.scenes) {
            fun walk(go: GameObject, prefix: String): Triple<Scene, String, GameObject>? {
                val path = if (prefix.isEmpty()) go.name else "$prefix/${go.name}"
                if (has(go) && session.entity(scene, path) === go) return Triple(scene, path, go)
                return go.children.firstNotNullOfOrNull { walk(it, path) }
            }
            scene.children.firstNotNullOfOrNull { walk(it, "") }?.let { return it }
        }
        error("no entity with $what in ${session.scenes.map { it.name }}")
    }

    private fun quote(s: String) = JsonPrimitive(s).toString()

    @Test
    fun MaterialOverride_EditSaveUnlinkLoadRemove_EachUndoable() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        if (rc.material != null) ok(MaterialOps.assign, """{$target, "kind": "removeOverride"}""")
        assertTrue(failed(MaterialOps.edit, """{$target, "values": {"metallic": 0.9}}""").contains("override"))

        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "override"}""").changed)
        val override = rc.requiredMaterial
        assertTrue(ok(MaterialOps.edit, """{$target, "values": {"metallic": 0.9, "baseColor": [1, 0, 0, 1], "alphaMode": "mask"}}""").changed)
        assertEquals(0.9f, override.metallicFactor)
        assertEquals(Vector4f(1f, 0f, 0f, 1f), override.baseColor)
        assertFalse(ok(MaterialOps.edit, """{$target, "values": {"metallic": 0.9}}""").changed, "same value: no history entry")
        assertTrue(session.undo())
        assertEquals(Vector4f(1f), override.baseColor, "undo restores the colour")
        assertTrue(session.redo())
        assertTrue(failed(MaterialOps.edit, """{$target, "values": {"shine": 1}}""").contains("shine"))

        val data = ok(MaterialOps.save, """{$target, "path": "Assets/Materials/Red.skmat"}""") as OpResult.Ok
        val file = File(projectFile.parentFile, "Assets/Materials/Red.skmat")
        assertTrue(file.isFile, "written: $data")
        assertEquals(0.9f, MaterialAsset.load(file).params["metallicFactor"]?.single())
        assertEquals(file.absolutePath, rc.materialPath, "Save As links the override")

        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "unlink"}""").changed)
        assertNull(rc.materialPath)
        assertSame(override, rc.material, "unlink keeps the values")
        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "load", "path": "Assets/Materials/Red.skmat"}""").changed)
        assertNotSame(override, rc.material)
        assertEquals(0.9f, rc.requiredMaterial.metallicFactor)
        assertTrue(failed(MaterialOps.assign, """{$target, "kind": "load", "path": "Assets/Materials/Missing.skmat"}""").contains("Missing.skmat"))

        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "removeOverride"}""").changed)
        assertNull(rc.material)
        assertTrue(session.undo())
        assertNotNull(rc.material)
        assertTrue(failed(MaterialOps.assign, """{$target, "kind": "paint"}""").contains("kind"))
    }

    @Test
    fun ComponentSet_Material_SetsItsFields_AndUndoBringsTheSameMaterialBack() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        if (rc.material == null) ok(MaterialOps.assign, """{$target, "kind": "override"}""")
        val before = rc.requiredMaterial
        val fields = """{"material": {"metallicFactor": 0.7, "baseColor": {"x": 0, "y": 1, "z": 0, "w": 1}, "alphaMode": "MASK",
            "normalMap": {"filePath": "${EngineDefaults.Textures.ASPHALT}"}}}"""

        assertTrue(ok(ComponentOps.set, """{$target, "component": "RenderComponent", "fields": $fields}""").changed)

        val after = rc.requiredMaterial
        assertEquals(0.7f, after.metallicFactor)
        assertEquals(Vector4f(0f, 1f, 0f, 1f), after.baseColor)
        assertEquals(AlphaMode.MASK, after.alphaMode)
        assertTrue(File(after.normalMap?.filePath.orEmpty()).isFile, "resolved: ${after.normalMap?.filePath}")
        assertFalse(ok(ComponentOps.set, """{$target, "component": "RenderComponent", "fields": $fields}""").changed)
        assertTrue(session.undo())
        assertSame(before, rc.material, "earlier material edits still undo on it")
        assertTrue(session.redo())
        assertEquals(0.7f, rc.requiredMaterial.metallicFactor)
        assertTrue(session.undo())
    }

    @Test
    fun MaterialEdit_LinkedMaterial_WritesItsFile_ForEveryLinkedEntity_AndUndoRestoresIt() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        val relative = "Assets/Materials/Shared.skmat"
        val file = File(projectFile.parentFile, relative)
        val saved = """{"name": "Shared paint", "params": {"roughnessFactor": [0.2]}}"""
        ok(MaterialOps.saveFile, """{"file": "$relative", "material": $saved}""")
        val original = file.readText()
        val twinRender = RenderComponent(material = Material(), materialPath = file.absolutePath)
        val twin = GameObject("Twin").addComponent(twinRender)
        scene.addChild(twin)
        ok(MaterialOps.assign, """{$target, "kind": "load", "path": "$relative"}""")
        val red = """{$target, "values": {"baseColor": [1, 0, 0, 1]}}"""

        val answer = (ok(MaterialOps.edit, red) as OpResult.Ok).data as JsonObject

        assertEquals(JsonObject(mapOf("changed" to JsonPrimitive(true), "file" to JsonPrimitive(relative))), answer)
        val written = MaterialAsset.load(file)
        assertEquals("Shared paint", written.name)
        assertEquals(listOf(1f, 0f, 0f, 1f), written.params["baseColor"])
        assertEquals(0.2f, written.params["roughnessFactor"]?.single(), "the other values stay")
        for (linked in listOf(rc, twinRender)) {
            assertEquals(Vector4f(1f, 0f, 0f, 1f), linked.requiredMaterial.baseColor)
        }
        assertFalse(ok(MaterialOps.edit, red).changed)

        assertTrue(session.undo())
        assertEquals(original, file.readText())
        assertEquals(Vector4f(1f), rc.requiredMaterial.baseColor)

        assertTrue(file.delete())
        assertTrue("Shared.skmat" in failed(MaterialOps.edit, red))
        ok(MaterialOps.assign, """{$target, "kind": "unlink"}""")
        assertTrue(ok(MaterialOps.edit, red).changed)
        assertEquals(Vector4f(1f, 0f, 0f, 1f), rc.requiredMaterial.baseColor)
        assertFalse(file.exists(), "an unlinked edit writes no file")
        scene.removeChild(twin)
    }

    @Test
    fun MaterialAssign_EngineMaterial_LoadsAndLinks_AsAnEngineReference() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        val paths = session.engine.assetsManager.paths
        val rock = EngineDefaults.Materials.ROCK
        val expected = MaterialAsset.load(File(paths.absolute(rock)))

        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "load", "path": "$rock"}""").changed)
        assertEquals(expected.surface, rc.requiredMaterial.surface)
        assertEquals(rock, paths.relativize(rc.materialPath.orEmpty()), "saved as the engine reference")

        ok(MaterialOps.assign, """{$target, "kind": "unlink"}""")
        assertTrue(ok(MaterialOps.assign, """{$target, "kind": "link", "path": "$rock"}""").changed)
        assertEquals(rock, paths.relativize(rc.materialPath.orEmpty()))
        val unknown = "engine:Materials/no.skmat"
        for (kind in listOf("load", "link")) {
            val missing = failed(MaterialOps.assign, """{$target, "kind": "$kind", "path": "$unknown"}""")
            assertTrue(unknown in missing, missing)
        }
        val readOnly = failed(MaterialOps.save, """{$target}""")
        assertTrue("path" in readOnly, readOnly)
        val refused = failed(MaterialOps.edit, """{$target, "values": {"metallic": 0.3}}""")
        assertTrue(rock in refused && "material.save" in refused && "unlink" in refused, refused)
        assertEquals(expected, MaterialAsset.load(File(paths.absolute(rock))), "the engine's file is untouched")
        ok(MaterialOps.assign, """{$target, "kind": "unlink"}""")
    }

    @Test
    fun MaterialEdit_Transmission_AuthorsGlassOnlyWithBlend() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        if (rc.material == null) ok(MaterialOps.assign, """{$target, "kind": "override"}""")
        ok(MaterialOps.edit, """{$target, "values": {"alphaMode": "opaque", "transmission": 0}}""")

        val notBlend = failed(MaterialOps.edit, """{$target, "values": {"transmission": 0.8}}""")
        assertTrue(notBlend.contains("BLEND"), notBlend)
        assertEquals(0f, rc.requiredMaterial.transmission, "a refused edit changes nothing")
        val outOfRange = failed(MaterialOps.edit, """{$target, "values": {"alphaMode": "blend", "transmission": 2}}""")
        assertTrue(outOfRange.contains("between 0 and 1"), outOfRange)

        assertTrue(ok(MaterialOps.edit, """{$target, "values": {"alphaMode": "blend", "transmission": 0.8}}""").changed)
        assertEquals(AlphaMode.BLEND, rc.requiredMaterial.alphaMode)
        assertEquals(0.8f, rc.requiredMaterial.transmission)
        assertTrue(session.undo())
        assertEquals(0f, rc.requiredMaterial.transmission, "undo restores it")
        assertTrue(session.redo())
        ok(MaterialOps.save, """{$target, "path": "Assets/Materials/Glass.skmat"}""")
        val saved = MaterialAsset.load(File(projectFile.parentFile, "Assets/Materials/Glass.skmat"))
        assertEquals(0.8f, saved.params["transmission"]?.single())
    }

    @Test
    fun MaterialFile_TexturePaths_AreSavedAsGuids_EngineTexturesKeepTheirReference() {
        val root = projectFile.parentFile
        val brick = File(root, "Assets/Textures/op_brick.png").apply { parentFile.mkdirs(); writeText("brick") }
        val slots = mapOf("baseColor" to "Assets/Textures/op_brick.png", "normal" to EngineDefaults.Textures.ASPHALT)
        fun save(textures: Map<String, String>): Map<String, String> {
            val text = MaterialAsset(name = "Brick", textures = textures).toJson()
            ok(MaterialOps.saveFile, """{"file": "Assets/Materials/OpBrick.skmat", "material": $text}""")
            return MaterialAsset.load(File(root, "Assets/Materials/OpBrick.skmat")).textures
        }

        val saved = save(slots)

        assertEquals(slots + ("baseColor" to AssetMeta.read(brick)?.guid?.value), saved)
        assertEquals(saved, save(saved), "GUIDs are kept")
        assertEquals(saved, save(slots + ("baseColor" to brick.absolutePath)))
    }

    @Test
    fun MaterialSave_EngineTexture_IsSavedAsItsReference_AndLoadsAgain() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        val root = projectFile.parentFile
        val brick = File(root, "Assets/Textures/save_brick.png").apply { parentFile.mkdirs(); writeText("brick") }
        val asphalt = EngineDefaults.Textures.ASPHALT
        if (rc.material == null) ok(MaterialOps.assign, """{$target, "kind": "override"}""")
        val textures = """{"baseColorTexture": "$asphalt", "normalMap": "Assets/Textures/save_brick.png"}"""
        ok(MaterialOps.edit, """{$target, "values": $textures}""")

        ok(MaterialOps.save, """{$target, "path": "Assets/Materials/Asphalt.skmat"}""")

        val saved = MaterialAsset.load(File(root, "Assets/Materials/Asphalt.skmat")).textures
        assertEquals(mapOf("baseColor" to asphalt, "normal" to AssetMeta.read(brick)?.guid?.value), saved)
        ok(MaterialOps.assign, """{$target, "kind": "load", "path": "Assets/Materials/Asphalt.skmat"}""")
        val engineFile = File(session.engine.assetsManager.paths.absolute(asphalt))
        assertTrue(engineFile.isFile, engineFile.path)
        assertEquals(engineFile, rc.requiredMaterial.baseColorTexture?.filePath?.let(::File))
        assertEquals(brick.absoluteFile, rc.requiredMaterial.normalMap?.filePath?.let(::File))
    }

    @Test
    fun MaterialFile_SaveWritesTheFile_UndoRestoresIt() {
        val file = File(projectFile.parentFile, "Assets/Materials/Blue.skmat").apply { parentFile.mkdirs() }
        MaterialAsset(name = "Blue").save(file)
        val original = file.readText()
        val text = MaterialAsset(name = "Navy").toJson()
        ok(MaterialOps.saveFile, """{"file": "Assets/Materials/Blue.skmat", "material": $text}""")
        assertEquals("Navy", MaterialAsset.load(file).name)
        assertTrue(session.undo())
        assertEquals(original, file.readText())
        assertTrue(failed(MaterialOps.saveFile, """{"file": "x.skmat", "material": 3}""").contains("object"))
    }

    @Test
    fun ApplyTexture_KeepsTheModel_ThroughUndoRedoSaveAndReload() {
        val rock = File(projectFile.parentFile, "Assets/Textures/rock.png")
        rock.parentFile.mkdirs()
        rock.writeBytes(byteArrayOf(1))
        val (scene, path, go) = firstWhere("a model file") { it.getComponent<RenderComponent>()?.model?.path != null }
        val rc = go.required<RenderComponent>()
        val model = rc.model
        val before = rc.material
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        val drop = """{$target, "texture": "Assets/Textures/rock.png"}"""

        assertTrue(ok(MaterialOps.applyTexture, drop).changed)
        assertFalse(ok(MaterialOps.applyTexture, drop).changed, "the same texture again: no history entry")
        assertSame(model, go.required<RenderComponent>().model)
        assertTrue(session.undo())
        assertSame(before, go.required<RenderComponent>().material)
        assertTrue(session.redo())

        ok(SaveOps.saveScene, """{"scene": ${quote(scene.name)}}""")
        val reopened = headlessEditorSession(projectFile.parentFile)
        try {
            val saved = reopened.entity(reopened.scene(scene.name), path).required<RenderComponent>()
            assertEquals(model?.path, saved.model?.path)
            val texture = saved.requiredMaterial.baseColorTexture?.filePath
            assertEquals(rock.absoluteFile, texture?.let { File(it).absoluteFile })
        } finally {
            reopened.close()
        }
        assertTrue(session.undo())
        val unknown = """{"scene": ${quote(scene.name)}, "entity": "No/Such", "texture": "t.png"}"""
        assertTrue(failed(MaterialOps.applyTexture, unknown).contains("not found"))
    }

    @Test
    fun ApplyTexture_OnALinkedMaterial_KeepsItsValues_AndLeavesTheFileAlone() {
        val (scene, path, go) = first<RenderComponent>()
        val rc = go.required<RenderComponent>()
        val linked = Material(metallicFactor = 0.8f)
        val previous = rc.material to rc.materialPath
        rc.material = linked
        rc.materialPath = "Metal.skmat"

        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        ok(MaterialOps.applyTexture, """{$target, "texture": "Assets/Textures/rock.png"}""")
        assertNull(rc.materialPath, "a linked material is saved in its file, which has another texture")
        assertEquals(0.8f, rc.requiredMaterial.metallicFactor)
        assertNull(linked.baseColorTexture)
        assertTrue(session.undo())
        assertSame(linked, rc.material)
        assertEquals("Metal.skmat", rc.materialPath)
        rc.material = previous.first
        rc.materialPath = previous.second
    }

    @Test
    fun SetModel_SameModelIsANoOp_UnknownEntityFails() {
        val (scene, path, go) = firstWhere("a model file") { it.getComponent<RenderComponent>()?.model?.path != null }
        val model = checkNotNull(go.required<RenderComponent>().model?.path) { "$path has no model file" }
        assertFalse(ok(MaterialOps.setModel, """{"scene": ${quote(scene.name)}, "entity": ${quote(path)}, "model": ${quote(model)}}""").changed)
        failed(MaterialOps.setModel, """{"scene": ${quote(scene.name)}, "entity": "Nobody", "model": ${quote(model)}}""")
    }

    @Test
    fun Environment_SetsSunAndAmbient_UndoRestores_BadValuesFail() {
        val scene = session.scenes.first { s -> s.getComponent<EnvironmentComponent>() != null || s.getAllComponents<EnvironmentComponent>().isNotEmpty() }
        val env = scene.getComponent<EnvironmentComponent>() ?: scene.getAllComponents<EnvironmentComponent>().first()
        val name = quote(scene.name)
        val intensity = env.ambientIntensity
        assertTrue(ok(LookOps.setEnvironment, """{"scene": $name, "property": "ambientIntensity", "value": ${intensity + 1f}}""").changed)
        assertEquals(intensity + 1f, env.ambientIntensity)
        assertTrue(ok(LookOps.setEnvironment, """{"scene": $name, "property": "ambientLight", "value": [0.1, 0.2, 0.3]}""").changed)
        assertEquals(Vector3f(0.1f, 0.2f, 0.3f), env.ambientColor)
        assertTrue(session.undo()); assertTrue(session.undo())
        assertEquals(intensity, env.ambientIntensity)
        assertFalse(ok(LookOps.setEnvironment, """{"scene": $name, "property": "ambientIntensity", "value": $intensity}""").changed)

        val sun = scene.getComponent<DirectionalLightComponent>() ?: scene.getAllComponents<DirectionalLightComponent>().firstOrNull()
        if (sun != null) {
            val stabilize = sun.stabilizeProjection
            assertTrue(ok(LookOps.setEnvironment, """{"scene": $name, "property": "stabilizeProjection", "value": ${!stabilize}}""").changed)
            assertEquals(!stabilize, sun.stabilizeProjection)
            assertTrue(session.undo())
            assertEquals(stabilize, sun.stabilizeProjection)
        }
        assertTrue(failed(LookOps.setEnvironment, """{"scene": $name, "property": "fogDensity", "value": 1}""").contains("property"))
        assertTrue(failed(LookOps.setEnvironment, """{"scene": $name, "property": "ambientLight", "value": 2}""").contains("3 numbers"))
    }

    @Test
    fun EnvironmentPreset_ShowcaseSwitchesEveryPreset_SameIsANoOp_UndoRestores_BadPresetFails() {
        val scene = session.scenes.first { s -> s.getComponent<EnvironmentComponent>() != null || s.getAllComponents<EnvironmentComponent>().isNotEmpty() }
        val env = scene.getComponent<EnvironmentComponent>() ?: scene.getAllComponents<EnvironmentComponent>().first()
        val name = quote(scene.name)
        val before = WeatherLook.of(env)
        val start = WeatherLook.activePreset(env, null)
        var applied = 0
        EnvironmentPreset.entries.filter { it != start }.forEach { preset ->
            assertTrue(ok(LookOps.applyEnvironmentPreset, """{"scene": $name, "preset": "${preset.name}"}""").changed, "$preset")
            assertEquals(WeatherLook.of(preset), WeatherLook.of(env))
            assertFalse(ok(LookOps.applyEnvironmentPreset, """{"scene": $name, "preset": "${preset.name}"}""").changed)
            applied++
        }
        repeat(applied) { assertTrue(session.undo()) }
        assertEquals(before, WeatherLook.of(env))
        assertTrue(failed(LookOps.applyEnvironmentPreset, """{"scene": $name, "preset": "RAINY"}""").contains("preset"))
        assertNotNull(EditorOperations.find("environment.applyPreset"))
    }

    @Test
    fun PostProcess_SceneOverridesAndProjectDefaults_UndoRestores() {
        val scene = session.scenes.first()
        val name = quote(scene.name)
        val had = scene.getComponent<PostProcessComponent>()?.state()
        assertTrue(ok(LookOps.setScenePostProcess, """{"scene": $name, "overrides": {"overrides": ["${PostProcessParam.SSAO_ENABLED.name}"], "values": {}}}""").changed)
        assertEquals(setOf(PostProcessParam.SSAO_ENABLED), scene.required<PostProcessComponent>().overrides)
        assertTrue(ok(LookOps.setScenePostProcess, """{"scene": $name, "overrides": null}""").changed)
        assertNull(scene.getComponent<PostProcessComponent>())
        assertTrue(session.undo()); assertTrue(session.undo())
        assertEquals(had, scene.getComponent<PostProcessComponent>()?.state())
        assertTrue(failed(LookOps.setScenePostProcess, """{"scene": $name, "overrides": {"overrides": ["GLOW"]}}""").contains("GLOW"))

        val defaults = PostProcessConfig.shared.projectDefaults
        assertTrue(ok(LookOps.setPostProcessDefaults, """{"profile": {"fxaaEnabled": ${!defaults.fxaaEnabled}}}""").changed)
        assertEquals(!defaults.fxaaEnabled, PostProcessConfig.shared.projectDefaults.fxaaEnabled)
        assertTrue(session.undo())
        assertEquals(defaults, PostProcessConfig.shared.projectDefaults)
    }

    @Test
    fun WaterWaves_FlowAndWaves_UndoRestores() {
        val (scene, path, go) = first<WaterComponent>()
        val water = go.required<WaterComponent>()
        val flow = Vector3f(water.flowVelocity.x, water.flowVelocity.y, 0f)
        val target = """"scene": ${quote(scene.name)}, "entity": ${quote(path)}"""
        assertTrue(ok(LookOps.editWaterWaves, """{$target, "flow": [2.5, -1], "waves": []}""").changed)
        assertEquals(2.5f, water.flowVelocity.x)
        assertTrue(water.waves.isEmpty())
        assertTrue(session.undo())
        assertEquals(flow.x, water.flowVelocity.x)
        assertTrue(failed(LookOps.editWaterWaves, """{$target, "flow": [1]}""").contains("2 numbers"))
    }

    @Test
    fun RaiseFarPlane_LiftsALowSceneCamera_UndoLowersIt() {
        val scene = session.scenes.first { it.getAllComponents<CameraComponent>().isNotEmpty() }
        val camera = checkNotNull(DrawDistance.sceneCamera(scene)) { "${scene.name} has no scene camera" }
        val before = camera.farPlane
        camera.farPlane = 900f
        assertTrue(ok(LookOps.raiseFarPlane, """{"scene": ${quote(scene.name)}}""").changed)
        assertEquals(4000f, camera.farPlane)
        assertFalse(ok(LookOps.raiseFarPlane, """{"scene": ${quote(scene.name)}}""").changed, "already far enough")
        assertTrue(session.undo())
        assertEquals(900f, camera.farPlane)
        camera.farPlane = before
    }
}

private inline fun <reified T : Component> GameObject.required(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }

private val RenderComponent.requiredMaterial: Material
    get() = checkNotNull(material) { "the RenderComponent has no material override" }
