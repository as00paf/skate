package com.pafoid.skate.engine.animation

import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SkinningLogicTest {

    @Test
    fun `Verify Skinning Math with Unit Scaling`() {
        val unitScale = 0.01f // CM to M
        
        val originalVertex = Vector3f(0f, 100f, 0f) // Head at 100cm
        
        val rootTransform = Matrix4f().scale(unitScale)
        val scaledVertex = Vector3f(originalVertex)
        rootTransform.transformPosition(scaledVertex)
        
        assertEquals(1.0f, scaledVertex.y, 0.001f, "Vertex should be scaled to 1.0m")

        val originalOffsetMatrix = Matrix4f().translate(0f, -100f, 0f)
        
        val ibm = Matrix4f(originalOffsetMatrix)
        ibm.scale(1.0f / unitScale) 
        
        val animTranslation = Vector3f(0f, 120f, 0f)
        val jointLocal = Matrix4f().translate(animTranslation)
        
        val skeletonRoot = Matrix4f().scale(unitScale)
        
        val jointWorld = Matrix4f(skeletonRoot).mul(jointLocal)
        
        val jointMatrix = Matrix4f(jointWorld).mul(ibm)
        
        val finalPos = Vector4f(scaledVertex.x, scaledVertex.y, scaledVertex.z, 1.0f)
        jointMatrix.transform(finalPos)
        
        println("Original Vertex (CM): $originalVertex")
        println("Scaled Vertex (M): $scaledVertex")
        println("Anim Translation (CM): $animTranslation")
        println("Final Position (M): $finalPos")

        assertEquals(1.2f, finalPos.y, 0.001f, "Final position should be 1.2m (Animation height)")
    }
}
