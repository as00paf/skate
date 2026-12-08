package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.commands.objects.AddComponentCommand
import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand
import com.pafoid.skate.editor.ui.windows.scene.AddableComponents
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.SceneComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.game.player.SkateGameplay
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Field

/** EDT-110: copy a component, paste its values onto the same type or as a new component, each one undo step. */
class ComponentClipboardTest {
    init {
        SkateGameplay.register()
    }

    private val serializer = Serializer()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }

    private fun clipboard() = ComponentClipboard({ serializer.json })

    /** Changes every plain value field of [c] (numbers, flags, text, enums, vectors) to something other than its default. */
    private fun edit(c: Component): List<Field> =
        ComponentValues.fields(c.javaClass).filter { it.name != "name" }.mapNotNull { f ->
            val next: Any = when (val v = f.get(c)) {
                is Boolean -> !v
                is Float -> v + 1.5f
                is Double -> v + 1.5
                is Int -> v + 1
                is Long -> v + 1L
                is String -> "$v pasted"
                is Enum<*> -> v.javaClass.enumConstants.let { it[(v.ordinal + 1) % it.size] }
                is Vector3f -> Vector3f(v).add(1f, 2f, 3f)
                else -> return@mapNotNull null
            }
            runCatching { ComponentValues.write(c, f, next) }.getOrNull() ?: return@mapNotNull null
            f
        }

    private fun values(c: Component, fields: List<Field>) = fields.associate { it.name to ComponentValues.capture(c, it) }

    @Test
    fun everyComponentType_CopiesAndPastesItsValues_WithUndo() {
        val failures = mutableListOf<String>()
        for (entry in AddableComponents.all()) {
            val name = entry.type.java.simpleName
            val source = entry.create()
            val edited = edit(source)
            val clipboard = clipboard()
            if (!clipboard.copy(source)) { failures += "$name: copy"; continue }

            val target = entry.create().also { it.name = "Kept" }
            val before = values(target, edited)
            val changes = clipboard.valueChanges(target)
            if (changes == null) { failures += "$name: paste values"; continue }
            val command = EditComponentFieldsCommand(target, changes)
            command.execute()
            if (values(target, edited) != values(source, edited)) failures += "$name: pasted ${values(target, edited)} != ${values(source, edited)}"
            if (target.name != "Kept") failures += "$name: the name changed"
            command.undo()
            if (values(target, edited) != before) failures += "$name: undo"
            command.execute()
            if (values(target, edited) != values(source, edited)) failures += "$name: redo"
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun everyComponentType_PastesAsANewComponent_WithUndo() {
        val failures = mutableListOf<String>()
        for (entry in AddableComponents.all()) {
            val name = entry.type.java.simpleName
            val source = entry.create()
            val edited = edit(source)
            val clipboard = clipboard().also { it.copy(source) }
            val holder = if (source is SceneComponent) Scene("s") else GameObject("o")
            if (!clipboard.canPasteAsNew(holder)) { failures += "$name: cannot paste as new"; continue }

            val pasted = clipboard.instance()
            if (pasted == null || pasted::class != entry.type) { failures += "$name: instance $pasted"; continue }
            val command = AddComponentCommand(holder, { pasted }, logger)
            val added = runCatching { command.execute() }
            if (added.isFailure) { failures += "$name: add ${added.exceptionOrNull()}"; continue }
            val onHolder = holder.components.firstOrNull { it::class == entry.type }
            if (onHolder !== pasted) failures += "$name: not added"
            else if (values(onHolder, edited) != values(source, edited)) failures += "$name: values"
            if (clipboard.canPasteAsNew(holder)) failures += "$name: offered twice"
            command.undo()
            if (holder.components.any { it::class == entry.type }) failures += "$name: undo"
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun aCopy_IsTheValuesAtCopyTime_AndEachPasteIsAFreshComponent() {
        val box = BoxCollider3D()
        val clipboard = clipboard()
        assertTrue(clipboard.copy(box))
        val copiedSize = Vector3f(ComponentValues.capture(box, sizeField()) as Vector3f)
        ComponentValues.write(box, sizeField(), Vector3f(9f, 9f, 9f))

        val first = clipboard.instance()!!
        val second = clipboard.instance()!!
        assertNotSame(first, second)
        assertEquals(copiedSize, sizeField().get(first), "later edits of the original are not pasted")
        assertNull(first.gameObject, "not left on the holder it was loaded on")
    }

    @Test
    fun pasteValues_OnlyOntoTheSameType_AndAsNewOnlyWhereItFits() {
        val clipboard = clipboard()
        assertFalse(clipboard.canPasteValues(Transform()), "nothing copied")
        assertFalse(clipboard.canPasteAsNew(GameObject("o")))
        clipboard.copy(BoxCollider3D())
        assertTrue(clipboard.canPasteValues(BoxCollider3D()))
        assertFalse(clipboard.canPasteValues(Transform()))
        assertNull(clipboard.valueChanges(Transform()))
        assertFalse(clipboard.canPasteAsNew(Scene("s")), "an object component does not go on the scene")
        val withBox = GameObject("o").also { it.components.add(BoxCollider3D()) }
        assertFalse(clipboard.canPasteAsNew(withBox), "it has one already: paste values instead")
    }

    @Test
    fun pastingAList_AndUndo_RestoresTheOriginalItems() {
        val source = AddableComponents.all().map { it.create() }.firstNotNullOfOrNull { c ->
            ComponentValues.fields(c.javaClass).firstOrNull { (it.get(c) as? MutableList<*>)?.isNotEmpty() == true && !ComponentValues.isValue(it.get(c)) }?.let { c to it }
        }
        assertNotNull(source, "a component with a list of objects")
        val (component, field) = source!!
        val target = component.javaClass.getDeclaredConstructor().let { runCatching { it.newInstance() }.getOrNull() }
            ?: AddableComponents.all().single { it.type == component::class }.create()
        ComponentValues.write(component, field, (field.get(component) as List<*>).drop(1))
        val clipboard = clipboard().also { it.copy(component) }
        val original = ArrayList(field.get(target) as List<*>)

        val command = EditComponentFieldsCommand(target, clipboard.valueChanges(target)!!)
        command.execute()
        assertEquals(original.size - 1, (field.get(target) as List<*>).size)
        command.undo()
        assertEquals(original, field.get(target))
    }

    private fun sizeField(): Field = ComponentValues.fields(BoxCollider3D::class.java).first { it.get(BoxCollider3D()) is Vector3f }
}
