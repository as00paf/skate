package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.animation.cloth.ClothRig
import com.pafoid.skate.engine.animation.cloth.ClothRigResult
import com.pafoid.skate.engine.animation.retarget.JointRemap
import com.pafoid.skate.engine.assets.cooked.ModelBuilder
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.gameplay.items.EquipDef
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import com.pafoid.skate.engine.physics3d.cloth.ClothTopology
import com.pafoid.skate.engine.physics3d.cloth.clothGrid
import com.pafoid.skate.engine.render.rhi.ShaderLimits
import com.pafoid.skate.engine.render.rhi.gles.GlslToGles
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

class ClothProblem(val key: String, val args: List<Any>, val message: String)

data class ClothReport(
    val name: String,
    val slot: String? = null,
    val particles: Int = 0,
    val pinned: Int = 0,
    val constraints: Int = 0,
    val pins: List<String> = emptyList(),
    val paletteBones: Int? = null,
    val problems: List<ClothProblem> = emptyList(),
) {
    val built: Boolean get() = particles > 0

    fun toJson(): JsonObject = buildJsonObject {
        put("name", name)
        slot?.let { put("slot", it) }
        put("built", built)
        put("particles", particles)
        put("pinned", pinned)
        put("constraints", constraints)
        paletteBones?.let {
            putJsonArray("pins") { pins.forEach { bone -> add(JsonPrimitive(bone)) } }
            put("paletteBones", it)
            put("paletteLimit", ClothReports.MOBILE_PALETTE)
        }
        putJsonArray("problems") { problems.forEach { add(JsonPrimitive(it.message)) } }
    }
}

class GarmentMesh(val parts: List<MeshPart>, val skeleton: Skeleton) {
    companion object {
        fun readOrNull(file: File): GarmentMesh? =
            file.takeIf { it.isFile }?.let { runCatching { read(it) }.getOrNull() }

        fun read(file: File): GarmentMesh? {
            val data = AssimpLoader.readFile(file.absolutePath)
            val skeleton = ModelBuilder.skeletonOf(data) ?: return null
            val parts = data.parts.map {
                MeshPart(
                    vertices = it.positions,
                    indices = it.indices,
                    colors = it.colors,
                    joints = it.joints,
                    weights = it.weights,
                    name = it.name,
                )
            }
            return GarmentMesh(parts, skeleton)
        }
    }
}

object ClothReports {
    private const val COLLIDERS = "cloth.problem.colliders"

    val MOBILE_PALETTE: Int = GlslToGles.ES30_LIMITS.getValue(ShaderLimits.MAX_BONES)

    fun of(name: String, topology: ClothTopology): ClothReport = ClothReport(
        name = name,
        particles = topology.particleCount,
        pinned = topology.pinned.count { it },
        constraints = topology.edges.count,
    )

    fun alone(name: String, equip: EquipDef, garment: GarmentMesh?): ClothReport {
        val report = garment(name, equip, garment, garment?.skeleton)
        return report.copy(problems = report.problems.filter { it.key != COLLIDERS })
    }

    fun garment(name: String, equip: EquipDef, garment: GarmentMesh?, wearer: Skeleton?): ClothReport {
        val profile = equip.cloth
        val problem = when {
            profile == null -> ClothProblem("cloth.problem.none", listOf(name), "$name has no cloth")
            !equip.skinned -> ClothProblem(
                "cloth.problem.not_skinned", listOf(name),
                "$name is not skinned: cloth needs a model skinned to the wearer's bones",
            )
            garment == null -> ClothProblem(
                "cloth.problem.model", listOf(equip.model),
                "the model '${equip.model}' cannot be read or has no skeleton",
            )
            wearer == null -> ClothProblem("cloth.problem.wearer", emptyList(), "the wearer's model has no skeleton")
            else -> return build(name, profile, garment, wearer)
        }
        return ClothReport(name, problems = listOf(problem))
    }

    private fun build(name: String, profile: ClothProfile, garment: GarmentMesh, wearer: Skeleton): ClothReport =
        when (val result = ClothRig.build(garment.parts, garment.skeleton, wearer, profile)) {
            is ClothRigResult.Refused -> ClothReport(name, problems = listOf(refused(result.reason)))
            is ClothRigResult.Built -> rigged(name, profile, result.rig, wearer)
        }

    private fun refused(reason: String) =
        ClothProblem("cloth.problem.refused", listOf(reason), "the cloth cannot be built: $reason")

    private fun rigged(name: String, profile: ClothProfile, rig: ClothRig, wearer: Skeleton): ClothReport {
        val proxy = rig.proxy
        val palette = rig.skeleton.boneCount
        return of(name, clothGrid(proxy.rows, proxy.columns, proxy.positions, profile, proxy.shape)).copy(
            pins = List(proxy.columns) {
                wearer.bones[proxy.anchorJoints[it * JointRemap.SLOTS]]?.name.orEmpty()
            },
            paletteBones = palette,
            problems = listOfNotNull(overMobileLimit(palette), missingColliders(profile, wearer)),
        )
    }

    private fun overMobileLimit(palette: Int): ClothProblem? {
        if (palette <= MOBILE_PALETTE) return null
        return ClothProblem(
            "cloth.problem.palette", listOf(palette, MOBILE_PALETTE),
            "$palette palette bones: phones limited to GL ES 3.0 draw at most $MOBILE_PALETTE; " +
                "use fewer rows or columns",
        )
    }

    private fun missingColliders(profile: ClothProfile, wearer: Skeleton): ClothProblem? {
        val found = JointRemap.table(profile.colliderBones, JointRemap.names(wearer))
        val missing = profile.colliderBones.filterIndexed { i, bone -> bone.isNotBlank() && found[i] < 0 }
        if (missing.isEmpty()) return null
        val names = missing.joinToString()
        return ClothProblem(
            COLLIDERS, listOf(names),
            "collider bones not in the wearer's skeleton: $names",
        )
    }
}
