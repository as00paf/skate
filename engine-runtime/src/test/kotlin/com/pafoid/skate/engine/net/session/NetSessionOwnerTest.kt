package com.pafoid.skate.engine.net.session

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.net.NetworkIdentity
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner authority over [com.pafoid.skate.engine.net.InMemoryNetwork]: uploads, host checks, ownership transfer. */
class NetSessionOwnerTest {
    private val world = SessionWorld()
    private val host = world.peer("host")

    private fun hostAndJoin(vararg names: String): List<SessionWorld.Peer> {
        assertTrue(host.session.host())
        return names.map { name ->
            world.peer(name).also { p ->
                assertTrue(p.session.joinAddress("192.168.1.20"))
                world.stepUntil { p.session.status == NetStatus.CONNECTED }
            }
        }
    }

    /** The host spawns a car owned by [owner]; returns the host's copy and each client's. */
    private fun spawnCar(owner: Int, vararg clients: SessionWorld.Peer): Pair<GameObject, List<GameObject>> {
        val car = assertNotNull(host.session.objects.spawn("car", owner, position = Vector3f(0f, 1f, 0f)))
        world.stepUntil { clients.all { it.world.spawned.isNotEmpty() } }
        world.step(5)
        return car to clients.map { it.world.spawned.single() }
    }

    private fun refusals(p: SessionWorld.Peer) = p.logs.count { "refused" in it }

    @Test
    fun Owner_UploadsItsPoseTheHostAppliesItAndOthersInterpolateIt() {
        val (a, b) = hostAndJoin("alice", "bob")
        val (hostCar, copies) = spawnCar(owner = 1, a, b)
        val (aCar, bCar) = copies
        assertEquals(1f, aCar.requireComponent<Transform>().translation.y)

        assertTrue(a.session.objects.isMine(aCar))
        assertFalse(b.session.objects.isMine(bCar))
        assertFalse(host.session.objects.isMine(hostCar))
        assertEquals(1, host.session.objects.owner(hostCar))
        assertEquals(1, b.session.objects.owner(bCar))
        assertEquals(true, a.world.simulated[aCar], "the owner simulates it")
        assertEquals(false, host.world.simulated[hostCar], "the host's copy is a kinematic proxy")
        assertEquals(false, b.world.simulated[bCar])

        repeat(120) {
            a.world.drive(aCar, 0.1f)
            world.step()
        }
        assertEquals(12f, aCar.x(), 1e-3f, "snapshots never overwrite what the owner simulates")
        assertEquals(aCar.x(), hostCar.x(), 0.55f, "at most one upload and its blend (5 steps at 6 m/s) behind")
        assertTrue(bCar.x() in 9f..12f, "bob interpolates it: ${bCar.x()}")
        assertTrue((host.world.placed[hostCar] ?: 0) > 100, "the host's proxy body follows the uploads")
        assertEquals(0, refusals(host))
    }

    @Test
    fun Owner_TheHostsSnapshotsOfAMovingCarStaySmall() {
        val (a, b) = hostAndJoin("alice", "bob")
        val (_, copies) = spawnCar(owner = 1, a, b)
        var sent = 0
        val hostPort = world.config.port
        world.net.dropFilter = { _, to, data ->
            if (to != hostPort) sent += data.size
            false
        }
        repeat(120) {
            a.world.drive(copies.first(), 0.1f)
            world.step()
        }
        assertTrue(sent in 1..MAX_HOST_BYTES_IN_120_STEPS, "$sent bytes to two clients")
    }

    @Test
    fun Owner_HostRefusesATeleportAndTheOwnerSnapsBackToTheLastAcceptedPose() {
        val (a) = hostAndJoin("alice")
        val (hostCar, copies) = spawnCar(owner = 1, a)
        val aCar = copies.single()
        repeat(30) { a.world.drive(aCar, 0.1f); world.step() }
        world.step(6)
        val accepted = hostCar.x()
        assertEquals(3f, accepted, 1e-3f)

        a.world.drive(aCar, 50f, speed = 6f) // 50 m in one step: a cheat or a glitch
        world.step(10)
        assertEquals(accepted, hostCar.x(), 1e-3f, "the host keeps the last accepted pose")
        assertEquals(accepted, aCar.x(), 1e-3f, "the owner snapped back")
        assertEquals(6f, a.world.linear[aCar].orFail().x, 1e-3f, "with the last accepted velocity")
        assertEquals(1, refusals(host), "uploads sent before the correction arrived are ignored, not refused again")

        repeat(30) { a.world.drive(aCar, 0.1f); world.step() }
        world.step(6)
        assertEquals(accepted + 3f, hostCar.x(), 1e-3f, "uploads after the correction are accepted again")
    }

