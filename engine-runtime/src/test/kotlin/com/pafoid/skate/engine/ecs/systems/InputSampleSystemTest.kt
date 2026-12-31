package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.locomotionOf
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.InputContextRequest
import com.pafoid.skate.engine.gameplay.LocomotionConfig
import com.pafoid.skate.engine.gameplay.LookTuning
import com.pafoid.skate.engine.gameplay.camera.FirstPersonCameraRig
import com.pafoid.skate.engine.gameplay.camera.FollowCameraRig
import com.pafoid.skate.engine.gameplay.camera.FollowTarget
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ContextBlocking
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.InputContext
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.ProjectContext
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InputSampleSystemTest {

    private val dt = 1f / 60f
    private val raw = FakeRawInput()
    private val map = CharacterActions.register(ActionMap())
    private val reader = ActionInputReader(raw, map)
    private val project = ProjectActions(map, { null })
    private val system = InputSampleSystem(reader, contexts = reader.contexts, actionMap = map, projectContext = project::context)
    private val scene = Scene("Level").also { it.isRunning = true }

    private fun spawn(state: InputStateComponent = InputStateComponent(), name: String = "Player"): InputStateComponent {
        scene.children.add(GameObject(name).addComponent(state))
        return state
    }

    private fun start() {
        system.init(scene)
        frame()
    }

    private fun frame(vararg keys: Int) {
        raw.keys.clear(); raw.keys += keys.toList()
        reader.update()
        system.update(dt)
    }

    private fun held(context: String) = reader.contexts.entries().firstOrNull { it.context == InputContext(context) }

    @Test
    fun Fields_MoveSprintCrouchFromKeys_AndNeutralOnRelease() {
        val s = spawn()
        start()
        frame(Keys.W, Keys.A, Keys.LEFT_SHIFT, Keys.LEFT_CONTROL)
        assertEquals(-1f, s.moveDirection.x)
        assertEquals(1f, s.moveDirection.y)
        assertTrue(s.sprintPressed)
        assertTrue(s.crouchPressed)
        frame()
        assertEquals(0f, s.moveDirection.length())
        assertFalse(s.sprintPressed || s.crouchPressed)
    }

    @Test
    fun Fields_FilledForAStateNestedOneGroupDeepAndMoved() {
        val s = InputStateComponent()
        val group = GameObject("Area").addComponent(Transform())
        val player = GameObject("Player").addComponent(s)
        scene.addChild(group)
        group.addChild(player)
        group.requireComponent<Transform>().translation.set(50f, 0f, 20f)
        start()
        frame(Keys.W)
        assertEquals(1f, s.moveDirection.y)
    }

    @Test
    fun Edges_JumpAndMountArePerFrame_AndSharedByAllCharacters() {
        val a = spawn(name = "A")
        val b = spawn(name = "B")
        start()
        frame(Keys.SPACE, Keys.E)
        assertTrue(a.jumpPressed && a.jumpHeld && a.mountPressed)
        assertTrue(b.jumpPressed, "the second character sees the same press (INP-01 I7)")
        frame(Keys.SPACE)
        assertFalse(a.jumpPressed || b.jumpPressed || a.mountPressed)
        assertTrue(a.jumpHeld)
    }

    @Test
    fun Look_StickUsesSensitivity_MouseOnlyWhenCaptured() {
        val s = spawn()
        start()
        raw.axes[2] = 1f
        raw.mouseDx = 4f; raw.mouseDy = -2f
        frame()
        assertEquals(2f, s.cameraLook.x, 1e-4f)
        assertEquals(0f, s.cameraLook.y, 1e-4f)
        assertEquals(0f, s.mouseLook.length(), 1e-4f)
        raw.captured = true
        frame()
        assertEquals(2.4f, s.cameraLook.x, 1e-4f)
        assertEquals(0.4f, s.mouseLook.x, 1e-4f, "the mouse's part alone")
        raw.axes[2] = 0f
        raw.captured = true
        frame()
        assertEquals(0.4f, s.cameraLook.x, 1e-4f)
        assertEquals(-0.2f, s.cameraLook.y, 1e-4f)
        system.sample(s, LookTuning(mouseSensitivity = 1f))
        assertEquals(4f, s.cameraLook.x, 1e-4f)
    }

    /** Degrees the follow and the first-person camera turned in half a second of frames. */
    private fun turned(fps: Int, input: () -> Unit): Pair<Float, Float> {
        val s = spawn(name = "Player $fps")
        start()
        val follow = FollowCameraComponent()
        val eyes = FirstPersonCameraComponent(pitch = 0f)
        val out = Transform()
        FollowCameraRig.update(follow, FollowTarget(Vector3f(), 0f), 0f, null, out)
        val from = follow.state.yaw
        input()
        repeat(fps / 2) {
            reader.update()
            system.update(1f / fps)
            val target = FollowTarget(Vector3f(), 0f, look = Vector2f(s.cameraLook))
            FollowCameraRig.update(follow, target, 1f / fps, null, out)
            FirstPersonCameraRig.update(eyes, target, 1f / fps, out, looking = true, steering = true)
        }
        return follow.state.yaw - from to -Math.toDegrees(eyes.state.lookYaw.toDouble()).toFloat()
    }

    @Test
    fun Look_TurnsTheCamerasTheSameAngleAtEveryFrameRate() {
        raw.captured = true
        for (fps in listOf(30, 60, 144)) {
            val (follow, eyes) = turned(fps) { raw.axes[2] = 1f; raw.mouseDx = 0f }
            assertEquals(60f, follow, 1e-2f, "stick, follow camera at $fps fps")
            assertEquals(60f, eyes, 1e-2f, "stick, first person at $fps fps")
            val (mouseFollow, mouseEyes) = turned(fps) { raw.axes[2] = 0f; raw.mouseDx = 600f / fps }
            assertEquals(30f, mouseFollow, 1e-2f, "300 units of mouse travel, follow camera at $fps fps")
            assertEquals(30f, mouseEyes, 1e-2f, "300 units of mouse travel, first person at $fps fps")
        }
    }

    @Test
    fun Look_TuningComesFromTheLocomotionComponent() {
        val tuned = LocomotionConfig(look = LookTuning(stickSensitivity = 3f, mouseSensitivity = 0.5f))
        val s = InputStateComponent()
        scene.children.add(GameObject("Player").addComponent(s).addComponent(locomotionOf(tuned)))
        start()
        raw.axes[2] = 1f
        frame()
        assertEquals(3f, s.cameraLook.x, 1e-4f)
    }

    @Test
    fun SilencedGameplay_GivesNeutralInput() {
        val s = spawn()
        start()
        reader.contexts.push(InputContext("menu"), priority = 100, blocking = ContextBlocking.ALL)
        frame(Keys.W, Keys.SPACE)
        assertEquals(0f, s.moveDirection.y)
        assertFalse(s.jumpHeld)
    }

    @Test
    fun ProjectAction_ReachesTheActionsMap_WithDownPressedReleasedAndValue() {
        project.apply(ProjectActionSet(actions = listOf(ProjectAction("fire", defaults = listOf(ActionBinding.Key(Keys.R))))))
        val s = spawn(InputStateComponent(actionBindings = listOf("fire")))
        start()

        frame(Keys.R)
        val fire = s.action("fire")
        assertTrue(fire.down && fire.pressed && !fire.released)
        assertEquals(1f, fire.value)
        frame(Keys.R)
        assertTrue(s.action("fire").down && !s.action("fire").pressed)
        frame()
        assertTrue(!s.action("fire").down && s.action("fire").released)
        frame()
        assertFalse(s.action("fire").released)
        assertEquals(setOf("fire"), s.actions.keys, "only the listed ids are sampled")
        assertFalse(s.action(CharacterActions.JUMP).down)
    }

    @Test
    fun EmptyActionBindings_SampleEveryDefinedAction_IncludingProjectOnes() {
        project.apply(ProjectActionSet(actions = listOf(ProjectAction("fire", defaults = listOf(ActionBinding.Key(Keys.R))))))
        val s = spawn()
        start()
        frame(Keys.R, Keys.SPACE)
        assertTrue(s.action("fire").pressed)
        assertTrue(s.action(CharacterActions.JUMP).pressed)
        assertEquals(map.names, s.actions.keys)
    }

    @Test
    fun ActionsFor_ReadsTheComponent_NotTheDevice() {
        project.apply(ProjectActionSet(actions = listOf(ProjectAction("fire", defaults = listOf(ActionBinding.Key(Keys.R))))))
        val s = spawn(InputStateComponent(actionBindings = listOf("fire")))
        start()
        frame(Keys.R)
        val actions = system.actionsFor(s)
        raw.keys.clear()
        assertTrue(actions.isDown("fire") && actions.wasPressed("fire"), "this frame's sample, until the next frame")
        assertFalse(actions.isDown(CharacterActions.JUMP), "not listed, so not readable")
    }

    @Test
    fun DeclaredContexts_AreLeasedWhileEnabled_AndReleasedOnDisable() {
        project.apply(ProjectActionSet(contexts = listOf(ProjectContext("vehicle", priority = 7, blocking = ContextBlocking.NONE))))
        val s = spawn(InputStateComponent(contexts = listOf("vehicle", "aim")))
        start()
        assertEquals(7, held("vehicle")?.priority)
        assertEquals(ContextBlocking.NONE, held("vehicle")?.blocking)
        assertEquals(0, held("aim")?.priority, "a context that is not a project context gets the defaults")

        s.enabled = false
        frame()
        assertNull(held("vehicle"))
        assertNull(held("aim"))
        s.enabled = true
        frame()
        assertEquals(7, held("vehicle")?.priority)

        s.gameObject.orFail().isEnabled = false
        frame()
        assertNull(held("vehicle"), "a disabled object holds nothing")
        s.gameObject.orFail().isEnabled = true
        frame()
        scene.removeChild(s.gameObject.orFail())
        frame()
        assertNull(held("vehicle"), "an object that left the scene holds nothing")
    }

    @Test
    fun Contexts_AreReleasedWhenPlayStops_AndOnSceneLoad() {
        val s = spawn(InputStateComponent(contexts = listOf("aim")))
        start()
        system.holdContexts(s, listOf(InputContextRequest(InputContext("ride"), priority = 10)))
        assertEquals(10, held("ride")?.priority)

        system.init(scene)
        assertNull(held("aim"))
        assertNull(held("ride"))
        frame()
        assertTrue(held("aim") != null)
        scene.isRunning = false
        frame()
        assertNull(held("aim"), "Stop releases every context")
    }

    @Test
    fun WishedContexts_AddToDeclaredOnes_AndGoWithTheObject() {
        val s = spawn(InputStateComponent(contexts = listOf("aim")))
        start()
        system.actionsFor(s).holdContexts(listOf(InputContextRequest(InputContext("ride"), priority = 10)))
        frame()
        assertTrue(held("ride") != null && held("aim") != null)
        system.holdContexts(s, emptyList())
        assertNull(held("ride"))
        assertTrue(held("aim") != null)

        system.holdContexts(s, listOf(InputContextRequest(InputContext("ride"))))
        s.enabled = false
        frame()
        assertNull(held("ride"))
        system.holdContexts(s, listOf(InputContextRequest(InputContext("ride"))))
        assertNull(held("ride"), "a state that is not sampled cannot hold contexts")
    }

    @Test
    fun ChangedWish_ResamplesAtOnce_SoTheSameFrameReadsTheNewContext() {
        map.define(com.pafoid.skate.engine.input.ActionDefinition("ride.push", InputContext("ride"), "Test", defaults = listOf(ActionBinding.Key(Keys.LEFT_SHIFT))))
        val s = spawn()
        start()
        frame(Keys.LEFT_SHIFT)
        assertTrue(s.sprintPressed)
        assertFalse(s.action("ride.push").down, "ride is not held yet")

        system.holdContexts(s, listOf(InputContextRequest(InputContext("ride"), priority = 10)))

        assertTrue(s.action("ride.push").down, "the same frame already reads the ride context")
        assertFalse(s.sprintPressed, "Shift is consumed by ride.push")
    }

    @Test
    fun NetworkSource_IsNotTouched_AndHoldsNoContext() {
        val s = spawn(InputStateComponent(source = InputSource.NETWORK, contexts = listOf("aim")))
        start()
        s.moveDirection.set(0.5f, 1f); s.jumpHeld = true
        frame(Keys.S, Keys.LEFT_SHIFT)
        assertEquals(0.5f, s.moveDirection.x)
        assertEquals(1f, s.moveDirection.y)
        assertTrue(s.jumpHeld)
        assertFalse(s.sprintPressed)
        assertNull(held("aim"))
    }

    @Test
    fun AiSource_IsNotOverwritten_EnabledOrNot() {
        val s = spawn(InputStateComponent(source = InputSource.AI, contexts = listOf("aim")))
        start()
        s.driveAi(0f, 0.5f, sprint = true)
        frame(Keys.S, Keys.SPACE)
        assertEquals(0.5f, s.moveDirection.y, "the brain's move, not S")
        assertTrue(s.worldMove)
        assertTrue(s.sprintPressed)
        assertFalse(s.jumpHeld, "Space is not read")
        assertNull(held("aim"))
        s.enabled = false
        frame(Keys.W)
        assertEquals(0.5f, s.moveDirection.y, "a disabled AI state is not reset either")
    }

    @Test
    fun TakenOverAiState_IsSampledCameraRelativeAgain() {
        val s = spawn(InputStateComponent(source = InputSource.AI))
        start()
        s.driveAi(1f, 0f)
        s.source = InputSource.LOCAL
        frame(Keys.W)
        assertFalse(s.worldMove, "the player's move reads against the camera")
        assertEquals(1f, s.moveDirection.y)
    }

    @Test
    fun StateHandedFromThePlayerToAnAi_StartsNeutral_ThenIsLeftToIt() {
        val s = spawn()
        start()
        frame(Keys.W, Keys.LEFT_SHIFT)
        s.source = InputSource.AI
        frame(Keys.W, Keys.LEFT_SHIFT)
        assertEquals(0f, s.moveDirection.length(), "the last keys do not keep walking it")
        assertFalse(s.sprintPressed)
        assertTrue(s.actions.isEmpty())
        s.driveAi(0.3f, 0f)
        frame()
        assertEquals(0.3f, s.moveDirection.x, "from then on the AI's input stays")
    }

    @Test
    fun NoneSource_IsKeptNeutral() {
        val s = spawn(InputStateComponent(source = InputSource.NONE))
        start()
        s.jumpHeld = true
        frame(Keys.W, Keys.SPACE)
        assertFalse(s.jumpHeld)
        assertEquals(0f, s.moveDirection.length())
        assertTrue(s.actions.isEmpty())
    }

    @Test
    fun StoppedScene_DoesNotSample() {
        val s = spawn()
        start()
        scene.isRunning = false
        frame(Keys.SPACE)
        assertFalse(s.jumpHeld)
    }

    @Test
    fun Presets_AreAppliedOnSceneStart_AndAgainAfterAChange() {
        ActionPresets.register("gpl40b.test") { m ->
            if (m.definition("gpl40b.extra") == null) {
                m.define(com.pafoid.skate.engine.input.ActionDefinition("gpl40b.extra", InputContext.GAMEPLAY, "Test"))
            }
        }
        system.init(scene)
        assertTrue(map.definition("gpl40b.extra") != null)
        map.remove("gpl40b.extra")
        ActionPresets.invalidate()
        frame()
        assertTrue(map.definition("gpl40b.extra") != null)
    }

    @AfterEach
    fun forgetThePreset() = ActionPresets.unregister("gpl40b.test")

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class) // descriptor element access
    @Test
    fun Serialization_KeepsTuning_NotPerFrameValues() {
        val names = kotlinx.serialization.serializer(InputStateComponent::class.java).descriptor.let { d ->
            (0 until d.elementsCount).map(d::getElementName)
        }
        assertTrue(names.containsAll(listOf("source", "actionBindings", "contexts")))
        assertFalse(names.any { it in setOf("moveDirection", "cameraLook", "jumpPressed", "jumpHeld", "sprintPressed", "crouchPressed", "mountPressed", "sampled") })
    }

    @Test
    fun DeadCharacter_IsNeutral_KeepsItsContexts_AndListensAgainOnceAlive() {
        val s = spawn(InputStateComponent(contexts = listOf("Riding")))
        val health = HealthComponent()
        scene.children.single().addComponent(health)
        start()
        frame(Keys.W, Keys.SPACE)
        assertEquals(1f, s.moveDirection.y)
        health.dead = true
        frame(Keys.W, Keys.SPACE)
        assertEquals(0f, s.moveDirection.length())
        assertFalse(s.jumpHeld || s.action(CharacterActions.JUMP).down)
        assertTrue(held("Riding") != null)
        system.holdContexts(s, listOf(InputContextRequest(InputContext("Other"))))
        assertEquals(0f, s.moveDirection.length(), "a context change does not sample a dead character")
        health.dead = false
        frame(Keys.W)
        assertEquals(1f, s.moveDirection.y)
    }
}
