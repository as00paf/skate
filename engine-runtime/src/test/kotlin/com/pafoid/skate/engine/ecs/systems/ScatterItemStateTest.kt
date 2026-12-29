package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.save.GameSaves
import com.pafoid.skate.engine.assets.save.SaveGameStore
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.Biome
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.terrain.TerrainPreset
import com.pafoid.skate.engine.terrain.scatter.ChunkStateDelta
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import com.pafoid.skate.engine.utils.AssetsResolver
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ScatterItemStateTest {
    @TempDir
    lateinit var project: File

    private inner class Rig(
        running: Boolean = true,
        resolver: ScatterPrefabResolver = ScatterPrefabResolver { GameObject("Crate").addComponent(Transform()) },
    ) {
        val scene = Scene("scatter").also { it.isRunning = running }
        val terrain = TerrainComponent(sizeMetres = 64f, sampleSpacing = 1f, chunkQuads = 16).apply {
            applyPreset(TerrainPreset.FLAT)
            biomes.clear()
            biomes.add(Biome(name = "Yard", scatter = listOf(ScatterRule(
                id = "crates", prefab = "Prefabs/crate.prefab", densityPer100m2 = 50f, minSpacing = 2f, maxEntities = 10_000, avoidStamps = false,
            ))))
        }
        val ground = GameObject("Ground").addComponent(Transform()).addComponent(terrain)
        val system = TerrainScatterEntitySystem(resolver)
        val store get() = terrain.runtime.scatterState

        init {
            scene.addChild(ground)
            terrain.runtime.ensureBuilt(terrain.key(7L), parallel = false)
            system.init(scene)
            settle()
        }

        /** Enough frames for the spawn budget (32 a frame) to spawn everything wanted. */
        fun settle() = repeat(40) { system.update(0f) }

        val spawned get() = system.spawned(terrain)

        fun keyOf(go: GameObject) = go.requireComponent<ScatterItem>().key.orFail()

        fun inChunk(cx: Int, cz: Int) = spawned.filter { go ->
            go.requireComponent<ScatterItem>().foreignChunk == null && keyOf(go).let { k -> k.cx == cx && k.cz == cz }
        }

        fun reload(cx: Int, cz: Int) {
            val chunk = terrain.runtime.removeChunk(cx, cz).orFail()
            settle()
            assertTrue(inChunk(cx, cz).isEmpty(), "unloaded: its entities are gone")
            terrain.runtime.putChunk(chunk)
            settle()
        }
    }

    @Test
    fun ADestroyedScatterEntity_StaysGone_AfterItsChunkUnloadsAndReloads() {
        val rig = Rig()
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        val count = rig.inChunk(1, 1).size

        crate.destroy()
        rig.system.update(0f)
        assertEquals(ScatterRecordKind.DESTROYED, rig.store.record(key)?.kind)

        rig.reload(1, 1)
        assertEquals(count - 1, rig.inChunk(1, 1).size, "every other crate is back")
        assertTrue(rig.inChunk(1, 1).none { rig.keyOf(it) == key }, "the destroyed one stays gone")
    }

    @Test
    fun Detach_RecordsTaken_AndMakesTheEntityASavedSceneObjectAtTheSameWorldPosition() {
        val rig = Rig()
        rig.ground.requireComponent<Transform>().worldMatrix.translation(100f, 0f, 0f)
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        val local = Vector3f(crate.requireComponent<Transform>().translation)

        assertTrue(crate.requireComponent<ScatterItem>().detach())
        assertEquals(ScatterRecordKind.TAKEN, rig.store.record(key)?.kind)
        assertTrue(crate.parent === rig.scene && !crate.isRuntimeOnly && crate in rig.scene.persistentChildren)
        assertNull(crate.getComponent<ScatterItem>())
        assertEquals(local.x + 100f, crate.requireComponent<Transform>().translation.x, 1e-4f)

        rig.reload(1, 1)
        assertTrue(rig.inChunk(1, 1).none { rig.keyOf(it) == key })
        crate.destroy()
        assertEquals(ScatterRecordKind.TAKEN, rig.store.record(key)?.kind, "once taken, the terrain no longer tracks it")
    }

    @Test
    fun AMovedCrate_IsCapturedWhenItsChunkUnloads_AndComesBackWhereItWasLeft() {
        val rig = Rig()
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        val t = crate.requireComponent<Transform>()
        t.translation.set(-8f, 0.5f, -8f)
        t.rotation.set(0f, 45f, 0f)

        rig.reload(1, 1)
        assertEquals(ScatterRecordKind.CHANGED, rig.store.record(key)?.kind)
        val back = rig.inChunk(1, 1).single { rig.keyOf(it) == key }.requireComponent<Transform>()
        assertEquals(Vector3f(-8f, 0.5f, -8f), back.translation)
        assertEquals(45f, back.rotation.y, 1e-3f)
    }

    @Test
    fun ACrateThrownIntoAnotherChunk_RestsThereAsAForeignItem() {
        val rig = Rig()
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        crate.requireComponent<Transform>().translation.set(20f, 0f, 20f)

        rig.reload(1, 1)
        assertEquals(ScatterRecordKind.MOVED_OUT, rig.store.record(key)?.kind)
        assertTrue(rig.inChunk(1, 1).none { rig.keyOf(it) == key }, "not back home")
        val foreign = rig.spawned.single { rig.keyOf(it) == key }
        assertEquals(
            Vector3f(20f, 0f, 20f), foreign.requireComponent<Transform>().translation, "it rests where it landed",
        )

        foreign.destroy()
        rig.system.update(0f)
        assertTrue(rig.store.delta(3, 3)?.foreign.orEmpty().isEmpty())
        assertEquals(ScatterRecordKind.DESTROYED, rig.store.record(key)?.kind)
        rig.reload(3, 3)
        assertTrue(rig.spawned.none { rig.keyOf(it) == key })
    }

    @Test
    fun InEditMode_NothingIsRecorded_AndStreamingItsOwnDespawnsIsNoDestroy() {
        val edit = Rig(running = false)
        edit.inChunk(1, 1).first().destroy()
        edit.inChunk(2, 2).first().also { edit.ground.removeChild(it) }
        edit.system.update(0f)
        assertEquals(0, edit.store.chunkCount, "edit mode: previews, no state")

        val play = Rig()
        play.reload(1, 1)
        play.terrain.enabled = false
        play.system.update(0f)
        assertEquals(0, play.store.chunkCount, "unloads and disabling the terrain record nothing")
    }

    @Test
    fun ARestoredSave_BumpsChunkVersions_SoResidentChunksRebuild() {
        val store = ScatterStateStore()
        val key = ScatterItemKey("crates", 1, 1, 4)
        store.destroy(key, 0f, 0f)
        val before = store.chunkVersion(1, 1)
        val saved = store.snapshot()

        store.restore(saved)
        assertTrue(store.chunkVersion(1, 1) > before, "never reset to 1: a batch built at 1 would not rebuild")
        val other = mapOf(ScatterStateStore.pack(2, 2) to ChunkStateDelta().also { it.records["crates"] = linkedMapOf() })
        val v11 = store.chunkVersion(1, 1)
        store.restore(other)
        assertTrue(store.chunkVersion(1, 1) > v11, "a chunk whose delta went away rebuilds too")
        assertTrue(store.chunkVersion(2, 2) > 0)
        val v22 = store.chunkVersion(2, 2)
        store.clear()
        assertTrue(store.chunkVersion(2, 2) >= v22)
    }

    @Test
    fun RestoringASaveInPlay_RemovesTheDestroyedCrate_FromAResidentChunk() {
        val rig = Rig()
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        val save = ScatterStateStore().apply { destroy(key, 0f, 0f) }.snapshot()

        rig.store.restore(save)
        rig.settle()
        assertTrue(rig.inChunk(1, 1).none { rig.keyOf(it) == key }, "the loaded state applies to live chunks")
        assertNotNull(rig.store.record(key))
        assertFalse(crate.parent === rig.ground)
    }

    @Test
    fun LoadingASaveThatDestroysAMovedItem_KeepsItDestroyed() {
        val before = Rig()
        val key = before.keyOf(before.inChunk(1, 1).first())
        before.spawned.first { before.keyOf(it) == key }.destroy()
        before.system.update(0f)
        val saves = GameSaves(SaveGameStore(project))
        val save = saves.capture(before.scene)

        val rig = Rig()
        val moved = rig.spawned.first { rig.keyOf(it) == key }
        moved.requireComponent<Transform>().translation.set(-8f, 0.5f, -8f)
        val other = rig.inChunk(1, 1).first { rig.keyOf(it) != key }
        val otherKey = rig.keyOf(other)
        val otherPlaced = Vector3f(other.requireComponent<Transform>().translation)
        other.requireComponent<Transform>().translation.set(-4f, 0.5f, -4f)

        saves.apply(save, rig.scene)
        rig.settle()
        assertEquals(ScatterRecordKind.DESTROYED, rig.store.record(key)?.kind, "the loaded record is not overwritten by the live push")
        assertTrue(rig.spawned.none { rig.keyOf(it) == key }, "and the crate stays destroyed")
        assertNull(rig.store.record(otherKey), "the save knows nothing of the other push")
        assertEquals(
            otherPlaced,
            rig.spawned.single { rig.keyOf(it) == otherKey }.requireComponent<Transform>().translation,
            "it is back where the save had it",
        )

        rig.reload(1, 1)
        assertTrue(rig.spawned.none { rig.keyOf(it) == key })
        assertEquals(ScatterRecordKind.DESTROYED, rig.store.record(key)?.kind)
    }

    @Test
    fun Detach_KeepsTheWorldTransform_UnderARotatedAndScaledTerrain() {
        val rig = Rig()
        val parentWorld = Matrix4f().translation(100f, 2f, -50f).rotateY(Math.toRadians(90.0).toFloat()).scale(2f)
        rig.ground.requireComponent<Transform>().worldMatrix.set(parentWorld)
        val crate = rig.inChunk(1, 1).first()
        val t = crate.requireComponent<Transform>()
        t.rotation.set(0f, 30f, 0f)
        val expectedPosition = parentWorld.transformPosition(Vector3f(t.translation))
        val ownScale = t.scale.x

        assertTrue(crate.requireComponent<ScatterItem>().detach())
        assertTrue(t.translation.distance(expectedPosition) < 1e-3f, "${t.translation} vs $expectedPosition")
        val r = t.rotation
        val rotation = Matrix4f().rotateXYZ(Math.toRadians(r.x.toDouble()).toFloat(), Math.toRadians(r.y.toDouble()).toFloat(), Math.toRadians(r.z.toDouble()).toFloat())
        assertTrue(rotation.equals(Matrix4f().rotationY(Math.toRadians(120.0).toFloat()), 1e-4f), "terrain 90° + crate 30° about Y: $r")
        assertEquals(2f * ownScale, t.scale.x, 1e-4f)
    }

    @Test
    fun TheScatterItem_IsAddedThroughAddComponent() {
        val rig = Rig()
        val item = rig.spawned.first().requireComponent<ScatterItem>()
        assertTrue(item.uId >= 0, "an id, as every added component gets")
        assertTrue(item.gameObject === rig.spawned.first())
    }

    private fun crateResolver(): PrefabFileResolver {
        val serializer = Serializer()
        val crate = GameObject("Crate").addComponent(Transform()).addComponent(PickupComponent(itemId = "crate", count = 1))
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("crate", crate), File(project, "Prefabs/crate.prefab"))
        return PrefabFileResolver(serializer, { File(project, it).path }, {})
    }

    @Test
    fun AMovedCrate_KeepsItsChangedComponent_AfterItsChunkReloads() {
        val rig = Rig(resolver = crateResolver())
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        crate.requireComponent<Transform>().translation.set(-8f, 0.5f, -8f)
        crate.requireComponent<PickupComponent>().count = 5

        rig.reload(1, 1)

        val record = rig.store.record(key).orFail()
        assertEquals(ScatterRecordKind.CHANGED, record.kind)
        assertNotNull(record.transform)
        assertTrue(record.overrides.keys.none { it.startsWith("|Transform") }, "the root transform is the record's own")
        val back = rig.inChunk(1, 1).single { rig.keyOf(it) == key }
        assertEquals(5, back.requireComponent<PickupComponent>().count)
        assertEquals(Vector3f(-8f, 0.5f, -8f), back.requireComponent<Transform>().translation)
    }

    @Test
    fun ACrateChangedInPlace_RecordsOnlyItsComponentState_AndKeepsItOnLaterReloads() {
        val rig = Rig(resolver = crateResolver())
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        val placedAt = Vector3f(crate.requireComponent<Transform>().translation)
        crate.requireComponent<PickupComponent>().count = 3

        rig.reload(1, 1)
        val record = rig.store.record(key).orFail()
        assertEquals(ScatterRecordKind.CHANGED, record.kind)
        assertNull(record.transform, "never moved: placement still puts it there")

        rig.reload(1, 1)
        assertEquals(record, rig.store.record(key))
        val back = rig.inChunk(1, 1).single { rig.keyOf(it) == key }
        assertEquals(3, back.requireComponent<PickupComponent>().count)
        assertEquals(placedAt, back.requireComponent<Transform>().translation)
    }

    @Test
    fun AnUntouchedPrefabCrate_RecordsNothing() {
        val rig = Rig(resolver = crateResolver())
        val key = rig.keyOf(rig.inChunk(1, 1).first())

        rig.reload(1, 1)

        assertNull(rig.store.record(key))
    }

    private fun modelCrateResolver(paths: AssetPaths, loaded: (GameObject) -> Unit = {}): PrefabFileResolver {
        val serializer = Serializer()
        val crate = GameObject("Crate").addComponent(Transform())
        crate.addChild(GameObject("Box").addComponent(Transform()).addComponent(RenderComponent(`3dModel`(BOX))))
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("crate", crate), File(project, "Prefabs/crate.prefab"))
        val inProject = Serializer(paths)
        val assets = AssetsManager(inProject, LoggerService(), referenceOnly = true)
        return PrefabFileResolver(inProject, { File(project, it).path }, { go ->
            go.children.single().requireComponent<RenderComponent>().resolveModelFromPath(assets)
            loaded(go)
        })
    }

    @Test
    fun AScatteredCrate_HasItsChildsModelLoaded_BeforeItJoinsTheScene() {
        File(project, BOX).apply { parentFile.mkdirs() }.writeText(TRIANGLE)
        val joinedFirst = mutableListOf<Boolean>()
        val paths = AssetPaths().apply { projectRoot = project }
        val rig = Rig(resolver = modelCrateResolver(paths) { joinedFirst += it.parent != null })

        assertEquals(rig.spawned.size, joinedFirst.size)
        assertTrue(joinedFirst.isNotEmpty() && joinedFirst.none { it })
    }

    @Test
    fun AnUntouchedCrateWithALoadedModel_RecordsNothing_InAProject() {
        File(project, BOX).apply { parentFile.mkdirs() }.writeText(TRIANGLE)

        assertUntouchedCratesRecordNothing(AssetPaths().apply { projectRoot = project })
    }

    @Test
    fun AnUntouchedCrateWithALoadedModel_RecordsNothing_InAnExportedGame() {
        val pack = mockk<AssetsResolver> {
            every { initialized } returns true
            every { find(any()) } returns null
            every { find(BOX) } returns mockk()
            every { resolveBytes(BOX) } returns TRIANGLE.toByteArray()
            every { assetsAtlas } returns LinkedHashMap()
        }

        assertUntouchedCratesRecordNothing(AssetPaths().apply { this.pack = pack })
    }

    private fun assertUntouchedCratesRecordNothing(paths: AssetPaths) {
        val rig = Rig(resolver = modelCrateResolver(paths))
        val model = rig.spawned.first().children.single().requireComponent<RenderComponent>().model.orFail()
        assertTrue(File(model.path).isFile, "loaded from ${model.path}")

        rig.terrain.runtime.captureScatter()
        rig.reload(1, 1)

        assertEquals(0, rig.store.chunkCount)
    }

    private fun destructibleResolver(): PrefabFileResolver {
        val serializer = Serializer()
        val crate = GameObject("Crate").addComponent(Transform()).addComponent(DestructibleComponent(mode = DestructionMode.SWAP))
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("crate", crate), File(project, "Prefabs/crate.prefab"))
        return PrefabFileResolver(serializer, { File(project, it).path }, {})
    }

    @Test
    fun ABrokenScatterItemStillOnScreen_IsSavedBroken_AndLoadsBroken() {
        val resolver = destructibleResolver()
        val saves = GameSaves(SaveGameStore(project))
        val before = Rig(resolver = resolver)
        val crate = before.inChunk(1, 1).first()
        val key = before.keyOf(crate)
        crate.requireComponent<DestructibleComponent>().broken = true

        saves.save("slot", before.scene)
        val record = before.store.record(key).orFail()
        assertEquals(ScatterRecordKind.CHANGED, record.kind)
        assertNull(record.transform, "broken in place: only its component state")
        assertTrue(crate.parent === before.ground, "saving leaves the item spawned")

        val after = Rig(resolver = resolver)
        assertTrue(saves.load("slot", after.scene))
        after.settle()
        val loaded = after.inChunk(1, 1).single { after.keyOf(it) == key }
        assertTrue(loaded.requireComponent<DestructibleComponent>().broken, "loaded broken")
        val others = after.inChunk(1, 1).filter { after.keyOf(it) != key }
        assertTrue(others.none { it.requireComponent<DestructibleComponent>().broken })
    }

    @Test
    fun AMovedCrateStillOnScreen_IsSavedWhereItWasLeft() {
        val saves = GameSaves(SaveGameStore(project))
        val before = Rig()
        val crate = before.inChunk(1, 1).first()
        val key = before.keyOf(crate)
        crate.requireComponent<Transform>().translation.set(-8f, 0.5f, -8f)

        saves.save("slot", before.scene)
        assertEquals(ScatterRecordKind.CHANGED, before.store.record(key)?.kind)

        val after = Rig()
        assertTrue(saves.load("slot", after.scene))
        after.settle()
        assertEquals(
            Vector3f(-8f, 0.5f, -8f),
            after.inChunk(1, 1).single { after.keyOf(it) == key }.requireComponent<Transform>().translation,
        )
    }

    @Test
    fun CapturingResidentItems_RecordsEachChangeOnce_AndAThrownCrateStaysTracked() {
        val rig = Rig(resolver = crateResolver())
        val crate = rig.inChunk(1, 1).first()
        val key = rig.keyOf(crate)
        crate.requireComponent<Transform>().translation.set(20f, 0f, 20f)
        val untouched = rig.keyOf(rig.inChunk(2, 2).first())

        rig.terrain.runtime.captureScatter()
        assertEquals(ScatterRecordKind.MOVED_OUT, rig.store.record(key)?.kind)
        assertEquals(1, rig.store.delta(3, 3)?.foreign?.size)
        assertNull(rig.store.record(untouched), "untouched items record nothing")
        val version = rig.store.version
        rig.terrain.runtime.captureScatter()
        assertEquals(version, rig.store.version, "nothing changed since: nothing recorded again")
        rig.settle()
        assertTrue(rig.spawned.single { rig.keyOf(it) == key } === crate, "the crate stays spawned where it rests")

        crate.requireComponent<PickupComponent>().count = 4
        rig.terrain.runtime.captureScatter()
        val overrides = rig.store.delta(3, 3).orFail().foreign.single().overrides
        assertTrue(overrides.values.any { it.contains("4") }, "its component state is recorded: $overrides")

        crate.destroy()
        rig.system.update(0f)
        assertTrue(rig.store.delta(3, 3)?.foreign.orEmpty().isEmpty())
        assertEquals(ScatterRecordKind.DESTROYED, rig.store.record(key)?.kind)
    }

    @Test
    fun AStoppedSystem_NoLongerCapturesForItsTerrain() {
        val rig = Rig()
        val crate = rig.inChunk(1, 1).first()
        crate.requireComponent<Transform>().translation.set(-8f, 0.5f, -8f)
        rig.system.destroy()
        rig.terrain.runtime.captureScatter()
        assertEquals(0, rig.store.chunkCount)
    }

    private companion object {
        const val BOX = "Assets/Models/box.obj"
        const val TRIANGLE = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n"
    }
}
