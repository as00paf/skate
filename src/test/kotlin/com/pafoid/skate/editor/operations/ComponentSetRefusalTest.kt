package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.terrain.TerrainStep
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ComponentSetRefusalTest {
    private val dir = createTempDirectory("skate-set-refusal").toFile()
    private val session = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Refusal", dir, settings, prefabs).getOrThrow()
        headlessEditorSession(File(project.projectPath).parentFile)
    }
    private val scene = session.scenes.first()
    private val collider = BoxCollider3D()
    private val body = RigidBody3D()
    private val character = CharacterBody3D()
    private val vehicle = VehicleComponent()
    private val terrain = TerrainComponent()

    init {
        scene.addChild(GameObject("Box").addComponent(Transform()).addComponent(body).addComponent(collider))
        scene.addChild(GameObject("Walker").addComponent(Transform()).addComponent(character))
        scene.addChild(GameObject("Car").addComponent(Transform()).addComponent(vehicle))
        scene.addChild(GameObject("Ground").addComponent(Transform()).addComponent(terrain))
    }

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun set(entity: String, component: String, fields: String): OpResult = ComponentOps.set.invoke(
        session,
        JsonObject(
            mapOf(
                "scene" to JsonPrimitive(scene.name),
                "entity" to JsonPrimitive(entity),
                "component" to JsonPrimitive(component),
                "fields" to Json.parseToJsonElement(fields),
            ),
        ),
    )

    private fun setSteps(steps: String): OpResult =
        set("Ground", "TerrainComponent", """{"recipe": {"steps": [$steps]}}""")

    private fun assertRefused(message: String, result: OpResult) =
        assertEquals(message, (result as? OpResult.Failed)?.message, "$result")

    private fun assertSet(result: OpResult) = assertTrue(result is OpResult.Ok, "$result")

    @Test
    fun Set_RefusesWhatTheFieldsRefuse_AndChangesNothing() {
        assertRefused(
            "'margin' of BoxCollider3D cannot be 0.0: it must be from 0.001 to 1",
            set("Box", "BoxCollider3D", """{"offset": {"x": 1, "y": 0, "z": 0}, "margin": 0}"""),
        )
        assertRefused(
            "'halfExtents' of BoxCollider3D cannot be (1.0, -1.0, 1.0): it must be 0.001 or more",
            set("Box", "BoxCollider3D", """{"halfExtents": {"x": 1, "y": -1, "z": 1}}"""),
        )
        val oneLayer = "it must be exactly one layer (1, 2, 4, 8, ...)"
        assertRefused(
            "'collisionLayer' of RigidBody3D cannot be 3 (2 layers): $oneLayer",
            set("Box", "RigidBody3D", """{"collisionLayer": 3}"""),
        )
        assertRefused(
            "'collisionLayer' of CharacterBody3D cannot be 0 (0 layers): $oneLayer",
            set("Walker", "CharacterBody3D", """{"collisionLayer": 0}"""),
        )
        assertRefused(
            "'collisionLayer' of CharacterBody3D cannot be 3 (2 layers): $oneLayer",
            set("Walker", "CharacterBody3D", """{"collisionLayer": 3}"""),
        )
        assertEquals(BoxCollider3D(), collider)
        assertEquals(1, body.collisionLayer)
        assertEquals(1, character.collisionLayer)
    }

    @Test
    fun Set_RepairsBadValues_OneFieldAtATime() {
        collider.margin = 0f
        collider.halfExtents.set(-1f, 1f, 1f)
        body.collisionLayer = 3
        character.collisionLayer = 0

        assertSet(set("Box", "BoxCollider3D", """{"margin": 0.001}"""))
        assertSet(set("Box", "BoxCollider3D", """{"halfExtents": {"x": 0.5, "y": 1, "z": 1}}"""))
        assertSet(set("Box", "RigidBody3D", """{"collisionLayer": 2, "collisionMask": 3}"""))
        assertSet(set("Walker", "CharacterBody3D", """{"collisionLayer": -2147483648}"""))

        assertEquals(0.001f, collider.margin)
        assertEquals(Vector3f(0.5f, 1f, 1f), collider.halfExtents)
        assertEquals(2, body.collisionLayer)
        assertEquals(3, body.collisionMask)
        assertEquals(Int.MIN_VALUE, character.collisionLayer)
    }

    @Test
    fun Set_ChecksEveryWheelOfAList_AndNamesThePath() {
        assertRefused(
            "'wheels[1].radius' of VehicleComponent cannot be 0.0: it must be from 0.05 to 3",
            set("Car", "VehicleComponent", """{"wheels": [{"radius": 0.4}, {"radius": 0}]}"""),
        )
        assertRefused(
            "'wheels[0].lateralFriction[1].x' of VehicleComponent cannot be 120.0: it must be from 0 to 90",
            set("Car", "VehicleComponent", """{"wheels": [{"lateralFriction": [{"x": 0}, {"x": 120}]}]}"""),
        )
        assertEquals(VehicleComponent(), vehicle)

        assertSet(set("Car", "VehicleComponent", """{"wheels": [{"radius": 0.4}, {"radius": 0.5}]}"""))
        assertEquals(listOf(0.4f, 0.5f), vehicle.wheels.map { it.radius })
    }

    @Test
    fun Set_ChecksTheStepsOfATerrainRecipe() {
        val before = terrain.recipe
        assertRefused(
            "'recipe.steps[1].settings.octaves' of TerrainComponent cannot be 0: it must be from 1 to 12",
            setSteps("""{"type": "clamp"}, {"type": "noise", "settings": {"octaves": 0}}"""),
        )
        assertEquals(before, terrain.recipe)

        assertSet(setSteps("""{"type": "noise", "amplitude": 0.5}"""))
        assertEquals(listOf<TerrainStep>(TerrainStep.Noise(amplitude = 0.5f)), terrain.recipe.steps)
    }

    @Test
    fun Set_MaterialOfALinkedEntity_IsRefused_AndSavedOnceUnlinked() {
        val path = "Assets/Materials/Shared.skmat"
        val wall = GameObject("Wall").addComponent(Transform()).addComponent(RenderComponent(material = Material()))
        scene.addChild(wall)
        run(MaterialOps.save, "Wall", "path" to path)

        val metal = """"material": {"metallicFactor": 0.7}"""
        val refusal = "'material' of 'Wall' is not saved while it is linked to $path: run material.edit to change " +
            "that file for every entity linked to it, or material.assign with kind unlink first to change this " +
            "entity alone"

        assertRefused(refusal, set("Wall", "RenderComponent", """{$metal, "castShadow": false}"""))
        val render = wall.requireComponent<RenderComponent>()
        assertEquals(listOf(0f, true), listOf(render.material?.metallicFactor, render.castShadow))
        assertSet(set("Wall", "RenderComponent", """{"material": null, "castShadow": false}"""))
        assertNotNull(render.material, "entity.get shows null for a linked material")

        assertSet(set("Wall", "RenderComponent", """{$metal, "materialPath": null}"""))
        assertRefused(refusal, set("Wall", "RenderComponent", """{$metal, "materialPath": "$path"}"""))
        assertEquals(0.7f, reloaded("Wall").material?.metallicFactor)
    }

    private fun run(op: Operation<*>, entity: String, vararg more: Pair<String, String>) {
        val target = mapOf("scene" to scene.name, "entity" to entity) + more
        assertSet(op.invoke(session, JsonObject(target.mapValues { JsonPrimitive(it.value) })))
    }

    private fun reloaded(entity: String): RenderComponent {
        val target = JsonObject(mapOf("scene" to JsonPrimitive(scene.name)))
        assertSet(SaveOps.saveScene.invoke(session, target))
        assertSet(SaveOps.reloadScene.invoke(session, target))
        return session.entity(session.scene(scene.name), entity).requireComponent()
    }
}
