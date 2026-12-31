package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.SceneObjects
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AnimationChoiceTest {
    private val assets = mockk<AssetsManager>(relaxed = true)
    private val engine = mockk<Engine>(relaxed = true) { every { assetsManager } returns assets }
    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val choice = AnimationChoice()

    init {
        val session = EditorSession(engine, mockk(relaxed = true), undo)
        EditorViews.objects = SceneObjects(session, mockk(relaxed = true), { null }, choice::request)
    }

    @AfterEach
    fun resetViews() = EditorViews.reset()

    private fun rigged(bones: List<String>): GameObject {
        val root = Bone(0, "Root", Matrix4f())
        bones.forEachIndexed { i, bone -> root.children.add(Bone(i + 1, bone, Matrix4f())) }
        return GameObject("Walker").apply {
            attachComponent(SkeletonComponent(SkeletonPose(Skeleton(root, bones.size + 1))))
        }
    }

    private fun clip(vararg bones: String): Animation {
        val turn = AnimationSampler(floatArrayOf(0f), floatArrayOf(0f, 0f, 0f, 1f), InterpolationType.LINEAR, 4)
        return Animation("wave", bones.map { AnimationChannel(turn, it, AnimationPath.ROTATION) }, 1f, "wave.glb")
    }

    private fun drop(clips: List<Animation>, vararg targets: GameObject) {
        every { assets.getAnimations(clips.first().path) } returns clips
        EditorViews.objects.applyAnimation(clips.first(), targets.toList())
    }

    private fun GameObject.clips() = getComponent<Animator>()?.animations.orEmpty().map { it.name }

    @Test
    fun FileWithTwoClips_AddsTheChosenOne_AndThenOffersOnlyTheOther() {
        val clips = AnimationLoader().loadAnimations("assets/Animations/Parkour/QuaterniusCrouch.glb")
        val walker = rigged(clips.flatMap { it.channels }.map { it.targetNodeName }.distinct())

        drop(clips, walker)
        assertEquals(emptyList<String>(), walker.clips())
        val asked = choice.pending.orFail()
        asked.selected = asked.offers.first { it.clip.name == "Crouch_Fwd_Loop" }
        choice.confirm()
        assertEquals(listOf("Crouch_Fwd_Loop"), walker.clips())
        undo.undo()
        assertEquals(emptyList<String>(), walker.clips())
        undo.redo()

        drop(clips, walker)
        assertNull(choice.pending)
        assertEquals(listOf("Crouch_Fwd_Loop", "Crouch_Idle_Loop"), walker.clips())
    }

    @Test
    fun ClipForMoreBones_NamesThem_AndIsAddedWithoutThemOnlyWhenConfirmed() {
        val walker = rigged(listOf("Hips", "LeftHand"))
        val clips = listOf(clip("Hips", "LeftHandThumb3", "RightHandPinky1"))

        drop(clips, walker)
        assertEquals(listOf("LeftHandThumb3", "RightHandPinky1"), choice.pending?.selected?.missingBones)
        choice.cancel()
        assertEquals(emptyList<String>(), walker.clips())

        drop(clips, walker)
        choice.confirm()
        assertEquals(listOf("wave"), walker.clips())
        undo.undo()
        assertEquals(emptyList<String>(), walker.clips())
    }

    @Test
    fun SeveralObjects_TakeTheClipInOneUndoStep_AndThoseThatCannotAreLeftOut() {
        val full = rigged(listOf("Hips", "LeftHandThumb3"))
        val mitten = rigged(listOf("Hips"))
        val rock = rigged(listOf("Stone"))

        drop(listOf(clip("Hips", "LeftHandThumb3")), full, mitten, rock)
        assertEquals(listOf(full, mitten), choice.pending?.selected?.targets)
        assertEquals(listOf("LeftHandThumb3"), choice.pending?.selected?.missingBones)
        choice.confirm()
        assertEquals(listOf(listOf("wave"), listOf("wave"), emptyList()), listOf(full, mitten, rock).map { it.clips() })

        undo.undo()
        assertEquals(listOf(emptyList<String>(), emptyList()), listOf(full, mitten).map { it.clips() })
        undo.redo()
        assertEquals(listOf(listOf("wave"), listOf("wave")), listOf(full, mitten).map { it.clips() })
    }

    @Test
    fun NothingToChoose_NeverAsks() {
        val walker = rigged(listOf("Hips"))
        drop(listOf(clip("Hips")), walker)
        assertEquals(listOf("wave"), walker.clips())

        drop(listOf(clip("Hips")), walker)
        drop(listOf(clip("Tail")), rigged(listOf("Stone")))
        assertNull(choice.pending)
        assertEquals(listOf("wave"), walker.clips())
    }
}
