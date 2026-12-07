package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.*
import org.joml.Vector3f
import org.joml.Vector4f
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * The "Tetris" template (TLG-03, EDT-59, overhauled by TLG-30): a 3D Tetris whose rules live in a Kotlin script
 * (`Assets/Scripts/tetris.kts`) driving a pool of glowing cube entities, with a landing ghost, a next-piece preview,
 * a HUD and an in-game game-over panel that hands over to a game-over scene. See docs/samples.md.
 */
object TetrisTemplate : ProjectTemplate {
    const val ID = "tetris"
    const val SCENE_NAME = "Game"
    // Not under /samples/tetris/: stale tools/cli/build/resources from before EDT-59 still hold old copies there and
    // shadow these on the CLI test classpath (TLG-30)
    const val SCRIPT_RESOURCE = "/templates/tetris/tetris.kts"
    const val SCRIPT_FILE = "tetris.kts"
    const val GAME_OVER_SCENE = "GameOver"
    const val GAME_OVER_RESOURCE = "/templates/tetris/gameover.kts"
    const val GAME_OVER_SCRIPT_FILE = "gameover.kts"
    const val COLS = 10
    const val ROWS = 20
    const val POOL_SIZE = COLS * ROWS + 4

    /** A generated sound: a falling tone from [hz] (to [toHz]) lasting [seconds], played at [volume]. */
    private class Tone(val hz: Double, val toHz: Double, val seconds: Double, val volume: Float)
    private val SFX = linkedMapOf(
        "SfxMove" to Tone(880.0, 880.0, 0.03, 0.15f),
        "SfxRotate" to Tone(1200.0, 1500.0, 0.05, 0.2f),
        "SfxLock" to Tone(330.0, 220.0, 0.12, 0.5f),
        "SfxClear" to Tone(660.0, 990.0, 0.25, 0.6f),
        "SfxTetris" to Tone(523.0, 1046.0, 0.6, 0.7f),
        "SfxOver" to Tone(220.0, 80.0, 0.9, 0.7f),
    )
    val SOUND_NAMES: List<String> get() = SFX.keys.toList()

    /** The texts the script updates or shows, by entity name. */
    val HUD_TEXTS = listOf("ScoreText", "LinesText", "LevelText", "BestText")
    val OVERLAY_TEXTS = listOf("PausedText", "GameOverText", "FinalScoreText", "RestartText")

    // Piece colours, also used for the frame and backdrop accents (I, O, T, S, Z, J, L)
    private val CYAN = Vector4f(0.10f, 0.90f, 1.00f, 1f)
    private val MAGENTA = Vector4f(1.00f, 0.25f, 0.75f, 1f)
    private val YELLOW = Vector4f(1.00f, 0.88f, 0.10f, 1f)

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CUBE
    override val sceneNames = listOf(SCENE_NAME, GAME_OVER_SCENE)
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", "Assets/Scripts/$GAME_OVER_SCRIPT_FILE") +
        SFX.keys.map { "Assets/Sounds/$it.wav" }

    private val strings = listOf(
        "tetris.score=Score  %s",
        "tetris.lines=Lines  %s",
        "tetris.level=Level  %s",
        "tetris.best=Best  %s",
        "tetris.next=NEXT",
        "tetris.controls.move=Left / Right   move",
        "tetris.controls.rotate=Up or X   rotate,  Z   back",
        "tetris.controls.drop=Down   soft drop,  Space   hard drop",
        "tetris.controls.other=P   pause,  R   restart",
        "tetris.paused=PAUSED  (P to resume)",
        "tetris.over=GAME OVER",
        "tetris.over.score=Score %s   Lines %s",
        "tetris.over.hint=Press R to play again",
        "tetris.gameover.title=GAME OVER",
        "tetris.gameover.hint=Press R to play again",
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scriptsDir = scriptsDir(ctx)
        copyResource(SCRIPT_RESOURCE, File(scriptsDir, SCRIPT_FILE))
        copyResource(GAME_OVER_RESOURCE, File(scriptsDir, GAME_OVER_SCRIPT_FILE))
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
        SFX.forEach { (name, tone) -> writeTone(File(ctx.assetsDir, "Sounds/$name.wav").also { it.parentFile.mkdirs() }, tone) }
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val scriptsDir = scriptsDir(ctx)
        val assetsPrefix = ctx.assetsDir.absolutePath + File.separator
        return listOf(
            game(File(scriptsDir, SCRIPT_FILE).absolutePath, assetsPrefix),
            gameOver(File(scriptsDir, GAME_OVER_SCRIPT_FILE).absolutePath),
        )
    }

