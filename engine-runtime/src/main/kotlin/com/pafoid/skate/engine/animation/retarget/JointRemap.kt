package com.pafoid.skate.engine.animation.retarget

import com.pafoid.skate.engine.assets.cooked.BoneData
import com.pafoid.skate.engine.assets.cooked.ModelData
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.BoneNameMapper

sealed interface JointRemapResult {
    /** One array per mesh part, in input order. */
    data class Remapped(val joints: List<IntArray>) : JointRemapResult

    /** [missingBones] are weighted source bones with no same-named target bone; [problems] are malformed data. Both sorted. */
    data class Refused(val missingBones: List<String>, val problems: List<String> = emptyList()) : JointRemapResult {
        val reason: String
            get() = buildList {
                if (missingBones.isNotEmpty()) add("bones not in the target skeleton: ${missingBones.joinToString()}")
                addAll(problems)
            }.joinToString("; ")
    }
}

/**
 * Clothing exported on the body's rig can list its bones in another order, so its joints are rewritten to the body
 * skeleton's indices and it skins with the body's palette. Bones match by exact name, else by the [BoneNameMapper]
 * form ignoring case when that match is unique. Unweighted slots are left as they are. Any weighted bone missing
 * from the target refuses the whole item: this handles reordering only, not a different rig.
 */
object JointRemap {
    /** As `AssimpLoader` writes them. */
    const val SLOTS = 4

    /** -1 when the target has no bone of that name. Names are by index (null for an empty index). */
    fun table(sourceNames: List<String?>, targetNames: List<String?>): IntArray {
        val exact = HashMap<String, Int>()
        val loose = HashMap<String, MutableList<Int>>()
        targetNames.forEachIndexed { i, name ->
            if (name == null) return@forEachIndexed
            exact.putIfAbsent(name, i)
            loose.getOrPut(normalize(name)) { ArrayList() } += i
        }
        return IntArray(sourceNames.size) { i ->
            val name = sourceNames[i] ?: return@IntArray -1
            exact[name] ?: loose[normalize(name)]?.singleOrNull() ?: -1
        }
    }

    fun remap(joints: IntArray, weights: FloatArray, sourceNames: List<String?>, targetNames: List<String?>): JointRemapResult =
        remapParts(listOf(joints to weights), sourceNames, targetNames)

    /** [source] is the clothing file's own skeleton, [target] the body's. */
    fun remap(parts: List<MeshPart>, source: Skeleton, target: Skeleton): JointRemapResult =
        remapParts(parts.map { it.joints to it.weights }, names(source), names(target))

    /** Without the GPU: a cooked `.skmodel` in an exported game, or the importer's [ModelData] in the editor. */
    fun remap(data: ModelData, target: Skeleton): JointRemapResult =
        remapParts(data.parts.map { it.joints to it.weights }, names(data), names(target))

    /** Empty when it has no skeleton. */
    fun names(data: ModelData): List<String?> {
        val out = arrayOfNulls<String>(data.boneCount)
        fun walk(b: BoneData) { if (b.index in out.indices) out[b.index] = b.name; b.children.forEach(::walk) }
        data.skeleton?.let(::walk)
        return out.toList()
    }

    /** The caller re-uploads the vertex buffer. */
    fun apply(part: MeshPart, joints: IntArray): MeshPart = part.copy(joints = joints)

    fun names(skeleton: Skeleton): List<String?> = List(skeleton.boneCount) { skeleton.bones[it]?.name }

    private fun remapParts(parts: List<Pair<IntArray, FloatArray>>, sourceNames: List<String?>, targetNames: List<String?>): JointRemapResult {
        val table = table(sourceNames, targetNames)
        val missing = sortedSetOf<String>()
        val problems = ArrayList<String>()
        val out = parts.mapIndexed { p, (joints, weights) ->
            if (joints.size != weights.size || joints.size % SLOTS != 0) {
                problems += "part $p: ${joints.size} joints for ${weights.size} weights"
                return@mapIndexed joints
            }
            val remapped = joints.copyOf()
            for (k in joints.indices) {
                if (weights[k] == 0f) continue
                val j = joints[k]
                if (j !in table.indices) {
                    problems += "part $p: joint $j is not a bone of the clothing skeleton (${table.size} bones)"
                    continue
                }
                val target = table[j]
                if (target < 0) missing += sourceNames[j] ?: "#$j" else remapped[k] = target
            }
            remapped
        }
        return if (missing.isEmpty() && problems.isEmpty()) JointRemapResult.Remapped(out)
        else JointRemapResult.Refused(missing.toList(), problems.distinct().sorted())
    }

    private fun normalize(name: String) = BoneNameMapper.map(name).lowercase()
}
