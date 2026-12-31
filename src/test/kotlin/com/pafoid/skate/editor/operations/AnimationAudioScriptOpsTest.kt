package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.AnimationChannel
import com.pafoid.skate.engine.assets.data.models.animations.AnimationPath
import com.pafoid.skate.engine.assets.data.models.animations.AnimationSampler
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.InterpolationType
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AnimationLoader
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.JointComponent
import com.pafoid.skate.engine.ecs.components.JointType
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.joml.Matrix4f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AnimationAudioScriptOpsTest {
    private val dir = createTempDirectory("skate-anim-ops").toFile()
    private val projectFile: File = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, PrefabsGenerator(Engine(), loadAssets = false)).getOrThrow()
        File(project.projectPath)
    }
    private val session by lazy { headlessEditorSession(projectFile.parentFile) }
    private val projectDir get() = projectFile.parentFile
    private val sceneName by lazy { session.scenes.first().name }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun entity(name: String, build: GameObject.() -> Unit = {}): GameObject {
        val go = GameObject(name).apply(build)
        session.scene(sceneName).addChild(go)
        return go
    }

    private fun call(op: Operation<*>, args: String): OpResult = op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun ok(op: Operation<*>, args: String): JsonObject {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
        return (result as OpResult.Ok).data.jsonObject
    }

    private fun changed(op: Operation<*>, args: String) = ok(op, args)["changed"].toString() == "true"

    private fun failed(op: Operation<*>, args: String): String {
        val result = call(op, args)
        assertTrue(result is OpResult.Failed, "${op.id} $args: $result")
        return (result as OpResult.Failed).message
    }

    private fun target(entity: String) = """"scene":"$sceneName","entity":"$entity""""

    private fun clipJson(name: String, duration: Float = 1f) =
        SkAnimFormat.encode(SkAnimFormat.fromAnimation(Animation(name, emptyList(), duration, "$name.fbx")), compact = true)

    @Test
    fun EverySlice7Operation_IsRegistered() {
        val ids = EditorOperations.all.map { it.id }.toSet()
        val mine = AnimationOps.all + AudioOps.all + PhysicsOps.all + ScriptOps.all
        assertEquals(22, mine.size)
        assertTrue(mine.all { it.id in ids }, "missing: ${mine.map { it.id }.filterNot(ids::contains)}")
    }

    @Test
    fun AnimatorSettings_EditUndoAndNoOp() {
        val animator = Animator()
        entity("LodHero") { addComponent(animator) }
        val undoCount = session.undoRedo.getUndoCount()

        assertTrue(changed(AnimationOps.setLod, """{${target("LodHero")},"lod":{"nearDistance":5,"farDistance":20}}"""))
        assertEquals(AnimationLodSettings(nearDistance = 5f, farDistance = 20f), animator.lod)
        assertFalse(changed(AnimationOps.setLod, """{${target("LodHero")},"lod":{"nearDistance":5,"farDistance":20}}"""), "same value")
        assertEquals(undoCount + 1, session.undoRedo.getUndoCount())
        assertTrue(session.undo())
        assertEquals(AnimationLodSettings(), animator.lod)

        assertTrue(changed(AnimationOps.setMask, """{${target("LodHero")},"mask":{"preset":"${MaskPreset.UPPER_BODY.name}"}}"""))
        assertEquals(MaskPreset.UPPER_BODY, animator.mask.preset)
        assertTrue(changed(AnimationOps.setRootMotion, """{${target("LodHero")},"rootMotion":{"enabled":true,"rootBone":" hips "}}"""))
        assertTrue(animator.rootMotion.enabled)
        assertEquals("hips", animator.rootMotion.rootBone, "trimmed by the command")
    }

    @Test
    fun AnimatorTargets_ReportMissingEntityComponentAndController() {
        entity("Plain")
        assertTrue(failed(AnimationOps.setLod, """{${target("Nobody")},"lod":{}}""").contains("not found"))
        assertTrue(failed(AnimationOps.setLod, """{${target("Plain")},"lod":{}}""").contains("has no Animator"))
        assertTrue(failed(AnimationOps.setLod, """{${target("Plain")},"lod":{"nope":1}}""").contains("not valid"))

        val animator = Animator()
        entity("CtrlHero") { addComponent(animator) }
        failed(AnimationOps.setController, """{${target("CtrlHero")},"controller":"missing.controller.json"}""")
        assertNull(animator.controllerPath, "a failed load leaves the Animator as it was")
        assertFalse(changed(AnimationOps.setController, """{${target("CtrlHero")}}"""), "clearing an empty controller is a no-op")
    }

    @Test
    fun SetController_TakesAProjectRelativePathAndAGuid_KeepsEngineReferences() {
        val animator = Animator()
        val skeleton = Skeleton(Bone(0, "root", Matrix4f()), 1)
        entity("PathHero") { addComponent(SkeletonComponent(SkeletonPose(skeleton))); addComponent(animator) }
        val path = "Assets/Animations/assigned.controller.json"
        val file = File(projectDir, path)
        file.parentFile.mkdirs()
        file.writeText(AnimationControllerAsset("hero", "Idle", listOf(StateDef("Idle", ""))).toJson())
        fun assigned() = animator.controllerPath?.let { File(it).canonicalFile }

        assertTrue(changed(AnimationOps.setController, """{${target("PathHero")},"controller":"$path"}"""))
        assertEquals(file.canonicalFile, assigned(), "the project-relative path entity.get shows")
        assertTrue(changed(AnimationOps.setController, """{${target("PathHero")}}"""))

        val guid = AssetRegistry(projectDir).register(file).value
        assertTrue(changed(AnimationOps.setController, """{${target("PathHero")},"controller":"$guid"}"""))
        assertEquals(file.canonicalFile, assigned(), "the GUID the scene file holds")

        animator.controllerPath = HUMANOID_CONTROLLER
        assertFalse(
            changed(AnimationOps.setController, """{${target("PathHero")},"controller":"$HUMANOID_CONTROLLER"}"""),
            "an engine controller stays a reference",
        )
    }

    @Test
    fun IkTargetAndApply_FailWithTheReasonOnAnEntityWithoutRig() {
        entity("NoRig") { addComponent(IkSetup()) }
        assertTrue(failed(AnimationOps.createIkTarget, """{${target("NoRig")},"chain":"leftLeg"}""").contains("has no bones"))

        File(projectDir, "Assets/Animations/idle.skanim").apply { parentFile.mkdirs(); writeText(clipJson("idle")) }
        val undoCount = session.undoRedo.getUndoCount()
        failed(AnimationOps.apply, """{${target("NoRig")},"animation":"Assets/Animations/idle.skanim"}""")
        assertEquals(undoCount, session.undoRedo.getUndoCount(), "a refused apply adds nothing to the history")
        assertTrue(failed(AnimationOps.apply, """{${target("NoRig")},"animation":"Assets/Animations/none.skanim"}""").contains("not found"))
    }

    private fun rigged(name: String, bones: List<String>): Animator {
        val root = Bone(0, "Root", Matrix4f())
        bones.forEachIndexed { i, bone -> root.children.add(Bone(i + 1, bone, Matrix4f())) }
        val animator = Animator()
        entity(name) {
            addComponent(SkeletonComponent(SkeletonPose(Skeleton(root, bones.size + 1))))
            addComponent(animator)
        }
        return animator
    }

    @Test
    fun BothClipsOfOneGlb_ApplyByName_AndStayApartAfterAReload() {
        val path = "Assets/Animations/two_clips.glb"
        val source = File("assets/Animations/Parkour/QuaterniusCrouch.glb").copyTo(File(projectDir, path))
        val channels = AnimationLoader().loadAnimations(source.path).flatMap { it.channels }
        val bones = channels.map { it.targetNodeName }.distinct()
        val animator = rigged("Croucher", bones)

        listOf("Crouch_Fwd_Loop", "Crouch_Idle_Loop").forEach { clip ->
            assertTrue(changed(AnimationOps.apply, """{${target("Croucher")},"animation":"$path","name":"$clip"}"""))
        }
        val applied = animator.animations.associate { it.name to it.duration }
        assertEquals(setOf("Crouch_Fwd_Loop", "Crouch_Idle_Loop"), applied.keys)
        assertEquals(2, applied.values.toSet().size, "two different clips")

        repeat(2) {
            animator.resolveAnimationsFromPaths(session.engine.assetsManager, session.engine.logger)
            assertEquals(applied, animator.animations.associate { it.name to it.duration })
        }
    }

    @Test
    fun ClipForMoreBones_IsRefusedByName_AndAppliesWithoutThem() {
        val turn = AnimationSampler(floatArrayOf(0f), floatArrayOf(0f, 0f, 0f, 1f), InterpolationType.LINEAR, 4)
        val channels = listOf("Hips", "LeftHandThumb3", "RightHandPinky1")
            .map { AnimationChannel(turn, it, AnimationPath.ROTATION) }
        val path = "Assets/Animations/fingers.skanim"
        File(projectDir, path).apply { parentFile.mkdirs() }
            .writeText(SkAnimFormat.encode(SkAnimFormat.fromAnimation(Animation("fingers", channels, 1f, path))))
        val animator = rigged("Mitten", listOf("Hips", "LeftHand"))
        val args = """${target("Mitten")},"animation":"$path""""

        val refusal = failed(AnimationOps.apply, "{$args}")
        listOf("LeftHandThumb3", "RightHandPinky1", "skipMissingBones").forEach { assertTrue(it in refusal, refusal) }
        assertTrue(animator.animations.isEmpty())

        val applied = ok(AnimationOps.apply, """{$args,"skipMissingBones":true}""")
        assertEquals("""["LeftHandThumb3","RightHandPinky1"]""", applied["skippedBones"].toString())
        assertEquals(listOf("fingers"), animator.animations.map { it.name })

        rigged("Rock", listOf("Stone"))
        failed(AnimationOps.apply, """{${target("Rock")},"animation":"$path","skipMissingBones":true}""")
    }

    @Test
    fun Clips_CreateEditSave() {
        val path = "Assets/Animations/walk.skanim"
        val file = File(projectDir, path)
        assertTrue(changed(AnimationOps.createClipOp, """{"path":"$path","clip":${clipJson("walk")}}"""))
        assertEquals("walk", SkAnimFormat.decode(file.readText()).name)
        assertTrue(failed(AnimationOps.createClipOp, """{"path":"$path","clip":${clipJson("walk")}}""").contains("already exists"))
        assertTrue(failed(AnimationOps.createClipOp, """{"path":"Assets/Animations/x.skanim"}""").contains("either"))

        assertTrue(changed(AnimationOps.editClipOp, """{"path":"$path","clip":${clipJson("walk", duration = 2f)}}"""))
        assertEquals(2f, SkAnimFormat.decode(file.readText()).duration, "a tool's clip edit is written at once")
        assertFalse(changed(AnimationOps.editClipOp, """{"path":"$path","clip":${clipJson("walk", duration = 2f)}}"""))

        assertTrue(changed(AnimationOps.saveClipOp, """{"path":"$path"}"""))
        assertTrue(failed(AnimationOps.saveClipOp, """{"path":"Assets/Animations/none.skanim"}""").contains("not found"))
        assertTrue(failed(AnimationOps.editClipOp, """{"path":"$path","clip":{"name":"bad"}}""").contains("not a valid clip"))
    }

    @Test
    fun Controllers_CreateEditSave() {
        val path = "Assets/Animations/hero.controller.json"
        val file = File(projectDir, path)
        val asset = AnimationControllerAsset("hero", "idle", listOf(StateDef("idle", "")))
        assertTrue(changed(AnimationOps.createControllerOp, """{"path":"$path","controller":${asset.toJson()}}"""))
        assertEquals(asset, animationControllerFromJson(file.readText()))
        assertTrue(failed(AnimationOps.createControllerOp, """{"path":"$path","controller":${asset.toJson()}}""").contains("already exists"))

        val edited = asset.copy(states = asset.states + StateDef("run", ""))
        assertTrue(changed(AnimationOps.editControllerOp, """{"path":"$path","controller":${edited.toJson()}}"""))
        assertEquals(edited, animationControllerFromJson(file.readText()))
        assertFalse(changed(AnimationOps.editControllerOp, """{"path":"$path","controller":${edited.toJson()}}"""))
        assertTrue(changed(AnimationOps.saveControllerOp, """{"path":"$path"}"""))
        val invalid = edited.toJson().replace(Regex(""""defaultState"\s*:\s*"idle""""), """"defaultState":"ghost"""")
        val reason = failed(AnimationOps.editControllerOp, """{"path":"$path","controller":$invalid}""")
        assertTrue(reason.contains("'controller' is not valid: Unknown default state 'ghost'"), reason)
    }

    @Test
    fun ControllerClips_SavedByGuid_SurviveARenameAndLoadWithSetController() {
        val clips = File(projectDir, "Assets/Animations").apply { mkdirs() }
        val clip = File(clips, "greet.skanim").apply { writeText(clipJson("greet")) }
        val path = "Assets/Animations/greeter.controller.json"
        val file = File(projectDir, path)
        val asset = AnimationControllerAsset(
            "greeter", "Greet", listOf(StateDef("Greet", "greet")), clips = listOf("Assets/Animations/greet.skanim"),
        )
        fun savedClips() = animationControllerFromJson(file.readText()).clips

        assertTrue(changed(AnimationOps.createControllerOp, """{"path":"$path","controller":${asset.toJson()}}"""))
        val guid = AssetRegistry(projectDir).register(clip).value
        assertEquals(listOf(guid), savedClips())
        assertFalse(
            changed(AnimationOps.editControllerOp, """{"path":"$path","controller":${asset.toJson()}}"""),
            "the path names the clip the file already lists",
        )
        file.writeText(asset.toJson())
        assertTrue(changed(AnimationOps.saveControllerOp, """{"path":"$path"}"""))
        assertEquals(listOf(guid), savedClips())

        ok(ProjectFileOps.rename, """{"path":"Assets/Animations/greet.skanim","newName":"hello.skanim"}""")
        assertFalse(clip.exists(), "the clip is renamed")
        val animator = Animator()
        entity("Greeter") {
            addComponent(SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "root", Matrix4f()), 1))))
            addComponent(animator)
        }
        assertTrue(changed(AnimationOps.setController, """{${target("Greeter")},"controller":"$path"}"""))
        assertEquals(listOf("greet"), animator.controllerClips.map { it.name })
        assertEquals("Greet", animator.stateMachine?.currentState)
    }

    @Test
    fun SetController_EngineHumanoid_LoadsTheEngineClipsItLists() {
        val onFoot = listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding")
        val animator = Animator(onFoot.map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList())
        entity("Humanoid") {
            addComponent(SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "root", Matrix4f()), 1))))
            addComponent(animator)
        }

        val args = """{${target("Humanoid")},"controller":"$HUMANOID_CONTROLLER"}"""
        assertTrue(changed(AnimationOps.setController, args))

        assertEquals(HUMANOID_CONTROLLER, animator.controllerPath)
        val loaded = animator.controllerClips.map { it.name }
        assertTrue("swim_tread" in loaded, "$loaded")
    }

    @Test
    fun AudioComponentAndReverb_PatchFields_UndoRestores() {
        val audio = AudioComponent()
        val zone = ReverbZone()
        entity("Speaker") { addComponent(audio); addComponent(zone) }

        assertTrue(changed(AudioOps.editComponent, """{${target("Speaker")},"fields":{"volume":0.5,"bus":"MUSIC"}}"""))
        assertEquals(0.5f, audio.volume)
        assertEquals(BusId.MUSIC, audio.bus)
        assertTrue(session.undo())
        assertEquals(BusId.SFX, audio.bus)
        assertTrue(failed(AudioOps.editComponent, """{${target("Speaker")},"fields":{"loudness":1}}""").contains("no field 'loudness'"))

        assertTrue(changed(AudioOps.editReverbZone, """{${target("Speaker")},"fields":{"radius":12}}"""))
        assertEquals(12f, zone.radius)
        assertFalse(changed(AudioOps.editReverbZone, """{${target("Speaker")},"fields":{"radius":12}}"""))
    }

    @Test
    fun AddAudioComponent_AddsASourceAndUndoRemovesIt() {
        val go = entity("Silent")
        assertTrue(changed(AudioOps.addComponentOp, """{${target("Silent")},"sound":"Assets/Sounds/beep.ogg","bus":"ui"}"""))
        val source = go.requireComponent<AudioComponent>()
        assertEquals("Assets/Sounds/beep.ogg", source.soundFilePath)
        assertEquals(BusId.UI, source.bus)
        assertFalse(changed(AudioOps.addComponentOp, """{${target("Silent")},"sound":"Assets/Sounds/beep.ogg"}"""), "already plays it")
        assertTrue(session.undo())
        assertNull(go.getComponent<AudioComponent>())
    }

    @Test
    fun AudioBuses_ChangeTheProjectAndWriteIt() {
        assertTrue(changed(AudioOps.editBuses, """{"audio":{"musicVolume":0.25,"sfxMuted":true}}"""))
        assertEquals(0.25f, session.project.gameplaySettings.audio.musicVolume)
        assertTrue(projectFile.readText().contains("0.25"), "written to the project at once")
        assertTrue(session.undo())
        assertFalse(session.project.gameplaySettings.audio.sfxMuted)
    }

    @Test
    fun Joint_PatchFields_PickedByName() {
        val first = JointComponent()
        val second = JointComponent().apply { name = "Hinge" }
        entity("Door") {
            addComponent(first)
            attachComponent(second)
        }

        assertTrue(changed(PhysicsOps.editJoint, """{${target("Door")},"joint":"Hinge","fields":{"jointType":"HINGE","limitMax":0.5}}"""))
        assertEquals(JointType.HINGE, second.jointType)
        assertEquals(0.5f, second.limitMax)
        assertEquals(JointType.FIXED, first.jointType, "only the named joint changes")
        assertTrue(failed(PhysicsOps.editJoint, """{${target("Door")},"joint":"Nope","fields":{}}""").contains("named 'Nope'"))
    }

    @Test
    fun Scripts_PathPropertiesAndSave() {
        val script = ScriptComponent()
        entity("Scripted") { addComponent(script) }

        assertTrue(changed(ScriptOps.setPath, """{${target("Scripted")},"path":" Assets/Scripts/spin.kts "}"""))
        assertEquals("Assets/Scripts/spin.kts", script.path)
        assertTrue(changed(ScriptOps.editProperties, """{${target("Scripted")},"properties":{"speed":2.5,"label":"x"}}"""))
        assertEquals(mapOf("speed" to "2.5", "label" to "x"), script.properties.toMap())
        assertTrue(failed(ScriptOps.editProperties, """{${target("Scripted")},"properties":{"bad":[1]}}""").contains("properties.bad"))

        val file = File(projectDir, "Assets/Scripts/spin.kts")
        assertTrue(changed(ScriptOps.save, """{"path":"Assets/Scripts/spin.kts","text":"println(1)"}"""))
        assertEquals("println(1)", file.readText())
    }
}
