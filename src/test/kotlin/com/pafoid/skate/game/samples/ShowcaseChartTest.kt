package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.meta.TextureCompression
import com.pafoid.skate.engine.assets.meta.TextureImportSettings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.imageio.ImageIO

/** REN-56: the showcase's colour chart, written once per import setting (linear, sRGB, compressed sRGB). */
class ShowcaseChartTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun ColorChart_HasEightStepsAndTintedRows() {
        val chart = FeatureShowcase.colorChart()
        assertEquals(64, chart.width)
        val greys = (0 until 64).map { x -> chart.getRGB(x, 0) and 0xFF }.toSet()
        assertEquals(8, greys.size, "eight brightness steps along a neutral row")
        val warm = chart.getRGB(8, 4) // cell (2, 1): step 3 of the warm row
        assertTrue((warm shr 16 and 0xFF) > (warm and 0xFF), "the second row is warm")
    }

    @Test
    fun WriteChart_WritesThePngAndItsImportSettings() {
        val settings = FeatureShowcase.CHART_IMPORTS.toMap()
        assertEquals(TextureImportSettings(), settings["Linear"])
        assertEquals(TextureImportSettings(srgb = true), settings["sRGB"])
        assertEquals(TextureCompression.COMPRESSED, settings.getValue("Compressed").compression)

        val file = File(dir, "Textures/ShowcaseChartsRGB.png")
        FeatureShowcase.writeChart(file, settings.getValue("sRGB"))
        assertEquals(64, ImageIO.read(file).width)
        assertEquals(TextureImportSettings(srgb = true), TextureImportSettings.read(file))
        val guid = AssetMeta.read(file)!!.guid

        FeatureShowcase.writeChart(file, settings.getValue("Compressed"))
        assertEquals(guid, AssetMeta.read(file)!!.guid, "a rewrite keeps the GUID")
        assertEquals(TextureCompression.COMPRESSED, TextureImportSettings.read(file).compression)
    }
}
