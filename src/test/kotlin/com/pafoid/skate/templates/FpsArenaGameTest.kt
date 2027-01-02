package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.HeadlessPlayEngine
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.util.Properties
import kotlin.io.path.createTempDirectory
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FpsArenaGameTest {
    private val dir = createTempDirectory("skate-fps-game").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "FpsGame")
            put("folder", dir.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private class Frame(val number: Int, val scene: Scene, val physics: PhysicsSystem) {
        val player: GameObject = scene.named(FpsArenaTemplate.PLAYER)
        val health: HealthComponent = player.requireComponent()
        val seconds: Float get() = number / FPS.toFloat()
        val enemies: List<GameObject>
            get() = scene.children.filter { it.name.startsWith("Enemy_") && feet(it).y > -5f && !dead(it) }

        private fun dead(go: GameObject) = go.requireComponent<HealthComponent>().dead
    }

    private fun play(
        seconds: Float,
        input: List<String> = emptyList(),
        sceneName: String = FpsArenaTemplate.SCENE_NAME,
        host: HeadlessPlayEngine = session.playEngine(),
        eachFrame: (Frame) -> Unit,
    ) {
        val serializer = session.engine.serializer
        val scene = session.scene(sceneName)
        scene.children.filter { it.getComponent<DestructibleComponent>() != null }.forEach { it.guid = it.name }
        host.engine.random.reseed(GAME_SEED)
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            val physics = requireNotNull(host.engine.systemManager.getSystem<PhysicsSystem>())
            val player = ScenePlayer(1f / FPS, InputTimeline.parse(input.joinToString("\n")))
            player.play(world, (seconds * FPS).toInt()) { frame ->
                if (frame > 0) eachFrame(Frame(frame, requireNotNull(host.engine.sceneManager.currentScene), physics))
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    private fun aim(frame: Frame, at: Vector3f, yawError: Float = 0f, pitchError: Float = 0f) {
        val eye = feet(frame.player).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
        val to = Vector3f(at).sub(eye)
        val controller = frame.player.requireComponent<PlayerController>()
        controller.aimYaw = atan2(to.x, to.z) + Math.toRadians(yawError.toDouble()).toFloat()
        controller.aimPitch = Math.toDegrees(-atan2(to.y, hypot(to.x, to.z)).toDouble()).toFloat() + pitchError
    }

    @Test
    fun Idle_ThePlayerLoses() {
        var died = Float.NaN
        var hint = ""
        play(30f) { f ->
            if (died.isNaN() && f.health.dead) died = f.seconds
            hint = f.scene.named("HintText").requireComponent<UITextComponent>().key
        }
        assertTrue(died in 16f..30f, "time to read, then a loss: $died s")
        assertEquals("fps.lost", hint)
    }

    @Test
    fun Range_ABrokenTargetIsCountedOnceAndComesBackWhole() {
        val name = FpsRange.targetName(10)
        val shots = listOf(0.3f, 0.7f, 1.1f, 1.5f)
            .map { """{"t": $it, "action": "${FpsArenaTemplate.FIRE_ACTION}", "tap": true}""" }
        var broke = false
        var standing = emptyList<Boolean>()
        var remains = true
        var counted = emptyList<String>()
        play(7f, shots, FpsRange.SCENE_NAME) { f ->
            standing = f.scene.children.filter { it.name == name }.map { it.isVisible }
            remains = f.scene.children.any { it.name == "$name (remains)" }
            counted = f.scene.named("RangeDown").requireComponent<UITextComponent>().args
            if (standing == listOf(false)) broke = true
        }
        assertTrue(broke, "the shots break the target")
        assertEquals(listOf(true), standing)
        assertFalse(remains, "the remains are gone")
        assertEquals(listOf("1"), counted)
    }

    private fun firstTime(known: Float, frame: Frame, happened: Boolean) =
        if (known.isNaN() && happened) frame.seconds else known

    @Test
    fun NobodyAttacks_UntilThePanelClosesOrThePlayerMoves_AfterARestartToo() {
        fun Frame.panelShown() = scene.named(Instructions.PANEL).requireComponent<UIElementComponent>().visible
        fun Frame.hunters() = enemies.filter { it.requireComponent<AiComponent>().target != null }
        val moves = listOf(
            """{"t": 14, "action": "${FpsArenaTemplate.RESTART_ACTION}", "tap": true}""",
            """{"t": 18, "action": "${CharacterActions.MOVE_X}", "value": 1}""",
            """{"t": 18.2, "action": "${CharacterActions.MOVE_X}", "value": 0}""",
        )
        var closed = Float.NaN
        var restarted = Float.NaN
        var hunted = Float.NaN
        var hurt = Float.NaN
        play(30f, moves) { f ->
            closed = firstTime(closed, f, !f.panelShown())
            restarted = firstTime(restarted, f, f.seconds > 14.5f && f.panelShown())
            val waiting = f.panelShown() && f.seconds !in 13.9f..14.5f && f.seconds < 18f
            if (waiting) {
                assertEquals(emptyList<GameObject>(), f.hunters(), "hunted at ${f.seconds} s")
                assertEquals(FpsArenaTemplate.PLAYER_HEALTH, f.health.current, "hurt at ${f.seconds} s")
            }
            hunted = firstTime(hunted, f, f.seconds > 18f && f.hunters().isNotEmpty())
            hurt = firstTime(hurt, f, f.seconds > 18f && f.health.current < f.health.max)
        }
        assertEquals(12f, closed, 0.5f, "the panel closes by itself")
        assertEquals(14.5f, restarted, 0.5f, "the panel is back after a restart")
        assertEquals(20f, hunted, 0.5f, "a move sends the wave before the panel closes")
        assertTrue(hurt < 30f, "the restarted enemies attack: $hurt s")
    }

    @Test
    fun OnAGamepad_ThePanelNamesOnlyWhatItCanDo() {
        var map: ActionMap? = null
        play(0.1f) { map = session.playEngine().engine.systemManager.getSystem<InputSystem>()?.actionMap }
        val keyboard = Regex("""\b(Shift|Space|Ctrl|Control|Escape|Mouse|mouse|Souris|souris|[WSDEQRH1-4])\b""")
        listOf("strings.properties", Instructions.FR_STRINGS_FILE).forEach { file ->
            val table = Properties().apply { dir.walkTopDown().first { it.name == file }.reader().use(::load) }
            val texts = ActionPlaceholders({ map }, { InputScheme.GAMEPAD }, table::getProperty)
            val lines = FpsArenaTemplate.instructions.allLines.associate { line ->
                line.id to texts.expand(table.getProperty(texts.keyFor(Instructions.lineKey(line.id))))
            }
            val wrong = lines.filterValues { keyboard.containsMatchIn(it) || "{action" in it }
            assertEquals(emptyMap<String, String>(), wrong, file)
            assertFalse(lines.getValue("run").startsWith("LT"), "the trigger only aims: $lines")
        }
    }

    @Test
    fun StandingBeginner_ClearsTheFirstWave() {
        repeat(2) { seed ->
            val beginner = Beginner(Random(seed))
            var wave = 1
            var health = FpsArenaTemplate.PLAYER_HEALTH
            HeadlessPlayEngine(session.runProject()).use { own ->
                play(45f, host = own) { f ->
                    beginner.play(f)
                    val now = f.scene.named("WaveText").requireComponent<UITextComponent>().args.first().toInt()
                    if (now == 2 && wave == 1) health = f.health.current
                    wave = maxOf(wave, now)
                }
            }
            assertTrue(wave >= 2, "aim seed $seed stayed on wave $wave")
            assertTrue(health >= FpsArenaTemplate.PLAYER_HEALTH * 0.2f, "aim seed $seed left wave 1 with $health")
        }
    }

    private inner class Beginner(private val random: Random) {
        private var target: GameObject? = null
        private var seenFor = 0f
        private var next = 0f
        private var yawError = 0f
        private var pitchError = 0f

        fun play(f: Frame) {
            val seen = f.enemies.filter { sees(f, it) }.minByOrNull { feet(it).distance(feet(f.player)) }
            if (seen !== target) seenFor = 0f
            target = seen
            if (seen == null) return
            seenFor += 1f / FPS
            aim(f, chest(seen), yawError, pitchError)
            if (seenFor <= REACTION || f.seconds <= next) return
            next = f.seconds + SHOT_INTERVAL
            yawError = spread()
            pitchError = spread()
            fire(f.player)
        }

        private fun sees(f: Frame, enemy: GameObject): Boolean {
            val eye = feet(f.player).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
            val hit = f.physics.queries.raycast(eye, chest(enemy), excludeBody = CharacterBodies.of(f.player))
            return hit?.gameObject === enemy
        }

        private fun chest(go: GameObject) = feet(go).add(0f, 1.2f, 0f)

        private fun spread() = (random.nextFloat() * 2f - 1f) * AIM_ERROR

        private fun fire(player: GameObject) {
            val holder = player.requireComponent<WeaponHolderComponent>()
            val inventory = player.requireComponent<InventoryComponent>().inventory
            val loaded = holder.magazines[WeaponSamples.PISTOL] ?: 0
            val spent = loaded + Ammo.reserve(inventory, WeaponSamples.AMMO_PISTOL) == 0
            if (holder.active == 0 && spent) holder.requestSwitch(1)
            holder.requestFire()
        }
    }

    private companion object {
        const val GAME_SEED = 1L
        const val FPS = 60
        const val REACTION = 0.7f
        const val SHOT_INTERVAL = 0.35f
        const val AIM_ERROR = 4f

        fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

        fun feet(go: GameObject): Vector3f = Vector3f(requireNotNull(CharacterBodies.of(go)).getWorldPosition())
    }
}