    @Test
    fun Owner_HostRefusesASpeedAboveTheLimit() {
        val (a) = hostAndJoin("alice")
        val (hostCar, copies) = spawnCar(owner = 1, a)
        val aCar = copies.single()
        a.world.drive(aCar, 0.5f, speed = 200f)
        world.step(10)
        assertEquals(0f, hostCar.x(), 1e-3f)
        assertEquals(0f, aCar.x(), 1e-3f)
        assertTrue(host.logs.any { "speed 200.0 m/s above 80.0" in it }, host.logs.toString())
    }

    @Test
    fun SetOwner_TheNewOwnerSimulatesFromTheLastPoseAndVelocity() {
        val (a, b) = hostAndJoin("alice", "bob")
        val (hostCar, copies) = spawnCar(owner = 1, a, b)
        val (aCar, bCar) = copies
        repeat(30) { a.world.drive(aCar, 0.1f); world.step() }
        world.step(6)

        assertTrue(host.session.objects.setOwner(hostCar, 2)) // bob steals alice's car
        world.step(5)
        assertEquals(2, host.session.objects.owner(hostCar))
        assertTrue(b.session.objects.isMine(bCar))
        assertFalse(a.session.objects.isMine(aCar))
        assertEquals(true, b.world.simulated[bCar])
        assertEquals(false, a.world.simulated[aCar])
        assertEquals(hostCar.x(), bCar.x(), 1e-3f, "bob starts from the last accepted pose")
        assertEquals(6f, b.world.linear[bCar].orFail().x, 1e-3f, "and alice's last velocity")

        val start = bCar.x()
        repeat(60) {
            a.world.drive(aCar, 1f) // alice's copy is a proxy now: nothing she does is uploaded
            b.world.drive(bCar, -0.1f)
            world.step()
        }
        world.step(30) // past the interpolation delay
        assertEquals(start - 6f, hostCar.x(), 1e-3f, "the host follows bob")
        assertEquals(hostCar.x(), aCar.x(), 1e-3f, "alice interpolates it again")
        assertEquals(0, refusals(host))
    }

    @Test
    fun SetOwner_TheHostTakesBackAndGivesAwayWithVelocities() {
        val (a) = hostAndJoin("alice")
        val (hostCar, copies) = spawnCar(owner = 1, a)
        val aCar = copies.single()
        repeat(9) { a.world.drive(aCar, 0.05f); world.step() }
        world.step(3)

        assertTrue(host.session.objects.setOwner(hostCar, HOST_ID))
        assertEquals(true, host.world.simulated[hostCar])
        assertEquals(3f, host.world.linear[hostCar].orFail().x, 1e-3f)
        world.step(5)
        assertEquals(false, a.world.simulated[aCar])

        host.world.linear[hostCar] = Vector3f(-4f, 0f, 0f)
        assertTrue(host.session.objects.setOwner(hostCar, 1))
        world.step(5)
        assertEquals(false, host.world.simulated[hostCar])
        assertEquals(true, a.world.simulated[aCar])
        assertEquals(-4f, a.world.linear[aCar].orFail().x, 1e-3f, "the host's simulated velocity goes to the new owner")
    }

    @Test
    fun Owner_WhoLeavesHandsItsObjectsToTheHost() {
        val (a) = hostAndJoin("alice")
        val (hostCar, copies) = spawnCar(owner = 1, a)
        repeat(9) { a.world.drive(copies.single(), 0.05f); world.step() }
        world.step(3)
        a.session.leave()
        world.stepUntil { host.session.players.all.size == 1 }
        assertEquals(HOST_ID, host.session.objects.owner(hostCar))
        assertEquals(true, host.world.simulated[hostCar])
        assertEquals(3f, host.world.linear[hostCar].orFail().x, 1e-3f)
    }

    @Test
    fun ServerAuthority_TheHostSimulatesAndClientsUploadNothing() {
        val (a) = hostAndJoin("alice")
        val ball = assertNotNull(host.session.objects.spawn("ball", owner = 1))
        world.stepUntil { a.world.spawned.isNotEmpty() }
        val aBall = a.world.spawned.single()
        world.step(3)
        assertTrue(a.session.objects.isMine(aBall))
        assertEquals(true, host.world.simulated[ball])
        assertEquals(false, a.world.simulated[aBall], "owned with server authority: the host simulates it")
        a.world.drive(aBall, 5f)
        world.step(10)
        assertEquals(0f, ball.x(), 1e-3f)
        assertEquals(0f, aBall.x(), 1e-3f, "snapshots drive it")
    }

