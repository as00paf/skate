package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.appearance.TattooDef
import com.pafoid.skate.engine.gameplay.appearance.Tattoos
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import org.joml.Vector2f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** GPL-28 (GPL-24g): tattoos baked into a per-character texture when the list changes, no GL (the bake is REN-32's). */
class AppearanceTattoosTest {
    private val textures = HashMap<String, Texture>()
    private fun texture(path: String) = textures.getOrPut(path) { Texture(filePath = path) }

    private val files = mapOf(
        "star.tattoo.json" to TattooDef("star", "star.png", uvOffset = Vector2f(0.7f, 0.1f), uvScale = Vector2f(0.05f)),
        "heart.tattoo.json" to TattooDef("heart", "heart.png", rotationDeg = 30f, opacity = 0.5f),
        "sleeve.tattoo.json" to TattooDef("sleeve", "sleeve.png", targetMaterial = "arm"),
        "ghost.tattoo.json" to TattooDef("ghost", "missing.png"),
    )
    private val reads = ArrayList<String>()
    private val appearance = AppearanceSystem(EventSystem(), ItemDatabase(), { if (it == "missing.png") null else texture(it) },
        readTattoo = { reads += it; files[it] }) { null }
    private val scene = Scene("s")
    private val skinTexture = texture("skin.png")
    private val body = `3dModel`("body.glb", listOf(
        MeshPart(material = Material(baseColorTexture = skinTexture, name = "skin")),
        MeshPart(material = Material(baseColorTexture = texture("arm.png"), name = "arm")),
        MeshPart(material = Material(name = "plain")),
    ))
    private val rc = RenderComponent(body)
    private val look = AppearanceComponent("skin")
    private val hero = GameObject("Hero").addComponent(Transform()).addComponent(rc).addComponent(look).also(scene::addChild)

    init {
        appearance.init(scene)
    }

    private fun skin() = rc.materialOverrides.getValue("skin")

    @Test
    fun Tattoos_BecomeLayersInOrder_LeavingOutWhatCannotShow() {
        val defs = listOf("star", "heart", "ghost").map { files.getValue("$it.tattoo.json") } + TattooDef("hidden", "star.png", opacity = 0f)
        val layers = Tattoos.layers(defs) { if (it == "missing.png") null else texture(it) }
        assertEquals(listOf("star.png", "heart.png"), layers.map { it.texture.filePath })
        assertEquals(Vector2f(0.7f, 0.1f), layers[0].uvOffset)
        assertEquals(Vector2f(0.05f), layers[0].uvScale)
        assertEquals(30f, layers[1].rotationDeg)
        assertEquals(0.5f, layers[1].opacity)
        assertEquals("arm", Tattoos.materialOf(files.getValue("sleeve.tattoo.json"), "skin"))
        assertEquals("skin", Tattoos.materialOf(files.getValue("star.tattoo.json"), "skin"))
    }

    @Test
    fun TheBundledStarLoads() {
        val star = Tattoos.load(EngineDefaults.Tattoos.STAR)
        assertNotNull(star)
        assertEquals(EngineDefaults.Tattoos.STAR_TEXTURE, star!!.texture)
        assertEquals("", star.targetMaterial, "on the wearer's skin material")
        assertTrue(star.uvScale.x in 0.01f..0.2f)
        assertNull(Tattoos.load("nowhere.tattoo.json") { null })
        assertNull(Tattoos.load("bad.tattoo.json") { "{ not json" })
    }

    @Test
    fun Tattoos_AreCompositedOverTheSkinTexture_AndUsedThroughAMaterialOverride() {
        look.tattoos += listOf("star.tattoo.json", "heart.tattoo.json")
        appearance.update(0f)
        val composited = skin().baseColorTexture!!
        assertTrue(composited !== skinTexture, "the per-character texture, not the shared one")
        val composite = compositeOf(composited)
        assertSame(skinTexture, composite.base)
        assertEquals(listOf("star.png", "heart.png"), composite.layers.map { it.texture.filePath })
        assertSame(skinTexture, body.mesh[0].material.baseColorTexture, "the model keeps its own")
    }

    @Test
    fun Tattoos_AreBakedAgainOnlyWhenTheListChanges() {
        look.tattoos += listOf("star.tattoo.json", "heart.tattoo.json")
        appearance.update(0f)
        val composite = compositeOf(skin().baseColorTexture!!)
        val version = composite.version
        repeat(3) { appearance.update(0f) }
        assertEquals(version, composite.version, "unchanged: no new bake")
        assertEquals(listOf("star.tattoo.json", "heart.tattoo.json"), reads, "each file read once")

        look.tattoos.reverse()
        appearance.update(0f)
        assertEquals(version + 1, composite.version)
        assertEquals(listOf("heart.png", "star.png"), composite.layers.map { it.texture.filePath }, "the later one on top")
        assertSame(composite.texture, skin().baseColorTexture, "the same texture object across bakes")

        look.tattoos.clear()
        appearance.update(0f)
        assertSame(skinTexture, skin().baseColorTexture, "no tattoos: the skin's own texture")
        assertTrue(composite.released)
    }

    @Test
    fun ATattooOnAnotherMaterial_GetsItsOwnComposite_AndAMaterialWithoutTextureIsSkipped() {
        look.tattoos += listOf("star.tattoo.json", "sleeve.tattoo.json")
        appearance.update(0f)
        val arm = compositeOf(rc.materialOverrides.getValue("arm").baseColorTexture!!)
        assertEquals(listOf("sleeve.png"), arm.layers.map { it.texture.filePath })
        assertEquals(listOf("star.png"), compositeOf(skin().baseColorTexture!!).layers.map { it.texture.filePath })

        look.skinMaterial = "plain"
        appearance.update(0f)
        assertNull(rc.materialOverrides["plain"]!!.baseColorTexture, "nothing to draw over")
        assertFalse("skin" in rc.materialOverrides, "the old skin material is the model's again")
    }

    @Test
    fun RemovingTheAppearance_FreesTheCompositeAndRestoresTheBody() {
        look.tattoos += "star.tattoo.json"
        look.skinTint.set(0.5f, 0.5f, 0.5f, 1f)
        appearance.update(0f)
        assertEquals(Vector4f(0.5f, 0.5f, 0.5f, 1f), skin().baseColor, "tint and tattoos on one override")
        val composite = compositeOf(skin().baseColorTexture!!)
        hero.removeComponent(look)
        appearance.update(0f)
        assertTrue(rc.materialOverrides.isEmpty())
        assertTrue(composite.released)
    }

    @Test
    fun ASceneInit_ReadsTattooFilesAgain() {
        look.tattoos += "star.tattoo.json"
        appearance.update(0f)
        appearance.init(scene)
        appearance.update(0f)
        assertEquals(listOf("star.tattoo.json", "star.tattoo.json"), reads)
        assertTrue(hero.getComponent<RenderComponent>()!!.materialOverrides.getValue("skin").baseColorTexture !== skinTexture)
    }

    /** The composite whose texture is [texture] (found through the compositor's queue of requests). */
    private fun compositeOf(texture: Texture) =
        com.pafoid.skate.engine.render.material.TextureCompositor.requests.first { it.texture === texture }
}
