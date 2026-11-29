package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.FieldKind
import com.pafoid.skate.editor.imgui.components.usesReflectedInspector
import com.pafoid.skate.engine.assets.serialization.Serializer
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.modules.SerializersModuleCollector
import org.joml.Vector3f
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Field
import kotlin.reflect.KClass

/**
 * EDT-102: every color property of a registered component is edited with a color picker, never as raw numbers.
 * A color is a Vector3f / Vector4f saved field named `*color` or `*tint`.
 */
class ColorPickerGuardTest {

    @OptIn(ExperimentalSerializationApi::class) // SerializersModule.dumpTo is the only way to list the registered components
    private fun components(): List<Class<*>> {
        val classes = ArrayList<Class<*>>()
        Serializer().engineModule.dumpTo(object : SerializersModuleCollector {
            override fun <T : Any> contextual(kClass: KClass<T>, serializer: KSerializer<T>) {}
            override fun <T : Any> contextual(kClass: KClass<T>, provider: (typeArgumentsSerializers: List<KSerializer<*>>) -> KSerializer<*>) {}
            override fun <Base : Any, Sub : Base> polymorphic(baseClass: KClass<Base>, actualClass: KClass<Sub>, actualSerializer: KSerializer<Sub>) {
                classes.add(actualClass.java)
            }
            override fun <Base : Any> polymorphicDefaultSerializer(baseClass: KClass<Base>, defaultSerializerProvider: (value: Base) -> SerializationStrategy<Base>?) {}
            override fun <Base : Any> polymorphicDefaultDeserializer(baseClass: KClass<Base>, defaultDeserializerProvider: (className: String?) -> DeserializationStrategy<Base>?) {}
        })
        return classes
    }

    private fun isVector(f: Field) = f.type == Vector3f::class.java || f.type == Vector4f::class.java

    /** Every saved color-named vector field of [type] and of the objects nested in it, as `Owner.field` to the field. */
    private fun colorFields(type: Class<*>, seen: MutableSet<Class<*>>, out: MutableMap<String, Field>) {
        if (!seen.add(type)) return
        for (f in FieldKind.nestedFields(type)) {
            if (isVector(f) && FieldKind.isColorName(f.name)) out["${type.simpleName}.${f.name}"] = f
            val kind = FieldKind.of(f.genericType).let {
                when (it) {
                    is FieldKind.ListOf -> FieldKind.of(it.element)
                    is FieldKind.MapOf -> FieldKind.of(it.value)
                    else -> it
                }
            }
            if (kind is FieldKind.Nested) colorFields(kind.type, seen, out)
        }
    }

    @Test
    fun ColorPicker_EveryColorFieldOfEveryComponentIsAColorKind() {
        val found = LinkedHashMap<String, Field>()
        val seen = HashSet<Class<*>>()
        components().forEach { colorFields(it, seen, found) }
        assertTrue(found.size > 15, "found ${found.size} color fields")
        val raw = found.filterValues { FieldKind.ofField(it) !is FieldKind.ColorRgb && FieldKind.ofField(it) !is FieldKind.ColorRgba }
        assertEquals(emptyList<String>(), raw.keys.sorted())
    }

    @Test
    fun ColorPicker_ComponentsWithOwnInspectorDrawAPickerOrDelegate() {
        val dir = File("src/main/kotlin/com/pafoid/skate/editor/imgui/components")
        val problems = ArrayList<String>()
        for (c in components().filter { !usesReflectedInspector(it) && !it.name.startsWith("com.pafoid.skate.engine.ui.") }) {
            val colors = LinkedHashMap<String, Field>()
            colorFields(c, HashSet(), colors)
            if (colors.isEmpty()) continue
            val source = File(dir, "${c.simpleName}.kt").takeIf { it.exists() }?.readText().orEmpty()
            if (!Regex("colorEdit|colorPicker|reflectedImgui").containsMatchIn(source)) problems.add(c.simpleName)
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun ColorPicker_UiComponentInspectorDrawsEveryVector4AsAPicker() {
        val source = File("src/main/kotlin/com/pafoid/skate/editor/imgui/components/UiComponents.kt").readText()
        assertTrue(Regex("value is Vector4f -> row \\{[^}]*colorEdit4").containsMatchIn(source))
    }
}
