package com.pafoid.skate.engine.render.vegetation

/** Which hits of a vertical ray count (REN-29 §4.6). */
enum class SurfaceHitMode {
    /** The first upward-facing hit. */
    TOP,

    /** Every upward-facing hit (multi-level structures). */
    ALL,
}

/** Hits of one vertical ray: world height and normal per hit, reused between rays so probing never allocates. */
class SurfaceHits(capacity: Int = 8) {
    var count = 0
        private set
    private var y = FloatArray(capacity)
    private var n = FloatArray(capacity * 3)

    fun clear() { count = 0 }

    fun add(height: Float, nx: Float, ny: Float, nz: Float) {
        if (count == y.size) { y = y.copyOf(count * 2); n = n.copyOf(count * 6) }
        y[count] = height
        n[count * 3] = nx; n[count * 3 + 1] = ny; n[count * 3 + 2] = nz
        count++
    }

    fun y(i: Int) = y[i]
    fun nx(i: Int) = n[i * 3]
    fun ny(i: Int) = n[i * 3 + 1]
    fun nz(i: Int) = n[i * 3 + 2]
}

/**
 * Where vegetation can stand (REN-29 §4.6), pure interface: casts a vertical ray at world ([x], [z]) from [top] down to
 * [bottom] and writes the hits into [out]. The placer is the same code for every placement mode: [FlatSurfaceProbe]
 * (`FLAT`), a height-field probe (`TERRAIN`) and a physics probe (`MESH`); tests use a fake.
 */
fun interface SurfaceProbe {
    fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits)
}

/** `FLAT` placement: a horizontal plane at [height], everywhere. */
class FlatSurfaceProbe(var height: Float = 0f) : SurfaceProbe {
    override fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits) {
        out.clear()
        if (height <= top && height >= bottom) out.add(height, 0f, 1f, 0f)
    }
}