    override fun configure(project: Project) {
        project.description = "Tetris driven by a Kotlin script"
    }

    private fun scriptsDir(ctx: TemplateContext) = File(ctx.assetsDir, "Scripts").also { it.mkdirs() }

    private fun copyResource(resource: String, target: File) {
        val input = TetrisTemplate::class.java.getResourceAsStream(resource) ?: error("Missing resource $resource")
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
    }

    /** A cube; [glow] adds an emissive copy of its colour so it stays bright whatever the light. */
    private fun cube(name: String, pos: Vector3f, half: Vector3f, color: Vector4f, glow: Float = 0f) = GameObject(name)
        .addComponent(Transform(pos, half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(
            baseColor = Vector4f(color), roughnessFactor = 0.35f,
            emissiveFactor = Vector3f(color.x, color.y, color.z).mul(glow),
        )))

    private fun canvas(name: String) = GameObject(name).addComponent(UICanvasComponent())

    /** A line of text whose centre is [x] px from the screen centre and whose top is [y] px from the top. */
    private fun text(
        name: String, key: String, y: Float, size: Float, args: List<String> = emptyList(),
        x: Float = 0f, color: Vector4f = Vector4f(1f), visible: Boolean = true,
    ) = GameObject(name)
        .addComponent(UIElementComponent(visible = visible).placed(0.5f, 0f, x, y, 900f, size * 1.4f))
        .addComponent(UITextComponent(key, args, Vector4f(color), size, alignX = 0.5f))

    // The camera sees the board at about 43 px per metre on a 1920 x 1080 canvas: the side panels sit just outside it.
    private const val LEFT_PANEL_X = -560f
    private const val RIGHT_PANEL_X = 413f

    private fun hud() = canvas("Hud").also {
        it.addChild(text("ScoreText", "tetris.score", 150f, 56f, listOf("0"), LEFT_PANEL_X, YELLOW))
        it.addChild(text("LinesText", "tetris.lines", 240f, 44f, listOf("0"), LEFT_PANEL_X))
        it.addChild(text("LevelText", "tetris.level", 310f, 44f, listOf("1"), LEFT_PANEL_X))
        it.addChild(text("BestText", "tetris.best", 380f, 44f, listOf("0"), LEFT_PANEL_X, CYAN))
        listOf("move", "rotate", "drop", "other").forEachIndexed { i, key ->
            it.addChild(text("Controls_$key", "tetris.controls.$key", 640f + i * 48f, 30f, x = LEFT_PANEL_X,
                color = Vector4f(0.8f, 0.85f, 1f, 1f)))
        }
        it.addChild(text("NextLabel", "tetris.next", 220f, 48f, x = RIGHT_PANEL_X, color = MAGENTA))
        it.addChild(text("PausedText", "tetris.paused", 480f, 56f, color = YELLOW, visible = false))
        it.addChild(text("GameOverText", "tetris.over", 360f, 96f, color = MAGENTA, visible = false))
        it.addChild(text("FinalScoreText", "tetris.over.score", 500f, 52f, listOf("0", "0"), color = YELLOW, visible = false))
        it.addChild(text("RestartText", "tetris.over.hint", 590f, 44f, visible = false))
    }

