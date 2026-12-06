package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** ECS-31: the parent [Transform] cached by [TransformSystem.parentTransformOf] never goes stale. */
class TransformSystemParentCacheTest {

    private val system = TransformSystem()

    private fun objectAt(name: String, x: Float): GameObject =
        GameObject(name).also { it.addComponent(Transform(translation = Vector3f(x, 0f, 0f))) }

    private val GameObject.transform: Transform get() = requireNotNull(getComponent<Transform>())

    private fun worldX(go: GameObject): Float = go.transform.worldMatrix.getTranslation(Vector3f()).x

    private fun update(vararg objects: GameObject) = objects.forEach { system.updateTransform(it.transform) }

    @Test
    fun `world matrix composes with the cached parent and the cache is reused`() {
        val parent = objectAt("parent", 10f)
        val child = objectAt("child", 1f).also(parent::addChild)

        update(parent, child)
        update(parent, child)

        assertSame(parent.transform, system.parentTransformOf(child.transform))
        assertSame(parent.transform, child.transform.cachedParentTransform)
        assertEquals(11f, worldX(child), 1e-5f)
        assertEquals(Matrix4f(parent.transform.worldMatrix).mul(child.transform.localMatrix), child.transform.worldMatrix)
    }

    @Test
    fun `reparenting invalidates the cache`() {
        val first = objectAt("first", 10f)
        val second = objectAt("second", 100f)
        val child = objectAt("child", 1f).also(first::addChild)
        update(first, second, child)

        second.addChild(child)
        update(child)

        assertSame(second.transform, system.parentTransformOf(child.transform))
        assertEquals(101f, worldX(child), 1e-5f)
    }

    @Test
    fun `removing the parent Transform invalidates the cache`() {
        val parent = objectAt("parent", 10f)
        val child = objectAt("child", 1f).also(parent::addChild)
        update(parent, child)

        parent.removeComponent<Transform>()
        system.updateTransform(child.transform)

        assertNull(system.parentTransformOf(child.transform))
        assertEquals(1f, worldX(child), 1e-5f)
    }

    @Test
    fun `detaching the child invalidates the cache`() {
        val parent = objectAt("parent", 10f)
        val child = objectAt("child", 1f).also(parent::addChild)
        update(parent, child)

        parent.removeChild(child)
        update(child)

        assertNull(system.parentTransformOf(child.transform))
        assertEquals(1f, worldX(child), 1e-5f)
    }

    @Test
    fun `replacing the parent Transform without an ECS change notification invalidates the cache`() {
        val parent = objectAt("parent", 10f)
        val child = objectAt("child", 1f).also(parent::addChild)
        update(parent, child)

        // Direct list edits (as PrefabService does on refresh) skip EcsChanges.touch().
        val replacement = Transform(translation = Vector3f(50f, 0f, 0f)).also { it.init(parent) }
        parent.components.removeAll { it is Transform }
        parent.components.add(replacement)
        update(parent, child)

        assertSame(replacement, system.parentTransformOf(child.transform))
        assertEquals(51f, worldX(child), 1e-5f)
    }

    @Test
    fun `adding a Transform to a parent that had none is picked up`() {
        val parent = GameObject("parent")
        val child = objectAt("child", 1f).also(parent::addChild)
        update(child)
        assertEquals(1f, worldX(child), 1e-5f)

        parent.addComponent(Transform(translation = Vector3f(10f, 0f, 0f)))
        update(parent, child)

        assertSame(parent.transform, system.parentTransformOf(child.transform))
        assertEquals(11f, worldX(child), 1e-5f)
    }
}
