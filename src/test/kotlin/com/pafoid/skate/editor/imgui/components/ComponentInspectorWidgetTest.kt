package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.GameObjectRef
import com.pafoid.skate.engine.physics3d.LayerMask
import com.pafoid.skate.engine.ecs.components.Range
import com.pafoid.skate.engine.ecs.components.acceptsName
import com.pafoid.skate.engine.input.InputActionRef
import com.pafoid.skate.engine.net.PredictionModelRef
import com.pafoid.skate.game.player.SkateGameplay
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.modules.SerializersModuleCollector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import kotlin.reflect.KClass

/**
 * Widget pass: for every saved field the reflection-driven inspectors draw (generic `reflectedImgui`, runtime-UI
 * `uiImgui`, and the nested types `StructuredFields` opens), the widget it gets, the [Range] it honours and the picker
 * its reference annotation asks for. Dedicated inspectors draw by hand and are out of scope (the coverage guard checks
 * them textually).
 */
class ComponentInspectorWidgetTest {

    /** Which inspector draws the field: each honours a different set of annotations. */
    private enum class Context { GENERIC, UI, NESTED }

    private class Row(val owner: Class<*>, val field: Field, val context: Context) {
        val key = "${owner.simpleName}.${field.name}"
        val kind: FieldKind = FieldKind.ofField(field)
        val isFinal = Modifier.isFinal(field.modifiers)
        val readout = Readouts.isReadout(field)
        override fun toString() = "$key ($context)"
    }

    @OptIn(ExperimentalSerializationApi::class) // SerializersModule.dumpTo is the only way to list the registered components
    private fun registeredComponents(): List<Class<*>> {
        SkateGameplay.register() // the game's components join the module only once registered
        val classes = ArrayList<Class<*>>()
        Serializer().engineModule.dumpTo(object : SerializersModuleCollector {
            override fun <T : Any> contextual(kClass: KClass<T>, serializer: KSerializer<T>) {}
            override fun <T : Any> contextual(kClass: KClass<T>, provider: (typeArgumentsSerializers: List<KSerializer<*>>) -> KSerializer<*>) {}
            override fun <Base : Any, Sub : Base> polymorphic(baseClass: KClass<Base>, actualClass: KClass<Sub>, actualSerializer: KSerializer<Sub>) {
                if (baseClass == Component::class) classes.add(actualClass.java)
            }
            override fun <Base : Any> polymorphicDefaultSerializer(baseClass: KClass<Base>, defaultSerializerProvider: (value: Base) -> SerializationStrategy<Base>?) {}
            override fun <Base : Any> polymorphicDefaultDeserializer(baseClass: KClass<Base>, defaultDeserializerProvider: (className: String?) -> DeserializationStrategy<Base>?) {}
        })
        return classes.sortedBy { it.simpleName }
    }

    private val rows: List<Row> by lazy {
        val out = ArrayList<Row>()
        val nested = LinkedHashSet<Class<*>>()
        fun collectNested(kind: FieldKind) {
            when (kind) {
                is FieldKind.ListOf -> collectNested(FieldKind.of(kind.element))
                is FieldKind.MapOf -> collectNested(FieldKind.of(kind.value))
                is FieldKind.Nested -> if (nested.add(kind.type)) FieldKind.nestedFields(kind.type).forEach { collectNested(FieldKind.of(it.genericType)) }
                else -> {}
            }
        }
        for (c in registeredComponents()) {
            val context = when {
                c.name.startsWith("com.pafoid.skate.engine.ui.") -> Context.UI
                usesReflectedInspector(c) -> Context.GENERIC
                else -> continue
            }
            for (f in FieldKind.savedFields(c)) {
                if (FieldKind.isHidden(c, f)) continue
                out += Row(c, f, context)
                if (context == Context.GENERIC) collectNested(FieldKind.of(f.genericType))
            }
        }
        for (type in nested) FieldKind.nestedFields(type).forEach { out += Row(type, it, Context.NESTED) }
        out
    }

    private fun defaultOf(row: Row): Any? = runCatching {
        val instance = row.owner.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
        row.field.isAccessible = true
        row.field.get(instance)
    }.getOrNull()

