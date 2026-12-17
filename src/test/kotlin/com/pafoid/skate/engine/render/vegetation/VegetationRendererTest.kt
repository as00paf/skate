package com.pafoid.skate.engine.render.vegetation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.FoliageLayer
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.renderer.ModelRenderer
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.renderer.passes.VegetationPass
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.shadow.ShadowSignature
import com.pafoid.skate.engine.render.shader.ShaderUploads
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class VegetationRendererTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }
    private val scene = Scene()
    private val shader = mockk<Shader>(relaxed = true)
    private val uploads = ShaderUploads.record(shader)
    private val fov = Math.toRadians(60.0).toFloat()

    /** [indices] makes each LOD recognisable in the draw events. */
    private fun box(indices: Int): `3dModel` {
        val p = floatArrayOf(-1f, 0f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, -1f, 0f, 1f, -1f, 4f, -1f, 1f, 4f, -1f, 1f, 4f, 1f, -1f, 4f, 1f)
        val part = loader.loadToVAO(p, FloatArray(16), FloatArray(24), IntArray(indices) { it % 8 }, rawVertices = p)
        return `3dModel`(path = "", mesh = listOf(part))
    }

    private val lod0 = box(36)
    private val lod1 = box(12)
    private val tree = FoliageType(
        kind = FoliageKind.MESH, lods = listOf(FoliageLod("tree0", 0.3f), FoliageLod("tree1", 0.05f)),
        wind = FoliageWind(FoliageWindProfile.TREE),
    )
    private val renderer = VegetationRenderer(
        ModelRenderer(mockk(relaxed = true), { device }, loader), { loader },
        loadType = { if (it == "tree.skfoliage") tree else null },
        loadModel = { mapOf("tree0" to lod0, "tree1" to lod1)[it] },
    )

    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    /** An 8 × 8 m patch at the origin: 64 grass clumps and 4 trees. */
    private fun patch(): GameObject {
        val foliage = FoliageComponent(
            areaSizeX = 8f, areaSizeZ = 8f,
            layers = mutableListOf(
                FoliageLayer(densityPer100m2 = 100f, minSpacing = 1f),
                FoliageLayer(foliageType = "tree.skfoliage", densityPer100m2 = 10f, minSpacing = 4f, scaleMin = 1f, scaleMax = 1f),
                FoliageLayer(foliageType = "missing.skfoliage"),
            ),
        )
        val go = GameObject("Meadow").addComponent(Transform()).addComponent(foliage)
        scene.addChild(go)
        val spec = FoliagePlacer.Spec(8f, 8f, Vector3f(), 0f, foliage.effectiveLayers(), 7L, "foliage/Meadow")
        foliage.runtime.publish("key", FoliagePlacer.placeAll(spec, FlatSurfaceProbe(0f)))
        return go
    }

    private fun frame(camera: Vector3f, now: Float, settleFades: Boolean = false) {
        val vp = Matrix4f().perspective(fov, 1f, 0.1f, 2000f).lookAt(camera, Vector3f(0f, 1f, 0f), Vector3f(0f, 1f, 0f))
        renderer.collect(scene)
        renderer.settleFades = settleFades
        renderer.update(vp, camera, fov, now)
    }

    @Test
    fun SettledFades_LodChangesLandAtOnce_AndAFadeInProgressCompletes() {
        patch()
        frame(Vector3f(0f, 2f, 15f), 0f)
        // A capture frame: the trees switch to LOD 1 at once, whatever the clock says
        val far = Vector3f(0f, 2f, 100f)
        frame(far, 0.1f, settleFades = true)
        assertEquals(listOf("drawIndexed 12 from 0 x4"), colourDraws(far), "no cross-fade while settling")
        // A fade started by a normal frame finishes on the next settled one
        val near = Vector3f(0f, 2f, 15f)
        frame(near, 0.2f)
        assertEquals(2, colourDraws(near).filter { "x4" in it }.size, "the normal frame cross-fades both tree LODs")
        frame(near, 0.2f, settleFades = true)
        assertEquals(listOf("drawIndexed 36 from 0 x4"), colourDraws(near).filter { "x4" in it }, "settled at LOD 0")
    }

    private fun colourDraws(camera: Vector3f): List<String> {
        device.events.clear()
        renderer.drawColour(shader, camera) { _, _ -> }
        return device.events.filter { it.startsWith("draw") }
    }

    @Test
    fun GrassCells_AndTreeLods_DrawInstanced_AndGrassStopsAtItsDistance() {
        patch()
        val near = Vector3f(0f, 2f, 15f)
        frame(near, 0f)
        val draws = colourDraws(near)
        assertTrue("drawIndexed ${7 * 9} from 0 x64" in draws, "one grass draw for the cell: $draws")
        assertTrue("drawIndexed 36 from 0 x4" in draws, "trees at LOD 0 in one draw: $draws")
        assertEquals(2, draws.size, "the missing type draws nothing")
        assertEquals(68, renderer.instancesDrawn)
        verify { shader.uploadInt(Uniforms.WIND_PROFILE, FoliageWindProfile.TREE.shaderValue) }
        verify { shader.uploadFloat(Uniforms.FOLIAGE_TINT, tree.tintVariation) }

        // 100 m away: no grass; the trees cross-fade to LOD 1, drawn in both LODs meanwhile
        val far = Vector3f(0f, 2f, 100f)
        frame(far, 0.1f)
        assertEquals(listOf("drawIndexed 36 from 0 x4", "drawIndexed 12 from 0 x4"), colourDraws(far).sorted().reversed())
        frame(far, 0.2f)
        assertEquals(2, colourDraws(far).size)
        frame(far, 0.5f)
        assertEquals(listOf("drawIndexed 12 from 0 x4"), colourDraws(far), "fade complete")

        // Beyond the cull size nothing is drawn
        val gone = Vector3f(0f, 2f, 1500f)
        frame(gone, 1f)
        assertEquals(listOf("drawIndexed 12 from 0 x4"), colourDraws(gone), "fading out")
        frame(gone, 1.2f)
        frame(gone, 1.4f)
        assertEquals(emptyList<String>(), colourDraws(gone))
    }

    @Test
    fun Impostors_AreTheFarLod_AfterTheLastMeshLod_NeverCast_AndATypeChangeRebuilds() {
        var version = 0L
        var current = tree.copy(impostor = "atlas.png")
        val impostors = VegetationRenderer(
            ModelRenderer(mockk(relaxed = true), { device }, loader), { loader },
            loadType = { if (it == "tree.skfoliage") current else null },
            loadModel = { mapOf("tree0" to lod0, "tree1" to lod1)[it] },
            loadTexture = { com.pafoid.skate.engine.assets.data.Texture() },
            typeVersion = { version },
        )
        patch()
        fun at(camera: Vector3f, now: Float) {
            val vp = Matrix4f().perspective(fov, 1f, 0.1f, 4000f).lookAt(camera, Vector3f(0f, 1f, 0f), Vector3f(0f, 1f, 0f))
            impostors.collect(scene)
            impostors.update(vp, camera, fov, now)
        }
        /** Long enough for the 0.3 s cross-fade (frame time is clamped to 0.25 s). */
        fun settle(camera: Vector3f, t: Float) { at(camera, t); at(camera, t + 0.25f); at(camera, t + 0.5f) }
        fun draws(camera: Vector3f, far: Boolean): List<String> {
            device.events.clear()
            if (far) impostors.drawImpostors(shader) { _, _ -> } else impostors.drawColour(shader, camera) { _, _ -> }
            return device.events.filter { it.startsWith("draw") }
        }
        val near = Vector3f(0f, 2f, 15f)
        at(near, 0f)
        assertTrue(impostors.hasImpostors())
        assertTrue("drawIndexed 36 from 0 x4" in draws(near, far = false))
        assertEquals(emptyList<String>(), draws(near, far = true), "no impostor up close")

        // 300 m: below LOD 1's own minimum (0.05 of the screen), so the impostor quad (6 indices) fades in
        val far = Vector3f(0f, 2f, 300f)
        settle(far, 1f)
        assertEquals(emptyList<String>(), draws(far, far = false), "no mesh LOD left")
        assertEquals(listOf("drawIndexed 6 from 0 x4"), draws(far, far = true))
        assertTrue(uploads.vec3(Uniforms.IMPOSTOR_FRAME).isNotEmpty())
        device.events.clear()
        impostors.drawShadow(shader, wind = true)
        assertTrue(device.events.none { it.startsWith("draw") }, "impostors never cast")

        // Beyond the cull size nothing is drawn
        val gone = Vector3f(0f, 2f, 1500f)
        settle(gone, 2f)
        assertEquals(emptyList<String>(), draws(gone, far = true))

        // The .skfoliage changed (hot reload): the type is prepared again; without an atlas the last mesh LOD stays
        current = tree
        version++
        settle(far, 3f)
        assertFalse(impostors.hasImpostors())
        assertEquals(listOf("drawIndexed 12 from 0 x4"), draws(far, far = false))
    }

    @Test
    fun Shadows_TreesOneLodCoarser_GrassNever_AndTheSignatureFollowsWhatCasts() {
        patch()
        val near = Vector3f(0f, 2f, 15f)
        frame(near, 0f)
        assertTrue(renderer.hasShadowCasters())
        device.events.clear()
        renderer.drawShadow(shader, wind = true)
        assertEquals(listOf("drawIndexed 12 from 0 x4"), device.events.filter { it.startsWith("draw") }, "LOD 1 casts for LOD 0 trees")
        val signature = renderer.shadowSignature(ShadowSignature.SEED)

        frame(near, 0.1f)
        assertEquals(signature, renderer.shadowSignature(ShadowSignature.SEED), "nothing changed: the cascades stay cached")

        val gone = Vector3f(0f, 2f, 1500f)
        frame(gone, 1f)
        assertNotEquals(signature, renderer.shadowSignature(ShadowSignature.SEED))
        device.events.clear()
        renderer.drawShadow(shader, wind = false)
        assertTrue(device.events.none { it.startsWith("draw") })
    }

    @Test
    fun Picking_DrawsEveryPatchWithItsId_AndRemovedPatchesFreeTheirBuffers() {
        val go = patch()
        val near = Vector3f(0f, 2f, 15f)
        frame(near, 0f)
        val ids = ArrayList<GameObject>()
        device.events.clear()
        renderer.drawPicking(shader, near) { ids += it }
        assertEquals(listOf(go), ids)
        assertEquals(2, device.events.count { it.startsWith("draw") })
        device.events.clear()
        renderer.drawPicking(shader, near, include = { false }) { ids += it }
        assertTrue(device.events.none { it.startsWith("draw") }, "locked or non-pickable patches")

        val buffersBefore = device.events.size
        scene.removeChild(go)
        renderer.collect(scene)
        assertTrue(renderer.draws.isEmpty())
        assertTrue(device.events.drop(buffersBefore).count { it.startsWith("close buf") } >= 2, "grass and tree batches freed")
        renderer.destroy()
    }

    @Test
    fun Quality_SetsTreeShadowWindAndGrassDistance() {
        assertFalse(VegetationPass.windShadows(PostProcessQuality.LOW), "rest-pose shadows at Low (REN-29 §14.7)")
        assertTrue(VegetationPass.windShadows(PostProcessQuality.MEDIUM))
        assertTrue(VegetationPass.grassDistance(PostProcessQuality.LOW) < VegetationPass.grassDistance(PostProcessQuality.ULTRA))
        assertEquals(-1f, VegetationRenderer.outgoingFade(0f), "fully drawn when the fade starts")
        assertEquals(-2f, VegetationRenderer.outgoingFade(1f))
    }
}
