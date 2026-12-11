package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.utils.UNIT_X
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure IK solvers. They work on a skeleton described by a parent index array (-1 for roots) and
 * local-space matrices, and write corrected rotations back into the local matrices. All positions
 * are in model (skeleton root) space. No GL, scene or asset dependencies.
 */
object IkSolvers {
    private const val EPS = 1e-5f

    /** Model-space matrix of [bone], computed by walking up [parents]. */
    fun globalOf(parents: IntArray, locals: Array<Matrix4f>, bone: Int, out: Matrix4f = Matrix4f()): Matrix4f {
        var depth = 0
        var i = bone
        while (i >= 0) { depth++; i = parents[i] }
        val chain = IntArray(depth)
        i = bone
        var k = depth
        while (i >= 0) { chain[--k] = i; i = parents[i] }
        out.identity()
        for (b in chain) out.mul(locals[b])
        return out
    }

    /**
     * Two-bone IK (e.g. thigh-shin-foot or upper arm-forearm-hand). Rotates [root] and [mid] so [end] reaches
     * [target] (clamped to the chain's reach). [pole] picks the bend plane (knee/elbow direction); when null the
     * current bend is kept. [endRotation] (model space) optionally orients the end bone, scaled by [endRotationWeight].
     * [weight] 0..1 blends from the input pose to the solved pose. [softness] (0..1, a fraction of the chain's reach)
     * eases the last part of the reach ([softReach]), so a target at or past full reach leaves the middle joint
     * slightly bent instead of locking the chain straight (ANI-59); a chain the input pose already holds straighter
     * is eased only beyond that. Returns false if the chain is degenerate.
     */
    fun solveTwoBone(
        parents: IntArray,
        locals: Array<Matrix4f>,
        root: Int,
        mid: Int,
        end: Int,
        target: Vector3f,
        pole: Vector3f? = null,
        weight: Float = 1f,
        endRotation: Quaternionf? = null,
        endRotationWeight: Float = 1f,
        softness: Float = 0f,
    ): Boolean {
        val w = weight.coerceIn(0f, 1f)
        if (w <= 0f) return false
        require(parents[mid] == root && parents[end] == mid) { "IK chain must be root -> mid -> end" }

        val gRoot = globalOf(parents, locals, root)
        val gMid = globalOf(parents, locals, mid)
        val gEnd = globalOf(parents, locals, end)
        val a = gRoot.getTranslation(Vector3f())
        val b = gMid.getTranslation(Vector3f())
        val c = gEnd.getTranslation(Vector3f())
        val l1 = a.distance(b)
        val l2 = b.distance(c)
        if (l1 < EPS || l2 < EPS) return false

        val toTarget = Vector3f(target).sub(a)
        val rawDist = toTarget.length()
        if (rawDist < EPS) return false
        val dirT = toTarget.div(rawDist)
        val dist = softReach(rawDist, l1 + l2, softness, keep = a.distance(c)).coerceIn(abs(l1 - l2) + EPS, l1 + l2 - EPS)

        val bend = bendDirection(a, b, dirT, pole)
        val along = (l1 * l1 - l2 * l2 + dist * dist) / (2f * dist)
        val h = sqrt(max(0f, l1 * l1 - along * along))
        val newMid = Vector3f(dirT).mul(along).add(Vector3f(bend).mul(h)).add(a)
        val newEnd = Vector3f(dirT).mul(dist).add(a)

        val origRoot = rotationOf(locals[root])
        val origMid = rotationOf(locals[mid])
        val origEnd = rotationOf(locals[end])

        // Swing the root so the mid joint lands on newMid.
        val d1 = Quaternionf().rotationTo(Vector3f(b).sub(a), Vector3f(newMid).sub(a))
        applyGlobalDelta(parents, locals, root, d1, a)

        // Swing the mid so the end lands on newEnd.
        val m = globalOf(parents, locals, mid).getTranslation(Vector3f())
        val c2 = globalOf(parents, locals, end).getTranslation(Vector3f())
        val d2 = Quaternionf().rotationTo(Vector3f(c2).sub(m), Vector3f(newEnd).sub(m))
        applyGlobalDelta(parents, locals, mid, d2, m)

        if (endRotation != null && endRotationWeight > 0f) {
            val ge = globalOf(parents, locals, end)
            val current = ge.getUnnormalizedRotation(Quaternionf()).normalize()
            val wanted = Quaternionf(current).slerp(endRotation, endRotationWeight.coerceIn(0f, 1f))
            val delta = Quaternionf(wanted).mul(Quaternionf(current).invert())
            applyGlobalDelta(parents, locals, end, delta, ge.getTranslation(Vector3f()))
        }

        if (w < 1f) {
            blendRotation(locals[root], origRoot, w)
            blendRotation(locals[mid], origMid, w)
            blendRotation(locals[end], origEnd, w)
        }
        return true
    }

