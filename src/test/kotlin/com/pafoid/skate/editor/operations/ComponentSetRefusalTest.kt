package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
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

    init {
        scene.addChild(GameObject("Box").addComponent(Transform()).addComponent(body).addComponent(collider))
        scene.addChild(GameObject("Walker").addComponent(Transform()).addComponent(character))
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
}