    private fun gameOver(scriptPath: String): Scene {
        val scene = Scene(GAME_OVER_SCENE)
        scene.addComponent(EnvironmentComponent(renderSky = false, renderFog = false, ambientIntensity = 0.5f))
        scene.children.add(
            GameObject("Camera").addComponent(CameraComponent(isDefault = true)).addComponent(Transform(Vector3f(0f, 0f, 10f)))
        )
        scene.children.add(cube("Backdrop", Vector3f(0f, 0f, -4f), Vector3f(20f, 12f, 0.2f), Vector4f(0.12f, 0.04f, 0.22f, 1f), 1f))
        scene.children.add(canvas("Menu").also {
            it.addChild(text("Title", "tetris.gameover.title", 380f, 120f, color = MAGENTA))
            it.addChild(text("Hint", "tetris.gameover.hint", 560f, 56f, color = YELLOW))
        })
        scene.children.add(GameObject("GameOverController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun writeTone(file: File, tone: Tone) {
        val rate = 22050
        val n = (rate * tone.seconds).toInt()
        val data = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
        var phase = 0.0
        repeat(n) {
            val t = it.toDouble() / n
            phase += 2 * PI * (tone.hz + (tone.toHz - tone.hz) * t) / rate
            data.putShort((sin(phase) * 9000 * (1.0 - t)).toInt().toShort())
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36 + data.capacity()).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(data.capacity())
        file.writeBytes(header.array() + data.array())
    }

    private fun game(scriptPath: String, assetsPrefix: String): Scene {
        val scene = Scene(SCENE_NAME)
        // No sky or fog: the colours come from the emissive backdrop, frame and pieces
        scene.addComponent(EnvironmentComponent(renderSky = false, renderFog = false, ambientIntensity = 0.5f))
        scene.children.add(SceneSun.create())
        scene.children.add(
            GameObject("Camera").addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(Vector3f(0f, 9.5f, 30f)))
        )
        // Backdrop: horizontal bands from deep violet at the top to blue at the bottom, behind everything
        val bands = 6
        repeat(bands) { i ->
            val t = i / (bands - 1f)
            val color = Vector4f(0.22f - 0.14f * t, 0.05f + 0.06f * t, 0.32f + 0.10f * t, 1f)
            scene.children.add(cube("Backdrop_$i", Vector3f(0f, 9.5f + 15f - (i + 0.5f) * 5f, -4f), Vector3f(32f, 2.5f, 0.2f), color, 1f))
        }
        // The well behind the board, and a glowing frame around it
        scene.children.add(cube("Well", Vector3f(0f, 9.5f, -0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.1f), Vector4f(0.03f, 0.03f, 0.08f, 1f)))
        scene.children.add(cube("WallLeft", Vector3f(-5.4f, 9.3f, 0f), Vector3f(0.4f, 10.3f, 0.45f), CYAN, 0.8f))
        scene.children.add(cube("WallRight", Vector3f(5.4f, 9.3f, 0f), Vector3f(0.4f, 10.3f, 0.45f), CYAN, 0.8f))
        scene.children.add(cube("Floor", Vector3f(0f, -0.9f, 0f), Vector3f(5.8f, 0.4f, 0.45f), MAGENTA, 0.8f))
        // The next piece sits in a small panel right of the board
        scene.children.add(cube("NextPanel", Vector3f(9.5f, 13.5f, -0.8f), Vector3f(3f, 2.5f, 0.1f), Vector4f(0.03f, 0.03f, 0.08f, 1f)))

        val block = Vector4f(0.2f, 0.8f, 0.9f, 1f)
        repeat(POOL_SIZE) { scene.children.add(cube("Cell_$it", Vector3f(0f, -1000f, 0f), Vector3f(0.46f), block, 0.3f)) }
        repeat(4) { scene.children.add(cube("Ghost_$it", Vector3f(0f, -1000f, 0f), Vector3f(0.3f), block, 0.2f)) }
        repeat(4) { scene.children.add(cube("Next_$it", Vector3f(0f, -1000f, 0f), Vector3f(0.46f), block, 0.3f)) }
        // Dims the board when paused or over (the script moves it in front of the board)
        scene.children.add(cube("Shade", Vector3f(0f, -1000f, 0.8f), Vector3f(COLS / 2f, ROWS / 2f, 0.05f), Vector4f(0.02f, 0.01f, 0.05f, 1f)))

        SFX.forEach { (name, tone) ->
            scene.children.add(
                GameObject(name).addComponent(Transform())
                    .addComponent(AudioComponent(assetsPrefix + "Sounds/$name.wav", is3D = false, volume = tone.volume, playOnAwake = false))
            )
        }
        scene.children.add(hud())
        scene.children.add(GameObject("TetrisController").addComponent(ScriptComponent(scriptPath)))
        return scene
    }
}
