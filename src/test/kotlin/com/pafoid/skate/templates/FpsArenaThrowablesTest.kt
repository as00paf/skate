package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AreaEffectComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.WhiteOutOverlay
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class FpsArenaThrowablesTest {
    private val fired = LinkedHashMap<String, Int>()
    private val blasts = ArrayList<Int>()
    private val seen = HashSet<String>()
    private var frameNow = 0
    private var whitest = 0f
    private var whiteAtTheEnd = 1f
    private val fireballs = LinkedHashMap<Int, Int>()
    private var smoked = false
    private var burned = false
    private var trailed = false

    private fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

    private fun Scene.prepared() = apply {
        val enemies = children.filter { it.name.startsWith("Enemy_") }
        enemies.drop(1).forEach { removeChild(it) }
        removeChild(named(FpsArenaTemplate.START_COVER))
        enemies.first().requireComponent<AiComponent>().enabled = false
        val player = named(FpsArenaTemplate.PLAYER)
        player.requireComponent<WeaponHolderComponent>().apply {
            weapons.clear()
            weapons += WEAPONS
        }
        AMMO.forEach { player.requireComponent<InventoryComponent>().inventory.put(ItemStack(it, 2)) }
    }

    private fun watch(now: Scene) {
        val areas = now.children.mapNotNull { it.getComponent<AreaEffectComponent>() }
        smoked = smoked || areas.any { it.blocksSight && it.reach == 4f }
        burned = burned || areas.any { it.damagePerSecond > 0f }
        now.children.filter { it.getComponent<ProjectileComponent>() != null }.forEach { shot ->
            val id = shot.requireComponent<ProjectileComponent>().weaponId
            if (shot.getComponent<RenderComponent>() != null) seen += id
            trailed = trailed || (shot.getComponent<ParticleEmitter>()?.runtime?.pool?.count ?: 0) > 5
        }
        now.children.filter { it.name == "Explosion:fireball" }
            .forEach { fireballs.putIfAbsent(it.requireComponent<ParticleEmitter>().seed, frameNow) }
        val white = now.findByTag(WhiteOutOverlay.NAME).firstOrNull()?.children?.first()
        whiteAtTheEnd = white?.getComponent<UIElementComponent>()?.opacity ?: 0f
        whitest = maxOf(whitest, whiteAtTheEnd)
    }

    private fun EditorSession.play(folder: File) {
        val created = ProjectLifecycleOps.create.invoke(this, buildJsonObject {
            put("name", "FpsThrow")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val serializer = engine.serializer
        val saved = ScenePlaySnapshot.capture(scene(FpsArenaTemplate.SCENE_NAME), serializer)
        val scene = saved.decode(serializer).prepared()
        val host = playEngine()
        val events = host.engine.eventSystem
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / 60f, InputTimeline.parse(INPUT)).play(world, LAST_FRAME) { frame ->
                frameNow = frame
                if (frame == 0) {
                    events.subscribe<WeaponFired> { fired[it.weaponId] = frameNow }
                    events.subscribe<Exploded> { blasts += frameNow }
                }
                if (frame == BARREL_FRAME) {
                    val barrel = requireNotNull(host.engine.sceneManager.currentScene).named("Barrel_1")
                    events.publish(HitEvent(null, barrel, 100f))
                }
                watch(requireNotNull(host.engine.sceneManager.currentScene))
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    @Test
    fun EachThrowable_DoesItsOwnThing_InTheGeneratedProject() {
        val folder = createTempDirectory("skate-fps-throw").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            session.play(folder)
        } finally {
            session.close()
            folder.deleteRecursively()
        }
        assertEquals(WEAPONS, fired.keys.toList())
        assertEquals(WEAPONS.toSet(), seen, "every shot shows its prefab")
        val (frag, c4, rocket) = blasts
        assertEquals(4, blasts.size, "frag, C4, rocket and barrel")
        assertEquals(blasts.map { it + 1 }, fireballs.values.toList(), "each shows one fireball at once")
        assertTrue(frag - fired.getValue(WeaponSamples.FRAG) in 179..181, "frag after ${frag - fired.getValue("frag")}")
        assertTrue(c4 in TRIGGER_FRAME..TRIGGER_FRAME + 1, "C4 at $c4")
        val flight = rocket - fired.getValue(WeaponSamples.ROCKET)
        assertTrue(flight in 10..90, "rocket after $flight")
        assertTrue(trailed, "the rocket leaves a trail")
        assertTrue(smoked && burned, "smoke $smoked, fire $burned")
        assertTrue(whitest > 0.5f, "whitest $whitest")
        assertEquals(0f, whiteAtTheEnd)
    }

    private companion object {
        val WEAPONS = listOf(
            WeaponSamples.FRAG, WeaponSamples.FLASH, WeaponSamples.SMOKE, WeaponSamples.MOLOTOV, WeaponSamples.C4,
            WeaponSamples.ROCKET,
        )
        val AMMO = listOf(
            WeaponSamples.AMMO_FRAG, WeaponSamples.AMMO_FLASH, WeaponSamples.AMMO_SMOKE, WeaponSamples.AMMO_MOLOTOV,
            WeaponSamples.AMMO_C4, WeaponSamples.AMMO_ROCKETS,
        )
        const val STEP = 60
        const val TRIGGER_FRAME = 420
        const val BARREL_FRAME = 580
        const val LAST_FRAME = 620
        private fun tap(frame: Int, action: String) = """{"frame": $frame, "action": "$action", "tap": true}"""

        val INPUT = buildList {
            WEAPONS.dropLast(1).forEachIndexed { i, _ ->
                if (i > 0) add(tap(i * STEP + 5, FpsArenaTemplate.NEXT_ACTION))
                add(tap(i * STEP + 40, FpsArenaTemplate.FIRE_ACTION))
            }
            add(tap(TRIGGER_FRAME, FpsArenaTemplate.AIM_ACTION))
            add(tap(TRIGGER_FRAME + 10, FpsArenaTemplate.NEXT_ACTION))
            add(tap(TRIGGER_FRAME + 60, FpsArenaTemplate.FIRE_ACTION))
        }.joinToString("\n")
    }
}