    @Test
    fun SceneObjects_AreAdoptedByGuidNotSpawned_AlsoByALateJoiner() {
        val (b) = hostAndJoin("bob")
        assertTrue(host.session.loadScene(FakeWorld.LEVEL))
        world.stepUntil { host.named(SCENE_READY).isNotEmpty() }
        val a = world.peer("alice") // joins after the load: the spawns reach her before the scene to load
        assertTrue(a.session.joinAddress("192.168.1.20"))
        world.stepUntil { a.session.status == NetStatus.CONNECTED }
        world.step(5)

        for (guid in listOf(FakeWorld.GATE_GUID, FakeWorld.PARKED_GUID)) {
            val hostId = host.world.inScene(guid).requireComponent<NetworkIdentity>().netId
            assertTrue(hostId > 0)
            for (p in listOf(a, b)) {
                assertEquals(hostId, p.world.inScene(guid).requireComponent<NetworkIdentity>().netId, guid)
            }
        }
        assertTrue(a.world.spawned.isEmpty() && b.world.spawned.isEmpty(), "nothing was spawned twice")

        val gate = host.world.inScene(FakeWorld.GATE_GUID)
        gate.requireComponent<Transform>().translation.x = 2f
        world.step(20)
        assertEquals(2f, a.world.inScene(FakeWorld.GATE_GUID).x(), 1e-3f)

        val parked = host.world.inScene(FakeWorld.PARKED_GUID)
        assertTrue(host.session.objects.setOwner(parked, 2))
        world.step(5)
        assertTrue(a.session.objects.isMine(a.world.inScene(FakeWorld.PARKED_GUID)))
        assertEquals(true, a.world.simulated[a.world.inScene(FakeWorld.PARKED_GUID)])
    }

    @Test
    fun LoadScene_OfASceneThatStaysOpen_KeepsItsObjectsAndRemovesTheSpawnedOnes() {
        val (a) = hostAndJoin("alice")
        assertTrue(host.session.loadScene(FakeWorld.LEVEL))
        world.stepUntil { host.named(SCENE_READY).size == 1 }
        spawnCar(owner = 1, a)
        listOf(host, a).forEach { it.world.rebuildsOpenScene = false }

        assertTrue(host.session.loadScene(FakeWorld.LEVEL))
        world.stepUntil { host.named(SCENE_READY).size == 2 }
        world.step(5)

        for (guid in listOf(FakeWorld.GATE_GUID, FakeWorld.PARKED_GUID)) {
            val copies = listOf(host, a).map { p -> p.world.scene.singleOrNull { it.guid == guid } }
            val ids = copies.map { it?.requireComponent<NetworkIdentity>()?.netId }
            assertNotNull(ids.first())
            assertEquals(ids.first(), ids.last(), guid)
        }
        assertTrue(host.world.spawned.isEmpty() && a.world.spawned.isEmpty(), "the spawned car left with the old load")
        host.world.inScene(FakeWorld.GATE_GUID).requireComponent<Transform>().translation.x = 2f
        world.step(20)
        assertEquals(2f, a.world.inScene(FakeWorld.GATE_GUID).x(), 1e-3f, "the client's gate follows the host's")
    }

    @Test
    fun Spawn_ClientsCannotSpawnOrChangeOwners() {
        val (a) = hostAndJoin("alice")
        val (hostCar, copies) = spawnCar(owner = 1, a)
        assertNull(a.session.objects.spawn("car"))
        assertFalse(a.session.objects.setOwner(copies.single(), 1))
        assertFalse(a.session.objects.despawn(copies.single()))
        assertFalse(host.session.objects.setOwner(hostCar, 9), "no such player")
        assertNull(host.session.objects.spawn("car", owner = 9))
        assertTrue(a.logs.any { "only the host" in it })

        assertTrue(host.session.objects.despawn(hostCar))
        world.step(5)
        assertTrue(a.world.spawned.isEmpty())
    }

    @Test
    fun Offline_SpawnIsAPlainSpawnAndEverythingIsMine() {
        val car = assertNotNull(host.session.objects.spawn("car", position = Vector3f(4f, 0f, 0f)))
        assertEquals(4f, car.x())
        assertTrue(host.session.objects.isMine(car))
        assertNull(host.session.objects.owner(car), "not replicated")
        assertFalse(host.session.objects.setOwner(car, HOST_ID))
        assertTrue(host.session.objects.despawn(car))
        assertTrue(host.world.spawned.isEmpty())
    }

    private companion object {
        const val MAX_HOST_BYTES_IN_120_STEPS = 3246
    }
}
