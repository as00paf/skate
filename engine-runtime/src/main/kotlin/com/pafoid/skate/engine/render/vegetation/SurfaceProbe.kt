package com.pafoid.skate.engine.render.vegetation

enum class SurfaceHitMode {
    TOP,

    /** Multi-level structures. */
    ALL,
}

/** Reused between rays so probing never allocates. */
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

/** Casts a vertical ray at world ([x], [z]) from [top] down to [bottom] into [out]. */
fun interface SurfaceProbe {
    fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits)
}

class FlatSurfaceProbe(var height: Float = 0f) : SurfaceProbe {
    override fun castDown(x: Float, z: Float, top: Float, bottom: Float, layerMask: Int, mode: SurfaceHitMode, out: SurfaceHits) {
        out.clear()
        if (height <= top && height >= bottom) out.add(height, 0f, 1f, 0f)
    }
}
