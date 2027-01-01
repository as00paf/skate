package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.MaterialOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ReplayOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.audio.PcmDecoders
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.video.AviFile
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tan

@GpuTest
class ReplayExportOpGpuTest {
    private val keep = File("build/cli58").apply { mkdirs() }

    @Test
    fun ReplayExport_WritesAVideoOfTheMovingBox_WithTheSoundOfTheRange() {
        val dir = createTempDirectory("skate-cli58").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            ok(ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli58")
                put("folder", dir.path)
                put("template", EmptyTemplate.ID)
                put("copyEngineDefaults", false)
            }))
            buildScene(session)

            val video = export(session, "take")
            checkBox(video, "frame")
            val heard = startOf(envelope(pcm(AviFile(video).audio), RATE), music())
            println("the sound starts %.2f s into the clip".format(heard))
            assertEquals(FROM.toDouble(), heard, 0.05, "the sound is the clip's from the in mark")

            val watched = export(session, "watched") {
                put("camera", "game")
                put("sound", false)
            }
            checkBox(watched, "watched")
            assertEquals(0, AviFile(watched).audioSamples)
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun buildScene(session: EditorSession) {
        val scene = session.scenes.single()
        val projectDir = session.projectFile.parentFile
        val assets = File(projectDir, "Assets").apply { mkdirs() }
        MUSIC.copyTo(File(assets, "music.ogg"))
        File(assets, "slide.kts").writeText(
            "onUpdate { ctx, dt -> ctx.entity.transform.position.x += dt * ${SPEED}f }\n",
        )
        scene.children.filter { it.components.any { c -> c is CameraComponent } }.forEach(scene::removeChild)
        val camera = GameObject("Cam")
            .addComponent(CameraComponent(fov = FOV, isDefault = true))
            .addComponent(Transform(Vector3f(0f, 0.5f, DISTANCE)))
            .addComponent(AudioComponent("Assets/music.ogg", is3D = false))
        scene.addChild(camera)
        ok(EntityOps.createPrimitive.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("type", "CUBE")
            put("name", "Box")
            put("halfExtents", "0.25,0.25,0.25")
            put("body", "NONE")
        }))
        ok(EntityOps.transform.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("entity", "Box")
            put("position", "$START,0.5,0")
        }))
        ok(MaterialOps.assign.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("entity", "Box")
            put("kind", "override")
        }))
        ok(MaterialOps.edit.invoke(session, buildJsonObject {
            put("scene", scene.name)
            put("entity", "Box")
            put("values", buildJsonObject {
                put("baseColor", buildJsonArray { listOf(1f, 0.02f, 0.02f, 1f).forEach { add(it) } })
            })
        }))
        session.entity(scene, "Box").addComponent(ScriptComponent("Assets/slide.kts"))
    }

    private fun export(
        session: EditorSession,
        name: String,
        options: JsonObjectBuilder.() -> Unit = {},
    ): File {
        val result = ok(ReplayOps.export.invoke(session, buildJsonObject {
            put("seconds", 2)
            put("from", FROM)
            put("to", FROM + 1)
            put("width", W)
            put("height", H)
            put("fps", FPS)
            put("out", "Videos/$name.avi")
            options()
        }))
        val data: JsonObject = result.data.jsonObject
        println("replay.export $name: $data")
        assertTrue(!result.hasErrors, "$data")
        assertEquals("[]", data.getValue("warnings").toString())
        val file = File(session.projectFile.parentFile, data.getValue("video").jsonPrimitive.content)
        return file.copyTo(File(keep, "$name.avi"), overwrite = true)
    }

    private fun checkBox(video: File, name: String) {
        val avi = AviFile(video)
        assertEquals(listOf(W, H, FPS, FPS), listOf(avi.width, avi.height, avi.fps, avi.frameCount))
        assertTrue(avi.indexMatches)
        avi.frames.forEachIndexed { k, jpeg ->
            val image = ImageIO.read(ByteArrayInputStream(jpeg))
            ImageIO.write(image, "png", File(keep, "$name-$k.png"))
            val expected = W / 2f + (START + SPEED * (FROM + k.toFloat() / FPS)) * PIXELS_PER_METRE
            val (x, y) = redCentre(image)
            println("$name $k: box at %.1f, %.1f, expected %.1f".format(x, y, expected))
            assertTrue(abs(x - expected) < 8f, "$name $k: box at $x, expected $expected")
            assertTrue(abs(y - H / 2f) < 12f, "$name $k: box at row $y")
        }
    }

    private fun redCentre(image: BufferedImage): Pair<Float, Float> {
        val red = (0 until image.height).flatMap { y -> (0 until image.width).map { x -> x to y } }.filter { (x, y) ->
            val c = image.getRGB(x, y)
            val r = c shr 16 and 255
            r > (c shr 8 and 255) + 60 && r > (c and 255) + 60
        }
        assertTrue(red.size > 200, "only ${red.size} red pixels")
        return red.map { it.first }.average().toFloat() to red.map { it.second }.average().toFloat()
    }

    private fun pcm(bytes: ByteArray): ShortArray {
        val samples = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(samples.remaining()).also(samples::get)
    }

    private fun music(): List<Double> = PcmDecoders.open(MUSIC.path).use { song ->
        val pcm = ShortArray(song.sampleRate * song.channels * 3)
        var at = 0
        while (at < pcm.size) {
            val chunk = ShortArray(minOf(8192, pcm.size - at))
            val read = song.read(chunk)
            check(read > 0) { "the clip is too short" }
            chunk.copyInto(pcm, at, 0, read)
            at += read
        }
        check(song.channels == 2)
        envelope(pcm, song.sampleRate)
    }

    private fun envelope(stereo: ShortArray, rate: Int): List<Double> {
        val window = rate * 2 / WINDOWS_PER_SECOND
        return List(stereo.size / window) { w ->
            sqrt((w * window until (w + 1) * window).sumOf { (stereo[it] / 32768.0).let { s -> s * s } } / window)
        }
    }

    private fun startOf(sound: List<Double>, clip: List<Double>): Double {
        assertTrue(sound.average() > 0.001, "the video is silent")
        val lag = (0..clip.size - sound.size).maxBy { correlation(sound, clip.subList(it, it + sound.size)) }
        return lag.toDouble() / WINDOWS_PER_SECOND
    }

    private fun correlation(a: List<Double>, b: List<Double>): Double {
        val x = a.map { it - a.average() }
        val y = b.map { it - b.average() }
        val energy = sqrt(x.sumOf { it * it } * y.sumOf { it * it })
        return if (energy == 0.0) 0.0 else x.indices.sumOf { x[it] * y[it] } / energy
    }

    private fun ok(result: OpResult): OpResult.Ok {
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }

    private companion object {
        const val W = 640
        const val H = 360
        const val FPS = 10
        const val RATE = 48_000
        const val WINDOWS_PER_SECOND = 100
        const val FROM = 0.5f
        val MUSIC = File("assets/Sounds/Music/neon_arcade_nights.ogg")
        const val START = -2f
        const val SPEED = 2f
        const val FOV = 60f
        const val DISTANCE = 6f
        val PIXELS_PER_METRE = H / 2f / ((DISTANCE - 0.25f) * tan(FOV / 2f * PI.toFloat() / 180f))
    }
}