    /**
     * Soft IK reach: [distance] unchanged up to `start`, the larger of `(1 - softness) * reach` and [keep] (the
     * input pose's own reach, so a clip's straight leg stays as the clip has it), then eased (slope 1 at `start`, no
     * kink) toward a ceiling [SOFT_EASE] of the way from `start` to [reach], however far the target is. So a chain
     * reaching for a goal past its length keeps its middle joint bent instead of locking straight. [softness] 0
     * returns [distance] as is.
     */
    fun softReach(distance: Float, reach: Float, softness: Float, keep: Float = 0f): Float {
        if (softness <= 0f) return distance
        val start = maxOf(reach * (1f - softness.coerceAtMost(1f)), keep)
        val ease = (reach - start) * SOFT_EASE
        if (distance <= start || ease <= EPS) return distance
        return start + ease * (1f - exp(-(distance - start) / ease))
    }

    /** Share of the soft zone the eased distance can use: the ceiling is `start + SOFT_EASE * (reach - start)`. */
    const val SOFT_EASE = 0.75f

    /**
     * Rotates [bone] so its local [axis] (its "forward") points at [target]. The turn is limited to
     * [maxAngleRad] and scaled by [weight].
     */
    fun solveLookAt(
        parents: IntArray,
        locals: Array<Matrix4f>,
        bone: Int,
        axis: Vector3f,
        target: Vector3f,
        weight: Float = 1f,
        maxAngleRad: Float = Math.PI.toFloat(),
    ): Boolean {
        val w = weight.coerceIn(0f, 1f)
        if (w <= 0f) return false
        val g = globalOf(parents, locals, bone)
        val pos = g.getTranslation(Vector3f())
        val forward = g.transformDirection(Vector3f(axis))
        val desired = Vector3f(target).sub(pos)
        if (forward.lengthSquared() < EPS || desired.lengthSquared() < EPS) return false
        forward.normalize()
        desired.normalize()

        val delta = Quaternionf().rotationTo(forward, desired)
        val angle = 2f * acos(delta.w.coerceIn(-1f, 1f))
        val limited = min(angle, maxAngleRad) * w
        if (angle > EPS && limited < angle) {
            delta.set(Quaternionf().identity().slerp(delta, limited / angle))
        }
        applyGlobalDelta(parents, locals, bone, delta, pos)
        return true
    }

    /**
     * FABRIK for an n-bone chain ([bones], root first, parent-child links; e.g. spine or a tail). The tip is pulled
     * toward [target] (clamped to the chain's reach) while the root stays put. Each bone's direction stays within
     * [maxBendRad] of the direction of the bone above it (the root bone, of its rest direction), and bone `i` applies
     * `falloff^(distance from the tip)` of its swing, so a falloff under 1 keeps the root stiff and the tip loose.
     * [weight] 0..1 blends from the input pose. Returns false if the chain is degenerate.
     */
    fun solveChain(
        parents: IntArray,
        locals: Array<Matrix4f>,
        bones: IntArray,
        target: Vector3f,
        weight: Float = 1f,
        maxBendRad: Float = Math.PI.toFloat(),
        falloff: Float = 1f,
        iterations: Int = 12,
    ): Boolean {
        val w = weight.coerceIn(0f, 1f)
        val n = bones.size
        if (w <= 0f || n < 2) return false
        for (i in 1 until n) require(parents[bones[i]] == bones[i - 1]) { "IK chain bones must be parent-child, root first" }

        val p = Array(n) { globalOf(parents, locals, bones[it]).getTranslation(Vector3f()) }
        val lengths = FloatArray(n - 1) { p[it].distance(p[it + 1]) }
        if (lengths.any { it < EPS }) return false
        val rest = Array(n - 1) { Vector3f(p[it + 1]).sub(p[it]).normalize() }
        val root = Vector3f(p[0])
        val goal = Vector3f(target)
        val reach = lengths.sum()
        val toGoal = Vector3f(goal).sub(root)
        if (toGoal.length() > reach - EPS) goal.set(root).add(toGoal.normalize().mul(reach - EPS))

        val solved = Array(n) { Vector3f(p[it]) }
        repeat(iterations.coerceAtLeast(1)) {
            if (solved[n - 1].distance(goal) < 1e-4f) return@repeat
            solved[n - 1].set(goal)
            for (i in n - 2 downTo 0) {
                val dir = Vector3f(solved[i]).sub(solved[i + 1]).normalize()
                solved[i].set(solved[i + 1]).add(dir.mul(lengths[i]))
            }
            solved[0].set(root)
            for (i in 1 until n) {
                val ref = if (i == 1) rest[0] else Vector3f(solved[i - 1]).sub(solved[i - 2]).normalize()
                val dir = Vector3f(solved[i]).sub(solved[i - 1]).normalize()
                solved[i].set(solved[i - 1]).add(limitCone(dir, ref, maxBendRad).mul(lengths[i - 1]))
            }
        }

        val originals = Array(n) { rotationOf(locals[bones[it]]) }
        for (i in 0 until n - 1) {
            val pivot = globalOf(parents, locals, bones[i]).getTranslation(Vector3f())
            val child = globalOf(parents, locals, bones[i + 1]).getTranslation(Vector3f())
            val desired = Vector3f(solved[i + 1]).sub(solved[i])
            val delta = Quaternionf().rotationTo(Vector3f(child).sub(pivot), desired)
            val share = Math.pow(falloff.coerceIn(0f, 1f).toDouble(), (n - 2 - i).toDouble()).toFloat()
            delta.set(Quaternionf().identity().slerp(delta, share))
            applyGlobalDelta(parents, locals, bones[i], delta, pivot)
        }
        if (w < 1f) for (i in 0 until n) blendRotation(locals[bones[i]], originals[i], w)
        return true
    }

