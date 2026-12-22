package com.pafoid.skate.engine.audio

import com.pafoid.skate.engine.terrain.surface.SurfaceType
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class SurfaceZonesTest {

    private fun zone(
        surface: SurfaceType = OverlaySurfaces.PUDDLE,
        mode: SurfaceZoneMode = SurfaceZoneMode.LAYER,
        half: Vector3f = Vector3f(2f, 1f, 1f),
        falloff: Float = 0f,
        priority: Int = 0,
    ) = SurfaceZoneVolume().also {
        it.surface = surface
        it.mode = mode
        it.halfExtents.set(half)
        it.falloff = falloff
        it.priority = priority
    }

    private fun resolve(point: Vector3f, vararg zones: SurfaceZoneVolume) =
        SurfaceZones.resolve(point, zones.toList(), SurfaceZoneResult())

    @Test
    fun SurfaceZoneBox_IsFullInside_EmptyOutside_ScaledByHalfExtents() {
        val box = zone().apply { center.set(10f, 0f, 0f) }
        assertEquals(1f, box.weight(Vector3f(11.9f, 0.9f, 0.9f)))
        assertEquals(0f, box.weight(Vector3f(12.1f, 0f, 0f)))
        assertEquals(0f, box.weight(Vector3f(10f, 1.1f, 0f)), "above the box")
        assertEquals(0f, box.weight(Vector3f(10f, 0f, -1.1f)))
    }

    @Test
    fun SurfaceZoneBox_FadesAtItsSidesOverTheFalloff_NotAtItsTopAndBottom() {
        val box = zone(half = Vector3f(2f, 1f, 2f), falloff = 0.5f)
        assertEquals(1f, box.weight(Vector3f(1.5f, 0f, 0f)), 1e-5f)
        assertEquals(0.5f, box.weight(Vector3f(1.75f, 0f, 0f)), 1e-5f)
        assertEquals(0.4f, box.weight(Vector3f(0f, 0f, -1.8f)), 1e-5f)
        assertEquals(1f, box.weight(Vector3f(0f, 0.99f, 0f)), "no vertical fade")
    }

    @Test
    fun SurfaceZoneBox_TurnsWithTheEntity() {
        val box = zone(half = Vector3f(2f, 1f, 0.5f))
        box.inverseRotation.set(Quaternionf().rotateY((PI / 2).toFloat()).conjugate())
        assertEquals(1f, box.weight(Vector3f(0f, 0f, 1.8f)), "the long axis now runs along Z")
        assertEquals(0f, box.weight(Vector3f(1.8f, 0f, 0f)))
    }

    @Test
    fun SurfaceZoneSphere_UsesTheLargestScaleAsRadius_AndFadesTowardsItsSurface() {
        val sphere = zone(half = Vector3f(1f, 3f, 1f), falloff = 1f).apply { shape = SurfaceZoneShape.SPHERE }
        assertEquals(1f, sphere.weight(Vector3f(0f, 0f, 1.5f)))
        assertEquals(0.5f, sphere.weight(Vector3f(2.5f, 0f, 0f)), 1e-5f)
        assertEquals(0f, sphere.weight(Vector3f(0f, 3.1f, 0f)))
    }

    @Test
    fun SurfaceZones_PickTheHighestPriorityPerMode_ThenTheLargerWeight() {
        val point = Vector3f(0f, 0f, 0f)
        val low = zone(OverlaySurfaces.GLASS_SHARDS, priority = 0)
        val high = zone(OverlaySurfaces.PUDDLE, priority = 2)
        assertSame(OverlaySurfaces.PUDDLE, resolve(point, low, high).layer)
        assertSame(OverlaySurfaces.PUDDLE, resolve(point, high, low).layer)

        val rim = zone(SurfaceTypes.GRAVEL, SurfaceZoneMode.REPLACE, falloff = 1f).apply { center.set(1.9f, 0f, 0f) }
        val deep = zone(SurfaceTypes.CARPET, SurfaceZoneMode.REPLACE, falloff = 1f)
        val result = resolve(point, rim, deep, low)
        assertSame(SurfaceTypes.CARPET, result.replace)
        assertEquals(1f, result.replaceWeight)
        assertSame(OverlaySurfaces.GLASS_SHARDS, result.layer, "a replace zone and a layer zone are both heard")

        assertTrue(resolve(Vector3f(9f, 0f, 0f), low, deep).isEmpty)
    }

    @Test
    fun SurfaceZoneResult_OneShotsReplaceFromHalfway_AndLayerOnlyADifferentSurface() {
        val result = SurfaceZoneResult().apply { replace = SurfaceTypes.GRAVEL; replaceWeight = 0.4f }
        assertSame(SurfaceTypes.ASPHALT, result.oneShotSurface(SurfaceTypes.ASPHALT))
        result.replaceWeight = ONE_SHOT_REPLACE_WEIGHT
        assertSame(SurfaceTypes.GRAVEL, result.oneShotSurface(SurfaceTypes.ASPHALT))

        result.layer = OverlaySurfaces.PUDDLE
        result.layerWeight = 0.7f
        assertSame(OverlaySurfaces.PUDDLE, result.layerOver(SurfaceTypes.ASPHALT))
        assertNull(result.layerOver(OverlaySurfaces.PUDDLE))
    }

    @Test
    fun SurfaceZoneResult_CrossFadesALoopIntoTheReplaceSurface_AndAddsTheLayerOnTop() {
        val mix = SurfaceLoopMix()
        mix.setTargets(SurfaceTypes.ASPHALT, 1f, SurfaceTypes.ASPHALT, 0f, 0.8f)
        SurfaceZoneResult().apply {
            replace = SurfaceTypes.GRAVEL; replaceWeight = 0.25f
            layer = OverlaySurfaces.PUDDLE; layerWeight = 0.5f
        }.applyTo(mix, 0.8f)

        fun target(surface: SurfaceType) = mix.layers.single { it.surface === surface }.target
        assertEquals(0.6f, target(SurfaceTypes.ASPHALT), 1e-5f)
        assertEquals(0.2f, target(SurfaceTypes.GRAVEL), 1e-5f)
        assertEquals(0.4f, target(OverlaySurfaces.PUDDLE), 1e-5f)
    }

    @Test
    fun OverlaySurfaces_ResolveAfterTheBuiltIns_WithSetsOfTheirOwn() {
        assertSame(OverlaySurfaces.PUDDLE, OverlaySurfaces.resolve("puddle"))
        assertSame(OverlaySurfaces.GLASS_SHARDS, OverlaySurfaces.resolve("glass_shards"))
        assertSame(SurfaceTypes.find("gravel"), OverlaySurfaces.resolve("gravel"))
        assertSame(SurfaceTypes.DEFAULT, OverlaySurfaces.resolve("no_such_surface"))
        assertEquals("surface.puddle.land", SurfaceSounds.setName(OverlaySurfaces.PUDDLE, SurfaceSoundKind.LAND))
        assertEquals(
            List(3) { "engine:Sounds/Surfaces/glass_shards/footstep_0${it + 1}.wav" },
            SurfaceSounds.placeholderClips(OverlaySurfaces.GLASS_SHARDS, SurfaceSoundKind.FOOTSTEP),
        )
        val roll = SurfaceSounds.placeholderClips(OverlaySurfaces.PUDDLE, SurfaceSoundKind.ROLL)
        assertTrue(SurfaceSounds.ALL_PLACEHOLDERS.containsAll(roll))
    }
}
