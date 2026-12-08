package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.Collider3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.DiedEvent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.combat.Combat
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * GPL-28 (docs/testing/GPL-28.md): the Feature Showcase's combat demo on a real (Bullet) physics world: the turret's
 * bolts hit the Mannequin, the hammer and the mine break their crates, and the Walker's attacks reach the sparring crate.
 */
class FeatureShowcaseCombatTest {

    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    private val physics: IPhysics3D = PhysicsBackends.create(PhysicsBackend.BULLET)

    @AfterEach
    fun tearDown() = physics.destroy()

    private fun obj(name: String) = scene.findFirstByName(name)!!
    private fun hp(name: String) = obj(name).getComponent<HealthComponent>()!!.current

    @Test
    fun `the combat demo hurts the Mannequin and breaks both crates, and the Walker hits the sparring crate`() {
        val names = listOf(FeatureShowcase.ITEMS_WEARER, FeatureShowcase.MELEE_CRATE, FeatureShowcase.AREA_CRATE, FeatureShowcase.SPARRING_CRATE)
        physics.setGravity(Vector3f())
        TransformSystem().also { it.init(scene) }.update(0f)
        names.map(::obj).forEach { assertTrue(it.components.any { c -> c is Collider3D }, "${it.name} has a collider"); physics.add(it) }
        physics.step(1f / 60f)

        val events = EventSystem()
        val died = ArrayList<GameObject>()
        val hitBy = ArrayList<Pair<String, String>>()
        events.subscribe<DiedEvent> { died += it.target }
        events.subscribe<HitEvent> { hitBy += (it.attacker?.name ?: "") to it.target.name }
        HealthSystem(events)
        val queries = ScenePhysicsQueries.of(physics)
        val combat = CombatSystem(events) { queries }.also { it.init(scene) }
        scene.isRunning = true
        repeat((13f * 60f).toInt()) { combat.update(1f / 60f) } // 13 s

        assertTrue(hitBy.any { it == FeatureShowcase.COMBAT_TURRET to FeatureShowcase.ITEMS_WEARER }, "the turret hits the Mannequin")
        assertTrue(hp(FeatureShowcase.ITEMS_WEARER) < 65f, "${hp(FeatureShowcase.ITEMS_WEARER)}")
        assertTrue(FeatureShowcase.MELEE_CRATE in died.map { it.name }, "the hammer breaks its crate: $hitBy")
        assertTrue(FeatureShowcase.AREA_CRATE in died.map { it.name }, "the mine breaks its crate: $hitBy")
        assertTrue(hitBy.none { it.second == FeatureShowcase.SPARRING_CRATE }, "nothing hits the sparring crate by itself")

        // The Walker's three attacks, as its G, H and V presses make them: it faces the sparring crate.
        val walker = obj(FeatureShowcase.WALKER)
        val parts = listOf(FeatureShowcase.WALKER_MELEE, FeatureShowcase.WALKER_RANGED, FeatureShowcase.WALKER_AREA).map { n -> walker.children.single { it.name == n } }
        val attacks = parts.map { it.getComponent<AttackComponent>()!! }
        TransformSystem().also { it.init(scene) }.update(0f)
        parts.forEach { assertEquals(walker, combat.characterOf(it), "the Walker attacks") }
        assertEquals(listOf(Combat.MELEE, Combat.RANGED, Combat.AREA), attacks.map { it.actionId })
        assertEquals(listOf(AttackKind.MELEE, AttackKind.RANGED, AttackKind.AREA), attacks.map { it.kind })
        val crate = obj(FeatureShowcase.SPARRING_CRATE)
        val toCrate = Vector3f(crate.getComponent<com.pafoid.skate.engine.ecs.components.Transform>()!!.translation)
            .sub(walker.getComponent<com.pafoid.skate.engine.ecs.components.Transform>()!!.translation).also { it.y = 0f }.normalize()
        parts.zip(attacks).forEach { (part, a) ->
            val request = combat.requestOf(part, a)!!.copy(direction = toCrate)
            assertEquals(walker, request.attacker)
            assertEquals(listOf(crate), combat.resolve(queries, request), "${a.kind}")
        }
        val left = hp(FeatureShowcase.SPARRING_CRATE)
        assertTrue(left > 0f && left < 60f - 20f - 10f, "melee and ranged in full, and some of the area blast: $left left")
    }
}
