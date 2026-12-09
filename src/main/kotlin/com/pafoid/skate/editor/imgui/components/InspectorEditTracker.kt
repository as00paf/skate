package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.ComponentValues
import com.pafoid.skate.editor.commands.objects.EditComponentFieldsCommand.Change
import com.pafoid.skate.editor.systems.CommandClock
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.CameraFocusComponent
import com.pafoid.skate.engine.ecs.components.FoliageComponent
import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.Transform
import java.lang.reflect.Field
import java.util.IdentityHashMap

/**
 * Undo for every inspector (EDT-10), free of ImGui so it can be tested.
 *
 * Many inspectors write widget values straight into the component so the viewport updates while a slider moves.
 * [track] snapshots the component's saved value fields around its inspector call and remembers, per field, the
 * value from before the gesture. [settle] turns each finished gesture (no widget active any more) into one edit,
 * which is published and run as an undoable command.
 *
 * - A command run during the call (string fields, drafts, materials, controllers) is already undoable. The call's
 *   changes are then taken as the new baseline, so nothing is recorded twice.
 * - [Transform] has its own gesture tracker (TransformEditTracker). Animator playback (time, play state) is preview
 *   state. Neither is tracked.
 */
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
            // `in`, not `?.before ?: old`: a gesture that started from null must keep null as its before value.
            val first = if (field in changes) changes.getValue(field).before else old
            changes[field] = Change(first, new)
        }
        return result
    }

    /** Ends the gestures once no widget is active; returns the edits that still change something. */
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
        /** Fields that are saved but are preview state, not edits. */
        val IGNORED: Map<Class<*>, Set<String>> = mapOf(
            Animator::class.java to setOf("currentTime", "previousTime", "isPlaying", "blendTime"),
        )

        /**
         * Components with a dedicated inspector that writes lists or nested objects straight into the component, so
         * their structured fields are snapshotted too (as the reflected inspector's are): the terrain's recipe,
         * layers, biomes and climate (REN-51); locomotion's animations map and preset loads (EDT-121); the vehicle's
         * wheel list (PHY-39), which viewport wheel handles write while dragged (its inspector's own edits are
         * commands, so they are not recorded twice); an IkSetup's chains (add, remove, reorder, presets; ANI-31); a camera focus's viewpoints (GPL-33).
         */
        val STRUCTURED: Set<Class<*>> = setOf(
            TerrainComponent::class.java,
            LocomotionComponent::class.java,
            VehicleComponent::class.java,
            IkSetup::class.java,
            CameraFocusComponent::class.java,
            // EDT-149: its inspector draws the tuning sections (spotCamera, push, ride...) through the generic rows,
            // which write nested objects in place
            SkateStateComponent::class.java,
            // EDT-158: the Foliage inspector adds, removes, moves and edits layers in place
            FoliageComponent::class.java,
            // EDT-163: the Ocean inspector adds, removes and drags waves and picks the material in place
            OceanComponent::class.java,
            // GPL-42: resistances, inventory slots and worn items are edited in place by their pickers
            HealthComponent::class.java,
            InventoryComponent::class.java,
            EquipmentComponent::class.java,
            // EDT-167: the Enemy AI inspector replaces its nested tuning (a profile) in place
            AiComponent::class.java,
        )

        /** The tracker the editor's inspectors use; settled by [InspectorDrafts.endFrame]. */
        val shared = InspectorEditTracker()
    }
}