    /**
     * Distributes one look-at over [bones] (root first, e.g. spine, neck, head): each turns toward [target] by its
     * share of [shares] (normalized; missing entries count 1) so together they turn the whole way, within a total
     * cone of [maxAngleRad] split by the same shares. Returns false when nothing turned.
     */
    fun solveLookSpread(
        parents: IntArray,
        locals: Array<Matrix4f>,
        bones: IntArray,
        shares: FloatArray,
        axis: Vector3f,
        target: Vector3f,
        weight: Float = 1f,
        maxAngleRad: Float = Math.PI.toFloat(),
    ): Boolean {
        if (bones.isEmpty() || weight <= 0f) return false
        val s = FloatArray(bones.size) { shares.getOrElse(it) { 1f }.coerceAtLeast(0f) }
        val total = s.sum()
        if (total <= EPS) return false
        var remaining = total
        var any = false
        for (i in bones.indices) {
            if (s[i] > 0f) {
                val own = if (remaining > EPS) s[i] / remaining else 1f
                any = solveLookAt(parents, locals, bones[i], axis, target, weight * own, maxAngleRad * s[i] / total / own) || any
            }
            remaining -= s[i]
        }
        return any
    }

    /**
     * Rolls the foot [end] to rest on a surface: turns it by the rotation that takes [up] (the animated foot's
     * support direction, model space) to [normal], scaled by [weight] and limited to [maxAngleRad].
     */
    fun solveFootRoll(
        parents: IntArray,
        locals: Array<Matrix4f>,
        end: Int,
        up: Vector3f,
        normal: Vector3f,
        weight: Float = 1f,
        maxAngleRad: Float = Math.PI.toFloat(),
    ): Boolean {
        val w = weight.coerceIn(0f, 1f)
        if (w <= 0f || up.lengthSquared() < EPS || normal.lengthSquared() < EPS) return false
        val delta = Quaternionf().rotationTo(Vector3f(up).normalize(), Vector3f(normal).normalize())
        val angle = 2f * acos(delta.w.coerceIn(-1f, 1f))
        if (angle < EPS) return false
        val turn = min(angle, maxAngleRad) * w
        delta.set(Quaternionf().identity().slerp(delta, turn / angle))
        applyGlobalDelta(parents, locals, end, delta, globalOf(parents, locals, end).getTranslation(Vector3f()))
        return true
    }

    /** [dir] clamped to within [maxRad] of [ref] (both unit). */
    private fun limitCone(dir: Vector3f, ref: Vector3f, maxRad: Float): Vector3f {
        val cos = dir.dot(ref).coerceIn(-1f, 1f)
        val angle = acos(cos)
        if (angle <= maxRad) return dir
        val t = maxRad / angle
        val q = Quaternionf().rotationTo(ref, dir)
        return Quaternionf().identity().slerp(q, t).transform(Vector3f(ref))
    }

    private fun abs(v: Float) = if (v < 0f) -v else v

    private fun bendDirection(a: Vector3f, b: Vector3f, dirT: Vector3f, pole: Vector3f?): Vector3f {
        val hint = if (pole != null) Vector3f(pole).sub(a) else Vector3f(b).sub(a)
        hint.sub(Vector3f(dirT).mul(hint.dot(dirT)))
        if (hint.lengthSquared() < EPS) {
            // Straight chain with no usable hint: pick any perpendicular.
            val ref = if (abs(dirT.y) < 0.9f) WORLD_UP else UNIT_X
            val side = dirT.cross(ref, Vector3f())
            side.cross(dirT, hint)
        }
        return hint.normalize()
    }

    /** Applies a model-space rotation [delta] about [pivot] to [bone], re-deriving its local matrix. */
    private fun applyGlobalDelta(
        parents: IntArray,
        locals: Array<Matrix4f>,
        bone: Int,
        delta: Quaternionf,
        pivot: Vector3f,
    ) {
        val g = globalOf(parents, locals, bone)
        val rotated = Matrix4f()
            .translate(pivot).rotate(delta).translate(-pivot.x, -pivot.y, -pivot.z)
            .mul(g)
        val parent = parents[bone]
        val parentGlobal = if (parent >= 0) globalOf(parents, locals, parent) else Matrix4f()
        parentGlobal.invert().mul(rotated, locals[bone])
    }

    private fun rotationOf(m: Matrix4f): Quaternionf = m.getUnnormalizedRotation(Quaternionf()).normalize()

    private fun blendRotation(local: Matrix4f, original: Quaternionf, w: Float) {
        val t = local.getTranslation(Vector3f())
        val s = local.getScale(Vector3f())
        val q = Quaternionf(original).slerp(rotationOf(local), w)
        local.translationRotateScale(t, q, s)
    }
}
