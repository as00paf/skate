package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.GameBuilds
import com.pafoid.skate.editor.operations.GameLaunch
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.editor.operations.PlayRequest
import com.pafoid.skate.editor.operations.SheetCell
import com.pafoid.skate.engine.render.capture.CapturedFrame
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory

/** Stands in for the game: `exit <code>`, `crash`, `sleep` (never quits), `ack-sleep` (creates `$ACK` first, then never quits). */
object PlayChildMain {
    @JvmStatic
    fun main(args: Array<String>) {
        println("env ${System.getenv("SKATE_TEST_VALUE")}")
        when (args.firstOrNull()) {
            "exit" -> System.exit(args[1].toInt())
            "crash" -> throw IllegalStateException("child crashed")
            "ack-sleep" -> {
                File(System.getenv("ACK")).writeText("")
                Thread.sleep(60_000)
            }
            else -> Thread.sleep(60_000)
        }
    }
}

/** The game in a real child JVM: exit codes, output files, environment, the timeout kill and the automation acknowledgement. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ProcessGamePlayerTest {
    private val dir = createTempDirectory("skate-play-process").toFile()
    private val player = ProcessGamePlayer(pollMillis = 20)

    private fun location(c: Class<*>) = File(c.protectionDomain.codeSource.location.toURI()).path

    /** The test classes and the Kotlin library only: the whole test classpath can pass Windows' command-line limit. */
    private fun launch(vararg args: String) = GameLaunch(
        listOf(GameBuilds.currentJava().path, "-cp", listOf(location(PlayChildMain::class.java), location(KotlinVersion::class.java)).joinToString(File.pathSeparator), PlayChildMain::class.java.name) + args,
        dir,
        dir,
    )

    private fun request(launch: GameLaunch, timeout: Double, env: Map<String, String> = emptyMap(), ack: File? = null, noAck: Double = timeout) =
        PlayRequest(launch, env, timeout, File(dir, "out.log"), File(dir, "err.log"), ack, noAck)

    @AfterAll
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun Exit_ReportsTheCode_AndTheOutputGoesToFiles_WithTheEnvironment() {
        val end = player.play(request(launch("exit", "3"), 60.0, mapOf("SKATE_TEST_VALUE" to "42")))
        assertEquals(3, end.exitCode)
        assertFalse(end.timedOut)
        assertEquals("env 42", File(dir, "out.log").readText().trim())
    }

    @Test
    fun Crash_ExitsNonZero_WithTheStackOnStderr() {
        val end = player.play(request(launch("crash"), 60.0))
        assertEquals(1, end.exitCode)
        assertTrue(File(dir, "err.log").readText().contains("Exception in thread \"main\" java.lang.IllegalStateException: child crashed"))
    }

    @Test
    fun Hang_IsKilledAfterTheTimeout() {
        val end = player.play(request(launch("sleep"), 1.5))
        assertTrue(end.timedOut)
        assertNull(end.exitCode)
        assertTrue(end.wallSeconds in 1.5..15.0, "${end.wallSeconds}")
    }

    @Test
    fun NoAcknowledgement_StopsAtTheShorterTime_AnAcknowledgedGameGetsTheFullTimeout() {
        val ack = File(dir, "ack.jsonl").apply { delete() }
        val ignored = player.play(request(launch("sleep"), 30.0, ack = ack, noAck = 1.0))
        assertTrue(ignored.timedOut && ignored.wallSeconds < 20.0, "stopped at the no-acknowledgement time: ${ignored.wallSeconds}")

        val env = mapOf("ACK" to ack.absolutePath)
        val acked = player.play(request(launch("ack-sleep"), 6.0, env, ack = ack, noAck = 5.0))
        assertTrue(acked.timedOut)
        assertTrue(ack.isFile)
        assertTrue(acked.wallSeconds >= 6.0, "the acknowledged game runs until the full timeout: ${acked.wallSeconds}")
    }

    @Test
    fun MissingExecutable_IsAClearFailure() {
        val error = assertThrows(OpFailure::class.java) { player.play(request(GameLaunch(listOf(File(dir, "no-game.exe").path), dir, dir), 1.0)) }
        assertTrue(error.message!!.startsWith("Could not start the game"), error.message)
    }

    @Test
    fun Sheet_ReadsPngAndJpegFrames_AndSkipsUnreadableOnes() {
        val png = File(dir, "a.png").also { CaptureImages.writePng(CapturedFrame(8, 4, ByteArray(8 * 4 * 4) { 0x30 }), it) }
        val jpg = File(dir, "b.jpg").also { ImageIO.write(BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), "jpg", it) }
        val bad = File(dir, "c.jpg").apply { writeText("not an image") }
        val sheet = File(dir, "sheet.png")
        assertTrue(player.writeSheet(listOf(SheetCell(png, "1 s"), SheetCell(jpg, "2 s"), SheetCell(bad, "3 s")), sheet))
        val image = ImageIO.read(sheet)
        assertEquals(CaptureImages.layout(2, 8, 4).width, image.width, "two readable cells")
        assertFalse(player.writeSheet(listOf(SheetCell(bad, "x")), File(dir, "none.png")))
        assertEquals(0x30, ProcessGamePlayer.read(png)!!.rgba[0].toInt())
    }
}
