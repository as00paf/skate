package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.engine.ecs.components.Component
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import org.joml.Vector2f
import org.joml.Vector3f
import org.joml.Vector4f
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.lang.Boolean as JBoolean
import java.lang.Double as JDouble
import java.lang.Float as JFloat
import java.lang.Integer as JInteger
import java.lang.Long as JLong

sealed interface FieldKind {
    object IntField : FieldKind
    object LongField : FieldKind
    object FloatField : FieldKind
    object DoubleField : FieldKind
    object BoolField : FieldKind
    object TextField : FieldKind
    object Vec2Field : FieldKind
    object Vec3Field : FieldKind
    object Vec4Field : FieldKind

    object ColorRgb : FieldKind
    object ColorRgba : FieldKind
    data class EnumValue(val type: Class<*>) : FieldKind
    data class ListOf(val element: Type) : FieldKind
    data class MapOf(val value: Type) : FieldKind

    data class Nested(val type: Class<*>) : FieldKind

    object JsonValue : FieldKind

    data class ArrayOf(val element: Class<*>) : FieldKind

    data class Unsupported(val reason: String) : FieldKind

    companion object {
        val NOT_EDITABLE: Map<String, String> = emptyMap()

        fun isColorName(name: String): Boolean = name.endsWith("color", ignoreCase = true) || name.endsWith("tint", ignoreCase = true)

        fun ofField(field: Field): FieldKind {
            val kind = of(field.genericType)
            if (!isColorName(field.name)) return kind
            return when (kind) {
                Vec3Field -> ColorRgb
                Vec4Field -> ColorRgba
                else -> kind
            }
        }

        fun isHidden(owner: Class<*>, field: Field): Boolean = "${owner.simpleName}.${field.name}" in NOT_EDITABLE

        fun savedFields(type: Class<*>): List<Field> = ComponentValues.fields(type)
            .filter { it.declaringClass != Component::class.java }

        fun of(type: Type): FieldKind {
            val raw = rawClass(type) ?: return Unsupported("unresolved type $type")
            return when {
                raw == Int::class.javaPrimitiveType || raw == JInteger::class.java -> IntField
                raw == Long::class.javaPrimitiveType || raw == JLong::class.java -> LongField
                raw == Float::class.javaPrimitiveType || raw == JFloat::class.java -> FloatField
                raw == Double::class.javaPrimitiveType || raw == JDouble::class.java -> DoubleField
                raw == Boolean::class.javaPrimitiveType || raw == JBoolean::class.java -> BoolField
                raw == String::class.java -> TextField
                raw == Vector2f::class.java -> Vec2Field
                raw == Vector3f::class.java -> Vec3Field
                raw == Vector4f::class.java -> Vec4Field
                JsonElement::class.java.isAssignableFrom(raw) -> JsonValue
                raw.isArray -> ArrayOf(raw.componentType)
                raw.isEnum -> EnumValue(raw)
                List::class.java.isAssignableFrom(raw) -> ListOf(typeArgument(type, 0))
                Map::class.java.isAssignableFrom(raw) -> {
                    if (rawClass(typeArgument(type, 0)) != String::class.java) Unsupported("map keys must be String")
                    else MapOf(typeArgument(type, 1))
                }
                raw.isAnnotationPresent(Serializable::class.java) && !raw.isInterface && !Modifier.isAbstract(raw.modifiers) -> Nested(raw)
                else -> Unsupported("no widget for ${raw.simpleName}")
            }
        }

        fun rawClass(type: Type): Class<*>? = when (type) {
            is Class<*> -> type
            is ParameterizedType -> type.rawType as? Class<*>
            is WildcardType -> type.upperBounds.firstOrNull()?.let(::rawClass)
            else -> null
        }

        fun typeArgument(type: Type, index: Int): Type {
            val argument = (type as? ParameterizedType)?.actualTypeArguments?.getOrNull(index) ?: return Any::class.java
            return if (argument is WildcardType) argument.upperBounds.firstOrNull() ?: Any::class.java else argument
        }

        fun nestedFields(type: Class<*>): List<Field> = ComponentValues.fields(type)
    }
}

internal fun FieldKind.asColor(): FieldKind = when (this) {
    FieldKind.Vec3Field -> FieldKind.ColorRgb
    FieldKind.Vec4Field -> FieldKind.ColorRgba
    else -> this
}
