package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.systems.CommandClock
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import java.lang.reflect.Field
import java.util.IdentityHashMap

class InspectorEditTracker(private val clock: () -> Long = { CommandClock.value }) {

    data class Edit(val component: Component, val changes: Map<Field, Change>)

    private val pending = IdentityHashMap<Component, MutableMap<Field, Change>>()

    fun <T> track(component: Component, inspector: () -> T): T {
        if (component is Transform) return inspector()
        val ignored = IGNORED[component.javaClass].orEmpty()
        val structured = usesReflectedInspector(component.javaClass) || component.javaClass in STRUCTURED
        val before = ComponentValues.snapshot(component, ignored, structured)
        val tick = clock()
        val result = inspector()
        if (clock() != tick) return result
        val after = ComponentValues.snapshot(component, ignored, structured)
        for ((field, old) in before) {
            val new = after[field]
            if (old == new) continue
            val changes = pending.getOrPut(component) { LinkedHashMap() }
            val first = if (field in changes) changes.getValue(field).before else old
            changes[field] = Change(first, new)
        }
        return result
    }

    fun settle(anyItemActive: Boolean): List<Edit> {
        if (anyItemActive || pending.isEmpty()) return emptyList()
        val edits = pending.mapNotNull { (component, changes) ->
            val real = changes.filterValues { it.before != it.after }
            if (real.isEmpty()) null else Edit(component, real)
        }
        pending.clear()
        return edits
    }

    companion object {
        val IGNORED: Map<Class<*>, Set<String>> = mapOf(
            Animator::class.java to setOf("currentTime", "previousTime", "isPlaying", "blendTime"),
        )

        val STRUCTURED: Set<Class<*>> = setOf(
            TerrainComponent::class.java,
            LocomotionComponent::class.java,
            VehicleComponent::class.java,
            IkSetup::class.java,
            CameraFocusComponent::class.java,
            SkateStateComponent::class.java,
            FoliageComponent::class.java,
            OceanComponent::class.java,
            HealthComponent::class.java,
            InventoryComponent::class.java,
            EquipmentComponent::class.java,
            AiComponent::class.java,
            ClothComponent::class.java,
        )

        val shared = InspectorEditTracker()
    }
}
