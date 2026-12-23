package com.pafoid.skate.engine.animation.ik

import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** On the Feature Showcase's character every preset chain resolves and gets a target placement. */
class IkPresetsOnDefaultCharacterTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb")

    @Test
    fun Presets_ResolveOnTheDefaultCharacter_AndTargetsArePlacedOnItsBones() {
        val skeleton = james.skeleton.orFail()
        val pose = SkeletonPose(skeleton)
        for (preset in IkPreset.entries) {
            val problems = preset.chains.map { IkChains.resolve(it, skeleton) }.filterIsInstance<ResolvedChain.Problem>()
            assertEquals(emptyList<ResolvedChain.Problem>(), problems, "$preset")
            preset.chains.forEach { assertTrue(placeIkTarget(it, pose) != null, "$preset ${it.name}") }
        }
        val (leftFoot, rightFoot, look) = IkPreset.HUMANOID_WALKER.chains.map {
            placeIkTarget(it, pose).orFail().translation
        }
        assertTrue(look.y > leftFoot.y && look.y > rightFoot.y, "head target above the feet: $look, $leftFoot, $rightFoot")
        assertTrue(leftFoot.x * rightFoot.x < 0f, "feet on either side: $leftFoot, $rightFoot")
    }
}
