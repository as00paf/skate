package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollBody
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollJoint
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfile
import com.pafoid.skate.engine.physics3d.ragdoll.RagdollProfiles
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.lang.reflect.Field

/** PHY-34: the RagdollComponent inspector's profile edits, each one undo step, and the profile asset file. */
class RagdollProfileEditsTest {
    @TempDir
    lateinit var dir: File

    private fun run(c: RagdollComponent, changes: Map<Field, EditComponentFieldsCommand.Change>) =
        EditComponentFieldsCommand(c, changes).also { it.execute() }

    private fun character(ragdoll: RagdollComponent, skeleton: Boolean = true): RagdollComponent {
        GameObject("Hero").apply {
            if (skeleton) {
                val root = Bone(0, "mixamorig:Hips")
                listOf("Spine", "Spine1", "Head").forEachIndexed { i, n -> root.children += Bone(i + 1, "mixamorig:$n") }
                addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, 4))))
            }
            addComponent(ragdoll)
        }
        return ragdoll
    }

    private val custom = RagdollProfile(arrayListOf(RagdollBody("Hips", mass = 2f)), arrayListOf(RagdollJoint("Hips", "Spine", twist = 9f)))

    @Test
    fun loadingAnAsset_CopiesItsProfileAndPath_AndUndoPutsTheOldOnesBack() {
        val ragdoll = character(RagdollComponent())
        val command = run(ragdoll, RagdollProfileEdits.load(ragdoll, custom, "Assets/Data/Hero.ragdoll.json"))

        assertEquals(custom, ragdoll.profile)
        assertEquals("Assets/Data/Hero.ragdoll.json", ragdoll.profileRef)
        ragdoll.profile.bodies[0].mass = 5f
        assertEquals(2f, custom.bodies[0].mass, "the component holds a copy, not the loaded object")

        command.undo()
        assertTrue(ragdoll.profile.isEmpty)
        assertEquals("", ragdoll.profileRef)
        command.execute()
        assertEquals(custom, ragdoll.profile)
    }

    @Test
    fun startFromSkeleton_GivesTheAutomaticLayoutToEdit_AndAutomaticClearsIt_EachUndoable() {
        val ragdoll = character(RagdollComponent(profileRef = "Assets/Data/Old.ragdoll.json"))
        val fill = run(ragdoll, RagdollProfileEdits.fromSkeleton(ragdoll)!!)
        assertEquals(listOf("Hips", "Spine", "Spine1", "Head"), ragdoll.profile.bodies.map { it.bone }, "the Mixamo bodies this rig has")
        assertEquals(listOf("Hips" to "Spine", "Spine" to "Spine1"), ragdoll.profile.joints.map { it.parent to it.child })

        val clear = run(ragdoll, RagdollProfileEdits.automatic(ragdoll))
        assertTrue(ragdoll.profile.isEmpty)
        assertEquals("", ragdoll.profileRef)

        clear.undo()
        assertEquals(4, ragdoll.profile.bodies.size)
        assertEquals("Assets/Data/Old.ragdoll.json", ragdoll.profileRef)
        fill.undo()
        assertTrue(ragdoll.profile.isEmpty)

        assertNull(RagdollProfileEdits.fromSkeleton(character(RagdollComponent(), skeleton = false)), "no skeleton, nothing to start from")
    }

    @Test
    fun save_WritesTheAssetTheBuilderCanReadBack_AndRecordsItsPath() {
        val ragdoll = character(RagdollComponent(profile = custom.deepCopy()))
        val file = RagdollProfileEdits.newAssetFile(dir, "Hero (1)")
        assertEquals("Hero_1.ragdoll.json", file.name)

        val command = run(ragdoll, RagdollProfileEdits.save(ragdoll, file, "Assets/Data/Hero_1.ragdoll.json"))
        assertEquals(custom, RagdollProfiles.read(file.readText()))
        assertEquals("Assets/Data/Hero_1.ragdoll.json", ragdoll.profileRef)
        assertNotEquals(file, RagdollProfileEdits.newAssetFile(dir, "Hero (1)"), "a second save makes a new file")

        command.undo()
        assertEquals("", ragdoll.profileRef)
        assertTrue(RagdollProfileEdits.save(character(RagdollComponent(profileRef = "a")), File(dir, "a.ragdoll.json"), "a").isEmpty(), "same asset: nothing to record")
        assertTrue(!RagdollProfileEdits.savable("engine:Data/Mixamo.ragdoll.json") && !RagdollProfileEdits.savable(""))
    }

    @Test
    fun theProfileStrings_AreTranslated() {
        val keys = listOf("profile", "profileRef", "fromSkeleton", "automatic", "save", "layout").flatMap { listOf("component.RagdollComponent.$it", "component.RagdollComponent.$it.tooltip") } +
            listOf("profile.automatic", "profile.counts", "profile.invalid", "fromSkeleton.noSkeleton", "save.failed").map { "component.RagdollComponent.$it" } +
            listOf("RagdollProfile.bodies", "RagdollProfile.joints", "RagdollBody.bone", "RagdollBody.end", "RagdollBody.mass", "RagdollBody.radius",
                "RagdollJoint.parent", "RagdollJoint.child", "RagdollJoint.swing1", "RagdollJoint.swing2", "RagdollJoint.twist")
                .flatMap { listOf("component.$it", "component.$it.tooltip") }
        val en = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val fr = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS); setLocale("fr") }
        for (key in keys) {
            assertTrue(en.hasString(key) && fr.hasString(key), "$key in EN and FR")
            assertTrue(en.getString(key) != fr.getString(key) || key.endsWith("counts"), "$key is translated")
        }
    }
}
