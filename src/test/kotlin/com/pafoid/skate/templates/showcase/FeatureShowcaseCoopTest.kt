package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.UiNavigationActions
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptParameters
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Co-op station's script moves each cube from its own player's gamepad only. */
class FeatureShowcaseCoopTest {

    private val source = FeatureShowcase::class.java
        .getResourceAsStream("/templates/showcase/${FeatureShowcase.COOP_SCRIPT}")!!
        .bufferedReader().use { it.readText() }

    /** One device's action values; a player view never reads keys. */
    private class Pad(val values: Map<String, Float>, override val isConnected: Boolean = true) : ScriptInput {
        override fun isKeyDown(key: Int) = false
        override fun isKeyPressed(key: Int) = false
        override fun isKeyReleased(key: Int) = false
        override fun isMouseButtonDown(button: Int) = false
        override fun action(name: String) = values[name] ?: 0f
    }

    /** The station at the origin, cube 1 at x = -1.5 and cube 2 at x = 1.5, like the area's local layout. */
    private class Rig(singlePlayer: Map<String, Float>, private val pads: List<Pad>) {
        val errors = mutableListOf<ScriptError>()
        val materials = List(2) { Material(baseColor = Vector4f(1f)) }
        val label = UITextComponent("showcase.coop", listOf("0"))
        private val root = Scene().apply {
            FeatureShowcase.COOP_CUBES.forEachIndexed { i, name ->
                addChild(GameObject(name).addComponent(Transform(Vector3f(FeatureShowcase.COOP_START_X[i], 0.4f, 0f)))
                    .addComponent(RenderComponent(material = materials[i])))
            }
            addChild(GameObject(FeatureShowcase.COOP_LABEL).addComponent(label))
        }
        private val station = GameObject(FeatureShowcase.COOP_STATION).addComponent(Transform())
        private val component = ScriptComponent(FeatureShowcase.COOP_SCRIPT).also { station.addComponent(it) }
        private val input = object : ScriptInput by Pad(singlePlayer) {
            override fun player(index: Int): ScriptInput =
                pads.getOrElse(index) { Pad(emptyMap(), isConnected = false) }
            override val playerCount get() = pads.count { it.isConnected }
            override val isConnected get() = true
        }

        fun cube(i: Int): Vector3f = root.children[i].getComponent<Transform>()!!.translation

        fun run(source: String, seconds: Float) {
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(KotlinScriptHost()) },
                services = ScriptServices(input = input),
                sceneRoot = { root },
                onError = { errors += it },
                readSource = { source },
            )
            repeat((seconds * 60f).toInt()) { runtime.update(listOf(component), 1f / 60f) }
            runtime.stop()
        }
    }

    private val x = FeatureShowcase.COOP_X_ACTION
    private val y = FeatureShowcase.COOP_Y_ACTION

    @Test
    fun CoopScript_DeclaresSpeed() {
        assertEquals(listOf("speed"), ScriptParameters.parse(source).map { it.name })
    }

    @Test
    fun CoopScript_EachCubeFollowsOnlyItsOwnPlayersPad() {
        val rig = Rig(emptyMap(), listOf(Pad(mapOf(x to -1f)), Pad(mapOf(y to 1f)))).apply { run(source, 0.2f) }

        assertEquals(emptyList(), rig.errors)
        // Player 1 goes left at 2.5 m/s and stays on its line; player 2 goes up the stick, towards -Z.
        assertTrue(rig.cube(0).x < -1.5f - 0.3f, "player 1's cube did not move left: ${rig.cube(0)}")
        assertEquals(0f, rig.cube(0).z, 1e-5f)
        assertEquals(1.5f, rig.cube(1).x, 1e-5f)
        assertTrue(rig.cube(1).z < -0.3f, "player 2's cube did not move away: ${rig.cube(1)}")
        assertEquals(listOf("2"), rig.label.args)
    }

    @Test
    fun CoopScript_SinglePlayerInput_MovesNeitherCube() {
        val rig = Rig(mapOf(x to 1f, y to 1f), listOf(Pad(emptyMap()), Pad(emptyMap()))).apply { run(source, 0.2f) }

        assertEquals(emptyList(), rig.errors)
        assertEquals(Vector3f(-1.5f, 0.4f, 0f), rig.cube(0))
        assertEquals(Vector3f(1.5f, 0.4f, 0f), rig.cube(1))
    }

    @Test
    fun CoopScript_CubesStayOnThePad() {
        val pads = listOf(Pad(mapOf(x to -1f, y to -1f)), Pad(mapOf(x to 1f, y to 1f)))
        val rig = Rig(emptyMap(), pads).apply { run(source, 3f) }

        assertEquals(Vector3f(-2.6f, 0.4f, 1.6f), rig.cube(0))
        assertEquals(Vector3f(2.6f, 0.4f, -1.6f), rig.cube(1))
    }

    @Test
    fun CoopScript_UnpluggedPad_TurnsItsCubeGreyAndKeepsTheOtherColoured() {
        val pads = listOf(Pad(emptyMap(), isConnected = false), Pad(emptyMap()))
        val rig = Rig(emptyMap(), pads).apply { run(source, 0.1f) }

        assertEquals(emptyList(), rig.errors)
        assertEquals(Vector4f(0.45f, 0.45f, 0.45f, 1f), rig.materials[0].baseColor)
        assertEquals(Vector4f(1f), rig.materials[1].baseColor, "a connected pad keeps the cube's colour")
        assertEquals(listOf("1"), rig.label.args)
    }

    @Test
    fun InputActions_CoopMoves_AreGamepadOnlyAndValid() {
        val set = FeatureShowcase.inputActions()
        listOf(x, y).forEach { id ->
            val action = set.action(id)!!
            assertTrue(action.defaults.isNotEmpty() && action.defaults.all { it is ActionBinding.GamepadAxis }, id)
        }
        val codeIds = UiNavigationActions.register(ActionMap()).definitions().mapTo(HashSet()) { it.id }
        assertEquals(emptyList(), ProjectActionSet.fromJson(set.toJson()).validate(codeIds).issues)
    }
}