    private fun isNumeric(kind: FieldKind) =
        kind == FieldKind.IntField || kind == FieldKind.LongField || kind == FieldKind.FloatField || kind == FieldKind.DoubleField

    /** Whether the inspector that draws [row] clamps it to its [Range] (the generic inspector passes no range to `Long`). */
    private fun honoursRange(row: Row): Boolean = when (row.context) {
        Context.GENERIC -> row.kind == FieldKind.IntField && !row.field.isAnnotationPresent(LayerMask::class.java) ||
            row.kind == FieldKind.FloatField || row.kind == FieldKind.DoubleField
        Context.UI -> row.kind == FieldKind.IntField || row.kind == FieldKind.FloatField
        Context.NESTED -> isNumeric(row.kind)
    }

    private val pickerAnnotations = listOf(AssetRef::class.java, GameObjectRef::class.java, InputActionRef::class.java, PredictionModelRef::class.java)

    private fun pickers(row: Row) = pickerAnnotations.filter { row.field.isAnnotationPresent(it) }

    /** The reference annotations the inspector that draws [row] turns into a picker. */
    private fun honouredPickers(row: Row): List<Class<out Annotation>> = when (row.context) {
        Context.GENERIC -> pickerAnnotations
        Context.UI, Context.NESTED -> listOf(GameObjectRef::class.java)
    }

    /** The last camelCase word of a field name, lower case (`maxDistance` → `distance`). */
    private fun lastWord(name: String) = name.split(Regex("(?=[A-Z])")).last().lowercase()

    /** Quantities that are usually never negative: the field needs an explicit lower bound (a signed offset states its own). */
    private val nonNegativeWords = setOf(
        "radius", "height", "width", "depth", "size", "mass", "distance", "duration", "length", "margin", "volume",
        "count", "threshold", "sensitivity", "friction", "restitution", "damping", "interval", "cooldown", "delay",
        "lifetime", "capacity", "speed",
    )

    /** Names of String fields that hold an asset path or another reference, so they need a picker. */
    private val referenceWords = setOf("path", "clip", "texture", "model", "mesh", "prefab", "sound", "sprite", "asset", "ref")

    /**
     * Known gaps, each routed to the owning domain (the value); the owner deletes its
     * lines with the fix. A stale line fails [InspectorWidgets_PendingGapsAreStillOpen]. Never add a line without an
     * owner's task: fix the field instead.
     */
    private val pendingGaps = mapOf(
        // PHY: physical quantities a drag can push below zero.
        "BoxCollider3D.margin" to "PHY", "RigidBody3D.mass" to "PHY", "RigidBody3D.friction" to "PHY",
        "RigidBody3D.linearDamping" to "PHY", "RigidBody3D.angularDamping" to "PHY",
        // GPL: character ground probe, first-person camera, interaction.
        "GroundStateComponent.probeStartHeight" to "GPL", "GroundStateComponent.groundedDistance" to "GPL",
        "GroundStateComponent.snapDistance" to "GPL", "GroundStateComponent.sampleRadius" to "GPL",
        "GroundStateComponent.stepHeight" to "GPL", "GroundStateComponent.stepProbeDistance" to "GPL",
        "GroundStateComponent.maxSnapSpeed" to "GPL", "FirstPersonCameraComponent.eyeHeight" to "GPL",
        "InteractableComponent.radius" to "GPL", "PickupComponent.count" to "GPL", "TrailWriterComponent.wheelHeight" to "GPL",
        // REN: environment.
        "DayNightCycleComponent.dayDuration" to "REN",
        // EDT: editor grid.
        "GridLines.centerMarkerDistance" to "EDT",
        // GUI: runtime-UI sizes, and asset paths the UI inspector shows as plain text (it honours only @GameObjectRef).
        "UIButtonComponent.fontSize" to "GUI", "UITextComponent.fontSize" to "GUI", "UICanvasComponent.referenceWidth" to "GUI",
        "UICanvasComponent.referenceHeight" to "GUI", "UIElementComponent.width" to "GUI", "UIElementComponent.height" to "GUI",
        "UIListComponent.itemHeight" to "GUI", "UIImageComponent.texturePath" to "GUI", "UITextComponent.fontPath" to "GUI",
    )

