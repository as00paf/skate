package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ObjectControls
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ViewportDropsTest {
    private val scene = Scene("Park")
    private val skater = GameObject("Skater").apply { attachComponent(PrefabInstance("prefab.skater")) }
    private val body = GameObject("Body")
    private val board = GameObject("Board")
    private val ground = Vector3f(1f, 0f, 2f)
    private val objects = mockk<ObjectControls>(relaxed = true)
    private var drawn: GameObject? = board
    private var icon: GameObject? = null
    private var missed = 0
    private val drops = ViewportDrops(
        object : ViewportPointer {
            override fun drawnObject(scene: Scene) = drawn
            override fun icon(scene: Scene) = icon
            override fun ground() = this@ViewportDropsTest.ground
        },
        onMissed = { missed++ },
    )

    init {
        scene.addChild(skater)
        skater.addChild(body)
        body.addChild(board)
        EditorViews.objects = objects
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    @Test
    fun SoundDrop_WithNothingHoveredByTheActiveTool_ReachesTheDrawnObject() {
        scene.hoveredGameObject = null
        drops.sound(scene, "Assets/Sounds/roll.wav")
        verify(exactly = 1) { objects.dropSound("Assets/Sounds/roll.wav", listOf(skater)) }

        scene.selectedGameObject = body
        drops.sound(scene, "Assets/Sounds/roll.wav")
        verify(exactly = 1) { objects.dropSound("Assets/Sounds/roll.wav", listOf(body)) }
    }

    @Test
    fun SoundDrop_OnAnIconOrOnNothing_IsNeverSilent() {
        drawn = null
        drops.sound(scene, "roll.wav")
        assertEquals(1, missed)

        val lamp = GameObject("Lamp")
        icon = lamp
        drops.sound(scene, "roll.wav")
        verify(exactly = 1) { objects.dropSound("roll.wav", listOf(lamp)) }
        assertEquals(1, missed)
    }

    @Test
    fun AnimationDrop_ReachesTheSkeletonAboveTheDrawnMesh() {
        body.attachComponent(SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "Hips", Matrix4f()), 1))))
        val clip = Animation("Idle", path = "idle.fbx")

        drops.animation(scene, clip)

        verify(exactly = 1) { objects.applyAnimation(clip, listOf(body)) }
    }

    @Test
    fun ModelDrop_PlacesModelsOnTheGroundAndLeavesOtherFiles() {
        drops.file("C:/Game/Assets/Models/chair.glb")
        drops.file("C:/Game/Assets/Materials/wood.skmat")

        verify(exactly = 1) { objects.dropModel(any(), any()) }
        verify { objects.dropModel("C:/Game/Assets/Models/chair.glb", ground) }
    }

    @Test
    fun PrefabFileDrop_PlacesThePrefabOnTheGround() {
        drops.file("C:/Game/Assets/Prefabs/Crate.prefab")

        verify(exactly = 1) { objects.placePrefab("C:/Game/Assets/Prefabs/Crate.prefab", ground) }
        verify(exactly = 0) { objects.dropModel(any(), any()) }
    }
}
