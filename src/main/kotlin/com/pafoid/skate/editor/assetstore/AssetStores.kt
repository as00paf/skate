package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.assetstore.convert.BlenderUsdConverter
import com.pafoid.skate.editor.assetstore.convert.StoreBlender
import com.pafoid.skate.editor.assetstore.convert.UsdConverter
import com.pafoid.skate.editor.assetstore.providers.ambientcg.AmbientCgProvider
import com.pafoid.skate.editor.assetstore.providers.catalog.CatalogPackProvider
import com.pafoid.skate.editor.assetstore.providers.fontsource.FontsourceProvider
import com.pafoid.skate.editor.assetstore.providers.polyhaven.PolyHavenProvider
import com.pafoid.skate.editor.assetstore.providers.simready.SimReadyProvider
import com.pafoid.skate.editor.tools.external.JdkProcessRunner

class AssetStores(val registry: AssetStoreRegistry, val http: StoreHttp) {
    val fetcher = StoreFetcher(http)

    companion object {
        fun online(blenderPath: () -> String?): AssetStores {
            val http = JdkStoreHttp()
            return AssetStores(storeRegistry(http, usdConverter(blenderPath)), http)
        }
    }
}

const val STORE_NAMES = "polyhaven (Poly Haven: models, texture sets), ambientcg (ambientCG: texture sets), " +
    "kenney (Kenney: model packs), quaternius (Quaternius: model packs), simready (NVIDIA SimReady: models), " +
    "fontsource (Fontsource: fonts)"

internal fun storeRegistry(http: StoreHttp, usdConverter: UsdConverter) = AssetStoreRegistry(
    listOf(
        PolyHavenProvider(http),
        AmbientCgProvider(http),
        catalogPacks("kenney"),
        catalogPacks("quaternius"),
        SimReadyProvider(http, usdConverter),
        FontsourceProvider(http),
    ),
)

private fun catalogPacks(id: String) = CatalogPackProvider.load(
    "/assetstore/$id.catalog.json",
    "assetstore.provider.$id",
    "assetstore.provider.$id.powered_by",
)

private fun usdConverter(blenderPath: () -> String?): BlenderUsdConverter {
    val runner = JdkProcessRunner()
    val blender = StoreBlender(runner, blenderPath)
    val script by lazy { BlenderUsdConverter.extractScript() }
    return BlenderUsdConverter(runner, blender::best, { script })
}