    private fun open(found: List<Pair<Row, String>>): List<String> =
        found.filter { (row, _) -> row.key !in pendingGaps }.map { (row, problem) -> "$row: $problem" }

    private fun nonNegativeGaps() = rows.filter { row ->
        isNumeric(row.kind) && !row.isFinal && !row.readout && lastWord(row.field.name) in nonNegativeWords &&
            (row.field.getAnnotation(Range::class.java)?.min ?: -Double.MAX_VALUE) == -Double.MAX_VALUE
    }.map { it to "needs @Range with a lower bound (min = 0, or the signed offset's own minimum)" }

    private fun unpickedReferenceGaps() = rows.filter { row ->
        row.kind == FieldKind.TextField && !row.isFinal && !row.readout && lastWord(row.field.name) in referenceWords && pickers(row).isEmpty()
    }.map { it to "a reference by name, but a plain text box (add @AssetRef / @GameObjectRef / @InputActionRef)" }

    @Test
    fun InspectorWidgets_EveryDrawnFieldHasAWidget() {
        assertTrue(rows.size > 100, "found ${rows.size} fields")
        val missing = rows.filter { it.kind is FieldKind.Unsupported }.map { "$it: ${(it.kind as FieldKind.Unsupported).reason}" }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun InspectorWidgets_RangesAreHonouredWellFormedAndHoldTheDefault() {
        val problems = ArrayList<String>()
        for (row in rows) {
            val range = row.field.getAnnotation(Range::class.java) ?: continue
            when {
                !isNumeric(row.kind) -> problems += "$row: @Range on a ${row.field.type.simpleName} field"
                row.isFinal || row.readout -> problems += "$row: @Range on a read-only field"
                !honoursRange(row) -> problems += "$row: @Range is ignored by the ${row.context} inspector"
            }
            if (range.min > range.max) problems += "$row: @Range min ${range.min} > max ${range.max}"
            if (range.step < 0.0) problems += "$row: @Range step ${range.step} < 0"
            val default = (defaultOf(row) as? Number)?.toDouble() ?: continue
            if (default < range.min || default > range.max) problems += "$row: default $default outside ${range.min}..${range.max}"
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun InspectorWidgets_NonNegativeQuantitiesHaveALowerBound() {
        assertEquals(emptyList<String>(), open(nonNegativeGaps()))
    }

    @Test
    fun InspectorWidgets_ReferenceAnnotationsGiveAPicker() {
        val problems = ArrayList<String>()
        for (row in rows) {
            val found = pickers(row)
            if (found.isEmpty()) continue
            if (row.kind != FieldKind.TextField) problems += "$row: ${found.map { it.simpleName }} on a ${row.field.type.simpleName} field"
            if (found.size > 1) problems += "$row: several picker annotations ${found.map { it.simpleName }}"
            found.filter { it !in honouredPickers(row) }.forEach { problems += "$row: @${it.simpleName} is ignored by the ${row.context} inspector" }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun InspectorWidgets_ReferenceNamedStringsHaveAPicker() {
        assertEquals(emptyList<String>(), open(unpickedReferenceGaps()))
    }

    @Test
    fun InspectorWidgets_PendingGapsAreStillOpen() {
        val found = (nonNegativeGaps() + unpickedReferenceGaps()).map { it.first.key }.toSet()
        assertEquals(emptyList<String>(), pendingGaps.keys.filter { it !in found }, "fixed: delete these lines from pendingGaps")
    }

    @Test
    fun InspectorWidgets_AssetRefDefaultsAreOfTheirKind() {
        val problems = ArrayList<String>()
        for (row in rows) {
            val ref = row.field.getAnnotation(AssetRef::class.java) ?: continue
            val default = defaultOf(row) as? String ?: continue
            if (default.isBlank()) continue
            if (!AssetRefs.accepts(ref.kind, default)) problems += "$row: default '$default' is not a ${ref.kind} asset"
            if (!ref.acceptsName(default)) problems += "$row: default '$default' does not end with '${ref.endsWith}'"
        }
        assertEquals(emptyList<String>(), problems)
    }
}
