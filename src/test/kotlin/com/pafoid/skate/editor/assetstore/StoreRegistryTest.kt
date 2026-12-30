package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.convert.BlenderUsdConverter
import com.pafoid.skate.editor.ui.windows.assetStore.storeRegistry
import com.pafoid.skate.editor.ui.windows.assetStore.variantLabel
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class StoreRegistryTest {
    @TempDir
    lateinit var tmp: File

    private val catalogUrl = "https://api.fontsource.org/v1/fonts"
    private val font = """{"id":"bebas-neue","family":"Bebas Neue","category":"display","license":"OFL-1.1"}"""

    private fun service(): AssetStoreService {
        val http = FakeStoreHttp().route(catalogUrl, "[$font]")
        val registry = storeRegistry(http, mockk<BlenderUsdConverter>())
        return AssetStoreService(registry, http, InlineJobs, {}, { null }, File(tmp, "cache"))
    }

    @Test
    fun StoreRegistry_OffersModelsTexturesAndFonts() {
        assertEquals(
            listOf(StoreAssetKind.MODEL, StoreAssetKind.TEXTURE_SET, StoreAssetKind.FONT),
            service().kinds,
        )
    }

    @Test
    fun StoreRegistry_SourcesFollowTheType() {
        val service = service()
        fun sources(kind: StoreAssetKind) = service.providersFor(kind).map { it.id }

        assertEquals(listOf("polyhaven", "ambientcg"), sources(StoreAssetKind.TEXTURE_SET))
        assertEquals(listOf("fontsource"), sources(StoreAssetKind.FONT))
        assertEquals(listOf("polyhaven", "kenney", "quaternius", "simready"), sources(StoreAssetKind.MODEL))
    }

    @Test
    fun StoreRegistry_PickingFontsSwitchesToFontsourceAndBack() {
        val service = service()

        service.selectKind(StoreAssetKind.FONT)
        assertEquals("fontsource", service.providerId)
        assertEquals(listOf("Bebas Neue"), service.results.map { it.title })

        service.selectKind(StoreAssetKind.MODEL)
        assertEquals("polyhaven", service.providerId)
    }

    @Test
    fun VariantLabel_OmitsAnUnknownSize() {
        val strings = StringManager(mockk(relaxed = true)).apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val unsized = StoreVariant("ttf-400-italic", SourceFormat.TTF, "400 italic", null)
        assertEquals("400 italic", variantLabel(unsized, strings))
        val sized = variantLabel(StoreVariant("2k", SourceFormat.GLTF, null, 1_048_576), strings)
        assertEquals("2k (%.1f MB)".format(1.0), sized)
    }
}
