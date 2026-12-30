package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.editor.commands.animation.ControllerEditCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.animation.edit.SkClip
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.AnimEventDef
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ControllerProblem
import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.ParameterUsage
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AnimatorWindowControllerTest {

    @TempDir
    lateinit var project: File

    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val skeleton = Skeleton(Bone(0, "root", Matrix4f()), 1)
    private val logger = LoggerService()
    private val saved = mutableListOf<String>()
    private val assigned = mutableListOf<String>()

    private val animationsDir get() = File(project, "Assets/Animations")

    private fun clip(name: String, duration: Float = 1f) = Animation(name, emptyList(), duration, "$name.glb")

    private fun controller(projectClips: List<ProjectClip> = emptyList()) = controller { projectClips }

    private fun controller(projectClips: () -> List<ProjectClip>) = AnimatorWindowController(
        execute = { undo.executeCommand(it) },
        resolve = { path ->
            val file = File(path)
            when {
                file.isFile -> ResolvedController(path, file, file.readText())
                path == Assets.Configs.SKATER_CONTROLLER -> ResolvedController(
                    path, null, CharacterConfigs.readText(path).orFail(),
                )
                else -> null
            }
        },
        project = AnimatorWindowProject(projectClips) { project },
        onSaved = { saved += it.path },
        assignController = { animator, path -> animator.controllerPath = path; assigned += path },
    )

    private fun opened(asset: AnimationControllerAsset): AnimatorWindowController {
        val file = File(animationsDir, "c.controller.json").apply { parentFile.mkdirs(); writeText(asset.toJson()) }
        return controller().also { assertTrue(it.open(file.absolutePath)) }
    }

    private val twoStates = AnimationControllerAsset(
        "c", "a", listOf(StateDef("a", "x"), StateDef("b", "y")),
        listOf(TransitionDef("a", "b", hasExitTime = true)),
        layout = mapOf("a" to NodePos(0f, 0f), "b" to NodePos(200f, 0f)),
    )

    @Test
    fun Acceptance_BuildFromScratch_SaveAndDriveACharacter() {
        val jumpFile = ProjectClip("jump", "Assets/Animations/jump.skanim")
        val w = controller(listOf(jumpFile))
        w.preview = Animator(animations = mutableListOf(clip("idle"), clip("walk")))
        assertTrue(w.newController("Hero"))
        val doc = w.document.orFail()
        assertEquals("Hero.controller.json", doc.file.orFail().name)
        assertTrue(doc.file.isFile, "New writes the file")

        assertTrue(w.renameState("Idle", "idle"))
        val walk = w.addState(NodePos(220f, 0f)).orFail()
        assertTrue(w.renameState(walk, "walk"))
        val jump = w.addStateFromClip(w.clipOptions().first { it.name == "jump" }, NodePos(440f, 0f)).orFail()
        assertEquals("jump", jump)
        assertTrue(w.setClip("idle", w.clipOptions().first { it.name == "idle" }))
        assertTrue(w.setClip("walk", w.clipOptions().first { it.name == "walk" }))
        assertEquals(
            listOf("Assets/Animations/jump.skanim"),
            w.asset.orFail().clips,
            "a project clip is listed in the controller",
        )

        val speed = w.parameterEdits.add(ParameterType.FLOAT).orFail()
        assertTrue(w.parameterEdits.rename(speed, "speed"))
        val trig = w.parameterEdits.add(ParameterType.TRIGGER).orFail()
        assertTrue(w.parameterEdits.rename(trig, "kick"))

        w.transitions.startConnect("idle")
        val t0 = w.transitions.connectTo("walk").orFail()
        assertTrue(w.transitions.update(t0) { it.copy(hasExitTime = false) })
        assertTrue(w.transitions.addCondition(t0))
        assertTrue(w.transitions.setCondition(t0, 0, TransitionCondition("speed", ConditionOp.GREATER, 1f)))
        w.transitions.startConnect("walk")
        val t1 = w.transitions.connectTo("jump").orFail()
        assertTrue(w.transitions.update(t1) { it.copy(hasExitTime = false, duration = 0f) })
        assertTrue(w.transitions.addCondition(t1))
        assertTrue(w.transitions.setCondition(t1, 0, TransitionCondition("kick", ConditionOp.GREATER)))
        assertEquals(
            ConditionOp.TRIGGER,
            w.asset.orFail().transitions[t1].conditions.single().op,
            "a trigger only offers 'is set'",
        )

        assertTrue(w.errors().isEmpty(), w.errors().joinToString())
        assertTrue(doc.dirty)
        assertTrue(w.save())
        assertFalse(doc.dirty)
        assertEquals(listOf(doc.path), saved, "save asks for the characters to be rebuilt")

        val character = Animator(animations = mutableListOf(clip("idle"), clip("walk")))
        character.controllerPath = doc.file.absolutePath
        assertTrue(character.resolveController(logger, skeleton, loadClip = { if (it == jumpFile.path) clip("jump") else null }))
        val machine = character.stateMachine.orFail()
        assertEquals("idle", machine.currentState)
        machine.update(0.1f)
        assertEquals("idle", machine.currentState)
        machine.parameters.setFloat("speed", 2f)
        repeat(20) { machine.update(0.05f) }
        assertEquals("walk", machine.currentState)
        machine.parameters.setTrigger("kick")
        machine.update(0.05f)
        assertEquals("jump", machine.currentState)
    }

    @Test
    fun Follow_ShowsTheSelectedAnimatorsController_OrAnEmptyStateWhenItHasNone() {
        val w = controller()
        val withController = GameObject("A").apply {
            val animator = Animator(animations = mutableListOf())
            animator.controllerPath = Assets.Configs.SKATER_CONTROLLER
            addComponent(animator)
        }
        val without = GameObject("B").apply { addComponent(Animator(animations = mutableListOf())) }
        val plain = GameObject("C")

        w.follow(withController)
        assertNotNull(w.document)
        assertNull(w.animatorWithoutController)

        w.follow(plain)
        assertNotNull(w.document)

        w.follow(without)
        assertNull(w.document)
        assertNotNull(w.animatorWithoutController)

        w.follow(withController)
        assertNotNull(w.document)
        assertNull(w.animatorWithoutController)
    }

    @Test
    fun AnotherControllerOpen_ReadsTheCharactersFileOnce_NotOnEveryFrame() {
        fun file(name: String) = File(animationsDir, "$name.controller.json").apply {
            parentFile.mkdirs()
            writeText(twoStates.toJson())
        }
        val own = file("own")
        val other = file("other")
        val relative = "Assets/Animations/own.controller.json"
        var reads = 0
        val w = AnimatorWindowController(
            execute = { undo.executeCommand(it) },
            resolve = { path ->
                reads++
                AnimatorWindowWiring.resolve(path, project)
            },
            project = AnimatorWindowProject(dir = { project }),
        )
        val character = Animator(animations = mutableListOf(clip("x"), clip("y"))).apply { controllerPath = relative }
        assertTrue(character.resolveController(logger, skeleton, read = { own.readText() }))
        w.preview = character
        assertTrue(w.open(other.absolutePath))

        reads = 0
        repeat(100) {
            assertTrue(w.canUseOnPreview)
            assertNull(w.liveMachine)
        }
        assertEquals(1, reads)

        character.controllerPath = other.absolutePath
        assertFalse(w.canUseOnPreview, "the character's new controller is looked up")
        assertNotNull(w.liveMachine)

        character.controllerPath = relative
        assertTrue(w.open(own.absolutePath))
        assertFalse(w.canUseOnPreview, "the same file under another spelling of its path")
        assertNotNull(w.liveMachine)
    }

    @Test
    fun EngineDefault_IsReadOnly_AndAProjectCopyIsEditable() {
        val w = controller()
        val skater = Animator(animations = mutableListOf()).apply { controllerPath = Assets.Configs.SKATER_CONTROLLER }
        assertTrue(w.openFor(skater))
        assertTrue(w.document.orFail().readOnly)
        assertNull(w.addState(NodePos(0f, 0f)))
        assertEquals(READ_ONLY_MESSAGE, w.message)
        assertEquals(0, undo.getUndoCount())
        assertFalse(w.canUseOnPreview)

        assertTrue(w.makeProjectCopy())
        val copy = w.document.orFail()
        assertFalse(copy.readOnly)
        assertEquals("skater.controller.json", copy.file.orFail().name)
        assertEquals(File(animationsDir, "skater.controller.json").absoluteFile, copy.file.absoluteFile)
        assertTrue(w.canUseOnPreview)
        w.usePreviewOnDocument()
        assertEquals(listOf(copy.file.absolutePath), assigned)
        assertFalse(w.canUseOnPreview)
        assertNotNull(w.addState(NodePos(0f, 0f)))
    }

    @Test
    fun Edits_UndoAndRedo_AndRefusedEditsAddNoHistory() {
        val w = opened(twoStates)
        assertFalse(w.renameState("a", "b"))
        assertEquals(ControllerProblem.STATE_NAME_TAKEN.messageKey, w.message)
        assertEquals(listOf<Any>("b"), w.messageArgs)
        assertEquals(0, undo.getUndoCount())

        assertTrue(w.renameState("a", "start"))
        assertEquals("start", w.asset.orFail().defaultState)
        assertEquals(NodePos(0f, 0f), w.asset.orFail().layout["start"], "the layout follows a rename")
        assertEquals("start", w.asset.orFail().transitions[0].from)
        undo.undo()
        assertEquals("a", w.asset.orFail().defaultState)
        undo.redo()
        assertEquals("start", w.asset.orFail().defaultState)
        val command = undo.getUndoHistory().last() as ControllerEditCommand
        assertEquals("command.ControllerEditCommand.rename_state", command.displayNameKey)
    }

    @Test
    fun Delete_DropsTransitions_RefusesTheLastState_AndAnyStateDropsItsOwn() {
        val w = opened(twoStates.copy(transitions = twoStates.transitions + TransitionDef(null, "a", listOf(TransitionCondition("go", ConditionOp.TRUE)))))
        w.select("b")
        assertTrue(w.deleteSelection())
        assertEquals(listOf("a"), w.asset.orFail().states.map { it.name })
        assertEquals(1, w.asset.orFail().transitions.size, "a -> b went with b")
        assertTrue("b" !in w.asset.orFail().layout)
        w.select(ANY_STATE_NODE)
        assertTrue(w.deleteSelection())
        assertTrue(w.asset.orFail().transitions.isEmpty())
        w.select("a")
        assertFalse(w.deleteSelection())
        assertEquals(ControllerProblem.NO_STATES.messageKey, w.message)
    }

    @Test
    fun Duplicate_WithAndWithoutTransitions() {
        val w = opened(twoStates)
        w.select("b")
        assertEquals(listOf("b 2"), w.duplicateSelection())
        assertEquals(1, w.asset.orFail().transitions.size, "plain Duplicate copies no transition (Q3)")
        assertEquals(NodePos(230f, 30f), w.asset.orFail().layout["b 2"])
        assertEquals(setOf("b 2"), w.selectedNodes)
        w.select("b")
        assertEquals(listOf("b 3"), w.duplicateSelection(withTransitions = true))
        assertTrue(w.asset.orFail().transitions.any { it.from == "a" && it.to == "b 3" })
    }

    @Test
    fun Drag_IsOneCommand() {
        val w = opened(twoStates)
        w.select("a")
        w.select("b", additive = true)
        w.beginDrag("a")
        w.dragTo(10f, 0f)
        w.dragTo(40f, 20f)
        assertEquals(NodePos(240f, 20f), w.asset.orFail().layout["b"], "previewed live")
        w.endDrag()
        assertEquals(1, undo.getUndoCount())
        assertEquals(ControllerAction.MOVE_STATES, (undo.getUndoHistory().single() as ControllerEditCommand).action)
        undo.undo()
        assertEquals(NodePos(0f, 0f), w.asset.orFail().layout["a"])
    }

    @Test
    fun AddingAState_MovesNoOther_AndTheSavedFileHoldsEveryPlace() {
        val fromAny = TransitionDef(null, "b", listOf(TransitionCondition("go", ConditionOp.TRUE)))
        val unplaced = twoStates.copy(
            transitions = twoStates.transitions + fromAny,
            layout = emptyMap(),
        )
        val w = opened(unplaced)
        val before = w.positions()
        assertEquals(setOf("a", "b", ANY_STATE_NODE), before.keys)

        val first = w.addState(NodePos(-300f, -200f)).orFail()
        assertEquals(before, w.positions() - first)
        val second = w.addState(NodePos(500f, 300f)).orFail()
        assertEquals(before, w.positions() - first - second)

        assertTrue(w.save())
        val read = animationControllerFromJson(w.document.orFail().file.orFail().readText())
        assertEquals(before + (first to NodePos(-300f, -200f)) + (second to NodePos(500f, 300f)), read.layout)

        undo.undo()
        undo.undo()
        assertEquals(before, w.positions())
    }

    @Test
    fun DraggingAState_MovesNoOther_EvenWhenNoPlaceWasStored() {
        val w = opened(twoStates.copy(layout = emptyMap()))
        val before = w.positions()
        w.beginDrag("a")
        w.dragTo(0f, 400f)
        assertEquals(before["b"], w.positions()["b"])
        w.dragTo(0f, 0f)
        w.endDrag()
        assertEquals(0, undo.getUndoCount(), "dropped where it was")
        assertFalse(w.document.orFail().dirty)
    }

    @Test
    fun Undo_ThatRemovesTheSelectedItem_ClearsTheSelection() {
        val w = opened(twoStates)
        w.transitions.startConnect("b")
        assertEquals(1, w.transitions.connectTo("a"))
        assertEquals(1, w.selectedTransition)
        undo.undo()
        assertNull(w.selectedTransition)

        val added = w.addState(NodePos(0f, 200f)).orFail()
        w.select("a", additive = true)
        assertEquals(setOf(added, "a"), w.selectedNodes)
        undo.undo()
        assertEquals(setOf("a"), w.selectedNodes)

        assertTrue(w.renameState("a", "start"))
        assertEquals(setOf("start"), w.selectedNodes)
    }

    @Test
    fun Parameters_RenameFollowsConditions_RemoveRefusedWhileUsed() {
        val w = opened(twoStates.copy(transitions = listOf(TransitionDef("a", "b", listOf(TransitionCondition("go", ConditionOp.TRUE))))))
        assertEquals(listOf("go"), w.parameters().map { it.name }, "undeclared names are inferred")
        assertFalse(w.isDeclared("go"))
        assertTrue(w.parameterEdits.set("go", ParameterType.BOOL, 1f))
        assertTrue(w.isDeclared("go"), "editing an inferred parameter declares it")
        assertTrue(w.parameterEdits.rename("go", "ready"))
        assertEquals("ready", w.asset.orFail().transitions[0].conditions[0].parameter)
        assertFalse(w.parameterEdits.remove("ready"))
        assertEquals(ControllerProblem.PARAMETER_USED.messageKey, w.message)
        assertEquals(listOf("ready", listOf(ParameterUsage.Transition(null, "a", "b"))), w.messageArgs)
        assertTrue(w.transitions.removeCondition(0, 0))
        assertTrue(w.parameterEdits.remove("ready"))
    }

    @Test
    fun RequestTransition_DeclaresTheBool_AndTagsIt() {
        val w = opened(twoStates)
        val index = w.transitions.addRequest("a", "b").orFail()
        assertEquals(
            TransitionCondition("b", ConditionOp.TRUE),
            w.asset.orFail().transitions[index].conditions.single(),
        )
        val p = w.parameters().single { it.name == "b" }
        assertTrue(w.isRequest(p))
        assertEquals(index, w.selectedTransition)
    }

    @Test
    fun TransitionPriority_MovesAmongTheSameSource() {
        val w = opened(twoStates.copy(transitions = listOf(
            TransitionDef("a", "b", hasExitTime = true),
            TransitionDef("b", "a", hasExitTime = true),
            TransitionDef("a", "b", listOf(TransitionCondition("go", ConditionOp.TRUE))),
        )))
        assertEquals(listOf(0, 2), w.transitions.from("a"))
        w.selectTransition(2)
        assertTrue(w.transitions.move(2, -1))
        assertEquals("go", w.asset.orFail().transitions[0].conditions.single().parameter)
        assertEquals(0, w.selectedTransition)
        assertFalse(w.transitions.move(0, -1), "already first")
    }

    @Test
    fun CopyPaste_KeepsInnerTransitions() {
        val w = opened(twoStates)
        w.selectNodes(setOf("a", "b"))
        assertTrue(w.copySelection())
        assertTrue(w.paste())
        assertEquals(listOf("a", "b", "a 2", "b 2"), w.asset.orFail().states.map { it.name })
        assertTrue(w.asset.orFail().transitions.any { it.from == "a 2" && it.to == "b 2" })
        assertEquals(NodePos(40f, 40f), w.asset.orFail().layout["a 2"])
        assertEquals(1, undo.getUndoCount())
    }

    @Test
    fun StateIkWeights_PickFromThePreviewsChains_AndUndo() {
        val w = opened(twoStates)
        val character = GameObject("Skater")
        val animator = Animator()
        character.addComponent(animator)
        character.addComponent(IkSetup(mutableListOf(IkChainDef("Left foot"), IkChainDef("Look", IkChainKind.LOOK))))
        w.preview = animator
        val a = { w.asset.orFail().states.first { it.name == "a" } }
        assertEquals(listOf("Left foot", "Look"), w.ikWeights.options(a()))
        assertEquals("Look", w.ikWeights.add("a", "Look"))
        assertEquals(mapOf("Look" to 0f), a().ik, "a new entry turns the chain off in this state")
        assertEquals(listOf("Left foot"), w.ikWeights.options(a()))
        assertTrue(w.ikWeights.set("a", "Look", 0.4f))
        assertEquals(0.4f, a().ik["Look"])
        assertTrue(w.ikWeights.rename("a", "Look", "Gaze"))
        assertEquals(false, w.ikWeights.isKnown("Gaze"), "the inspector warns about a name the character does not have")
        assertTrue(w.ikWeights.remove("a", "Gaze"))
        assertTrue(a().ik.isEmpty())
        undo.undo()
        assertEquals(mapOf("Gaze" to 0.4f), a().ik)
        w.preview = null
        assertEquals("chain", w.ikWeights.add("b"), "without a preview: a placeholder name")
        assertNull(w.ikWeights.isKnown("chain"))
    }

    @Test
    fun StateEvents_AndSave_UndoMakesItDirtyAgain() {
        val w = opened(twoStates)
        assertTrue(w.addEvent("a", 0.5f, "step"))
        assertTrue(w.updateEvent("a", 0, AnimEventDef(1.4f, "land")))
        assertEquals(AnimEventDef(1f, "land"), w.asset.orFail().states[0].events.single(), "times stay normalized")
        assertTrue(w.save())
        assertFalse(w.document.orFail().dirty)
        val back = animationControllerFromJson(w.document.orFail().file.orFail().readText())
        assertEquals(w.asset, back)
        undo.undo()
        assertTrue(w.document.orFail().dirty)
        assertFalse(File(w.document.orFail().file.orFail().path + ".tmp").exists())
    }

    @Test
    fun ReopeningKeepsTheDocument_AndPreviewLinkFindsTheMachine() {
        val w = opened(twoStates)
        val doc = w.document.orFail()
        w.addState(NodePos(0f, 100f))
        assertTrue(w.open(doc.file.orFail().absolutePath))
        assertTrue(w.document === doc)
        val character = Animator(animations = mutableListOf(clip("x"), clip("y")))
        character.controllerPath = doc.file.absolutePath
        assertTrue(character.resolveController(logger, skeleton))
        w.preview = character
        assertNotNull(w.liveMachine)
        val go = w.parameters().firstOrNull()
        assertNull(go)
        character.controllerPath = "elsewhere.controller.json"
        assertNull(w.liveMachine)
    }

    @Test
    fun ClipOptions_CharacterThenControllerThenProjectThenPoses() {
        val w = controller(listOf(ProjectClip("x", "Assets/Animations/x.skanim"), ProjectClip("kick", "Assets/Animations/kick.skanim")))
        val file = File(animationsDir, "c.controller.json").apply {
            parentFile.mkdirs()
            writeText(twoStates.copy(clips = listOf("Assets/Animations/kick.skanim")).toJson())
        }
        w.open(file.absolutePath)
        w.preview = Animator(animations = mutableListOf(clip("x")))
        val options = w.clipOptions()
        assertEquals(listOf("x" to ClipSource.CHARACTER, "kick" to ClipSource.CONTROLLER), options.map { it.name to it.source })
        assertTrue(w.errors().any { it.contains("'y'") }, "b plays y, which the preview does not have")
    }

    @Test
    fun ProjectClip_ListedByGuid_RenamedWhileOpen_StaysTheControllersClip() {
        fun clipFile(name: String) = File(animationsDir, name)
        animationsDir.mkdirs()
        clipFile("kick.skanim").writeText(SkAnimFormat.encode(SkClip(name = "kick", duration = 1f)))
        val scanner = ProjectClipScanner(rescanMillis = 0L) { project }
        val w = controller { scanner.clips() }
        assertTrue(w.newController("Fighter"))
        w.preview = Animator()
        w.addStateFromClip(w.clipOptions().single { it.name == "kick" }, NodePos(0f, 0f))
        val guid = AssetRegistry(project).register(clipFile("kick.skanim")).value
        assertEquals(listOf(guid), w.asset?.clips)
        assertEquals(listOf("Assets/Animations/kick.skanim"), w.clipFiles())

        assertTrue(AssetRegistry(project).apply { scan() }.move(clipFile("kick.skanim"), clipFile("punch.skanim")))

        assertEquals(listOf("Assets/Animations/punch.skanim"), w.clipFiles())
        assertEquals(ClipSource.CONTROLLER, w.clipOptions().single { it.name == "kick" }.source)
        assertTrue(w.errors().isEmpty(), w.errors().joinToString())
        assertTrue(w.save())
        val saved = checkNotNull(w.document?.file) { "no file" }.readText()
        assertEquals(listOf(guid), animationControllerFromJson(saved).clips)
    }

    @Suppress("unused")
    private fun Command.name() = getDisplayName()
}
