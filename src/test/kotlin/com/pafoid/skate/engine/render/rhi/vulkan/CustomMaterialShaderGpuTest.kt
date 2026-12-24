package com.pafoid.skate.engine.render.rhi.vulkan

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.rhi.opengl.OpenGlDevice
import com.pafoid.skate.engine.render.rhi.vulkan.BackendParityHarness.Companion.MAIN
import com.pafoid.skate.engine.render.shader.ShaderTemplates
import com.pafoid.skate.testing.GpuTest
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.lwjgl.glfw.GLFW.glfwInit
import java.io.File

class CustomMaterialShaderGpuTest {

    private fun source(tinted: Boolean): String {
        val template = ShaderTemplates.PBR_MATERIAL
        if (!tinted) return template
        return template.replace(
            "    color = vec4(applyFog(lit, uCameraPos, fWorldPos), alpha);",
            "    color = vec4(applyFog(lit, uCameraPos, fWorldPos) * vec3(1.0, 0.4, 0.4), alpha);",
        ).also { check(it != template) }
    }

    private fun Engine.useCustomShaderOnStaticObjects(tinted: Boolean) {
        val root = checkNotNull(assetsManager.paths.projectRoot)
        File(ProjectLayout.assetsDir(root), "Shaders/custom_pbr.glsl").apply { parentFile.mkdirs(); writeText(source(tinted)) }
        var assigned = 0
        RenderTraversal.forEachRendered(checkNotNull(sceneManager.currentScene)) { go ->
            val material = go.getComponent<RenderComponent>()?.material ?: return@forEachRendered
            material.shader = "Assets/Shaders/custom_pbr.glsl"
            assigned++
        }
        check(assigned == LOOKS.size + 1) { "only $assigned objects got the custom shader" }
        checkNotNull(assetsManager.materialShader("Assets/Shaders/custom_pbr.glsl")) { "the template did not load" }
    }

    private fun Engine.stage() {
        val scene = outdoors()
        val model = assetsManager.loadModel(EngineDefaults.Models.CUBE)
        LOOKS.values.forEachIndexed { i, look ->
            val cube = GameObject("Look_$i")
                .addComponent(Transform(Vector3f(2.6f * i - 6.5f, 1f, 0f), rotation = Vector3f(0f, 30f, 0f)))
                .addComponent(RenderComponent(model = model, material = look()))
            scene.addChild(cube)
            sceneManager.resolveReferences(cube)
        }
        look(eye, target)
    }

    private val eye = Vector3f(0f, 4f, 11f)
    private val target = Vector3f(0f, 0.8f, 0f)
    private val defaultView = ParityView("default", MAIN, { true }) { e -> e.stage() }
    private val customView = customised("custom", tinted = false)
    private val tintedView = customised("tinted", tinted = true)

    private fun customised(name: String, tinted: Boolean) = ParityView(name, MAIN, { true }) { e ->
        e.stage()
        e.useCustomShaderOnStaticObjects(tinted)
    }

    @Test
    @GpuTest
    fun customMaterialShader_RendersLit_AndVulkanMatchesOpenGl() {
        assumeTrue(glfwInit(), "no GLFW")
        val harness = BackendParityHarness(File("build/ren31"))
        val gl = harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(defaultView))
        val glCustom = harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(customView))
        val glTinted = harness.renderAll({ OpenGlDevice.create() }, gl = true, listOf(tintedView))
        val same = FrameDiff(gl.getValue("default"), glCustom.getValue("custom"))
        println("REN-31 template vs default shader: ${same.summary()}")
        assertTrue(same.meets(BackendParityHarness.TOLERANCE), "template vs default shader: ${same.summary()}")
        val tinted = FrameDiff(gl.getValue("default"), glTinted.getValue("tinted"))
        println("REN-31 tinted template vs default shader: ${tinted.summary()}")
        assertTrue(tinted.meanPerChannel > 5.0, "tinted custom shader had no effect: ${tinted.summary()}")

        if (RhiBackend.selected() != RhiBackend.VULKAN || runCatching { VulkanDevice.create().close() }.isFailure) return
        val vk = harness.renderAll({ VulkanDevice.create() }, gl = false, listOf(tintedView))
        val (report, failures) = harness.compare("REN-31 custom material shader", listOf(tintedView), glTinted, vk) {
            BackendParityHarness.TOLERANCE
        }
        assertTrue(failures.isEmpty(), report)
    }

    private companion object {
        fun map(path: String) = Texture(filePath = path)

        val LOOKS = mapOf(
            "base colour" to { Material(map(EngineDefaults.Textures.CONCRETE_SIMPLE)) },
            "normal map" to { Material(normalMap = map(EngineDefaults.Textures.WOOD_BROWN)) },
            "metallic roughness" to {
                Material(
                    metallicRoughnessTexture = map(EngineDefaults.Textures.CONCRETE_SIMPLE),
                    metallicFactor = 1f, roughnessFactor = 1f,
                )
            },
            "occlusion" to { Material(aoTexture = map(EngineDefaults.Textures.METAL)) },
            "emissive" to {
                Material(emissiveTexture = map(EngineDefaults.Textures.WOOD_BROWN), emissiveFactor = Vector3f(1f))
            },
            "glass" to {
                Material(
                    baseColor = Vector4f(0.8f, 0.9f, 0.95f, 1f), roughnessFactor = 0.15f,
                    alphaMode = AlphaMode.BLEND, transmission = 0.85f,
                )
            },
        )
    }
}
