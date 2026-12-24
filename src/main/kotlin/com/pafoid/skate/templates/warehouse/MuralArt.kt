package com.pafoid.skate.templates.warehouse

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal object MuralArt {
    private const val MURAL_SIZE = 1024

    private fun paint(background: Color, draw: Graphics2D.() -> Unit) =
        BufferedImage(MURAL_SIZE, MURAL_SIZE / 2, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().run {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                color = background
                fillRect(0, 0, width, height)
                draw()
                dispose()
            }
        }

    fun letters() = paint(Color(0x1D2B4A)) {
        waves(listOf(Color(0x2F6F8F), Color(0x37A6A0), Color(0xF2B134)))
        splatter(Color(0xF25F4C), 7)
        val letters = listOf(
            path(300, 130, 170, 110, 160, 230, 260, 250, 340, 290, 300, 400, 150, 380),
            path(420, 110, 420, 400), path(590, 120, 430, 260, 600, 400),
            loop(770f, 185f, 72f, 62f), loop(770f, 325f, 92f, 78f),
        )
        strokes(letters, Color(0xFFF3D6), Color(0xF25F4C))
        drips(Color(0xFFF3D6), listOf(210, 424, 586, 716, 822))
    }

    fun burst() = paint(Color(0xF2B134)) {
        for (i in 0 until 24 step 2) {
            color = Color(0xF25F4C)
            fill(Path2D.Float().apply {
                moveTo(512f, 330f)
                for (edge in listOf(i, i + 1)) {
                    val angle = 2f * PI.toFloat() * edge / 24f
                    lineTo(512f + 900f * cos(angle), 330f + 900f * sin(angle))
                }
                closePath()
            })
        }
        splatter(Color(0x2B9C8F), 21)
        color = Color(0x1D2B4A)
        fill(Ellipse2D.Float(352f, 130f, 320f, 320f))
        strokes(listOf(path(250, 250, 340, 300, 690, 300, 780, 250)), Color(0x37A6A0), Color(0xFFF3D6))
        color = Color(0xFFF3D6)
        for (x in listOf(380f, 580f)) fill(Ellipse2D.Float(x, 345f, 64f, 64f))
    }

    private fun Graphics2D.waves(colors: List<Color>) = colors.forEachIndexed { i, shade ->
        color = shade
        fill(Path2D.Float().apply {
            moveTo(0f, 512f)
            for (x in 0..MURAL_SIZE step 16) lineTo(x.toFloat(), 270f + 75f * i + 45f * sin(x / 110f + 1.7f * i))
            lineTo(MURAL_SIZE.toFloat(), 512f)
            closePath()
        })
    }

    private fun Graphics2D.splatter(shade: Color, seed: Int) {
        val random = Random(seed)
        color = shade
        repeat(140) {
            val r = 2f + 12f * random.nextFloat() * random.nextFloat()
            fill(Ellipse2D.Float(random.nextFloat() * MURAL_SIZE, random.nextFloat() * MURAL_SIZE / 2f, r, r))
        }
    }

    private fun Graphics2D.strokes(shapes: List<Path2D>, face: Color, shadow: Color) {
        fun pass(width: Float, shade: Color, dx: Double, dy: Double) {
            stroke = BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            color = shade
            translate(dx, dy)
            shapes.forEach(::draw)
            translate(-dx, -dy)
        }
        pass(92f, Color(0x0B0F1C), 10.0, 12.0)
        pass(70f, shadow, 10.0, 12.0)
        pass(84f, Color(0x0B0F1C), 0.0, 0.0)
        pass(60f, face, 0.0, 0.0)
        pass(8f, Color.WHITE, -12.0, -14.0)
    }

    private fun Graphics2D.drips(shade: Color, xs: List<Int>) = xs.forEachIndexed { i, x ->
        color = shade
        val length = 40f + 17f * (i * 3 % 4)
        fill(Rectangle2D.Float(x.toFloat(), 415f, 7f, length))
        fill(Ellipse2D.Float(x - 2f, 410f + length, 11f, 13f))
    }

    private fun path(vararg points: Int) = Path2D.Float().apply {
        points.toList().chunked(2).forEachIndexed { i, (x, y) ->
            if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
        }
    }

    private fun loop(x: Float, y: Float, halfWidth: Float, halfHeight: Float) =
        Path2D.Float(Ellipse2D.Float(x - halfWidth, y - halfHeight, 2f * halfWidth, 2f * halfHeight))
}
