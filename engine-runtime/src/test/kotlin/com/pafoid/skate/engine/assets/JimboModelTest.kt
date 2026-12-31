package com.pafoid.skate.engine.assets

import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.assets.prefab.Jimbo
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Clips, ragdolls and clothes made for one of the two characters must fit the other. */
class JimboModelTest {
    private fun load(path: String): `3dModel` {
        val vao = mockk<VAOLoader>()
        every {
            vao.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } answers {
            MeshPart(vertices = firstArg(), indices = arg(3), joints = arg(8), weights = arg(9), material = arg(10))
        }
        return AssimpLoader(mockk(relaxed = true), vao).loadModel(AssetPaths().localPath(path))
    }

    private val jimbo = load(EngineDefaults.Models.JIMBO)
    private val james = load(EngineDefaults.Models.JAMES)

    private fun bones(model: `3dModel`): Map<String, Bone> {
        val found = LinkedHashMap<String, Bone>()
        fun visit(bone: Bone) {
            found[bone.name] = bone
            bone.children.forEach(::visit)
        }
        model.skeleton.orFail().rootBone.children.forEach(::visit)
        return found
    }

    @Test
    fun HasTheBonesAndTheRestPoseOfJames() {
        val ours = bones(jimbo)
        val his = bones(james)
        assertEquals(his.keys, ours.keys)
        his.forEach { (name, bone) ->
            val expected = bone.inverseBindMatrix.invert(Matrix4f()).getTranslation(Vector3f())
            val actual = ours.getValue(name).inverseBindMatrix.invert(Matrix4f()).getTranslation(Vector3f())
            assertTrue(expected.distance(actual) < 0.002f, "$name: $expected, $actual")
        }
    }

    @Test
    fun HasThePartsOfJames() {
        assertEquals(james.mesh.map { it.name }.toSet(), jimbo.mesh.map { it.name }.toSet())
    }

    @Test
    fun TheAccentIsBlueInTheFile() {
        val accent = jimbo.mesh.map { it.material }.filter { it.name == Jimbo.ACCENT_MATERIAL }
        assertTrue(accent.isNotEmpty())
        assertTrue(accent.all { it.baseColor.equals(Jimbo.ACCENT, 0.005f) }, "${accent[0].baseColor}")
    }
}
