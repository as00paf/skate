package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.fracture.FractureAssets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.WorldPose
import com.pafoid.skate.engine.physics3d.destruction.BreakPreview
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.editor.imgui.components.DestructibleInspectorModel.FractureStatus
import imgui.ImGui
import org.joml.Vector3f

/** Pure parts of the Destructible inspector (PHY-29 §11, slice 29f): what the fracture field resolves to, the preview clock. */
object DestructibleInspectorModel {
    private const val KEY = "component.DestructibleComponent"

    /** What a SHATTER prop's pieces come from, as the inspector reports it. */
    sealed interface FractureStatus {
        /** Not a SHATTER prop: no fracture needed. */
        data object NotShatter : FractureStatus

        /** Cut at runtime (`RUNTIME`, or `AUTO` with no asset); runtime fracture is slice 29o, so it is removed for now. */
        data object Runtime : FractureStatus

        /** The asset can't be read; [reason] says why. */
        data class Missing(val reason: String) : FractureStatus

        data class Ready(val data: FractureData) : FractureStatus {
            val pieces get() = data.pieces.size
            val anchored get() = data.pieces.count { it.anchored }
            val persistent get() = data.pieces.count { it.persistent }
        }
    }

    fun status(c: DestructibleComponent, load: (String) -> FractureData?, failure: (String) -> String? = { null }): FractureStatus = when {
        c.mode != DestructionMode.SHATTER -> FractureStatus.NotShatter
        c.fractureSource == FractureSource.RUNTIME || c.fracture.isBlank() -> FractureStatus.Runtime
        else -> load(c.fracture)?.takeIf { it.pieces.isNotEmpty() }?.let { FractureStatus.Ready(it) }
            ?: FractureStatus.Missing(failure(c.fracture) ?: c.fracture)
    }

    /**
     * The "Break now" button's preview clock: runs while the button of one component is held, starts over on the next
     * press, and stops on release (so the preview, which changed nothing, simply goes away).
     */
    class PreviewClock {
        private var holder: DestructibleComponent? = null
        private var since = 0.0

        /** Preview time for [component] this frame, or null when its button isn't held. */
        fun update(component: DestructibleComponent, held: Boolean, now: Double): Float? {
            if (!held) {
                if (holder === component) holder = null
                return null
            }
            if (holder !== component) {
                holder = component
                since = now
            }
            return BreakPreview.loopTime((now - since).toFloat())
        }
    }

    /** The preview of [go] shattering into [data] (its world pose, its scene's gravity). */
    fun preview(go: GameObject, c: DestructibleComponent, data: FractureData): BreakPreview {
        val pose = WorldPose.of(go)
        val gravity = sceneOf(go)?.getComponent<ScenePhysicsComponent>()?.gravity ?: Vector3f(0f, -9.81f, 0f)
        return BreakPreview(data, pose.position, pose.rotation, pose.scale, c.breakImpulse, Vector3f(gravity))
    }

    fun sceneOf(go: GameObject): Scene? = generateSequence(go.parent) { it.parent }.filterIsInstance<Scene>().firstOrNull()

    internal fun key(suffix: String) = "$KEY.$suffix"

    val PIECE = Vector3f(1f, 0.55f, 0.1f)
    val ANCHORED = Vector3f(0.6f, 0.6f, 0.6f)
    val PERSISTENT = Vector3f(0.2f, 0.8f, 1f)
}

private val previewClock = DestructibleInspectorModel.PreviewClock()

/**
 * DestructibleComponent inspector (PHY-29 §11, slice 29f): the saved fields (the fracture picker offers `.skfracture`
 * files only), then the shatter section: what the pieces come from, "Break now", and the live debris count.
 * In edit mode "Break now" is held to preview the break as wireframes in the viewport, pieces flying apart from the
 * prop's centre; nothing in the scene changes. In play mode a click breaks the prop for real (when the destruction
 * system runs). Field edits are undoable through the inspector's edit tracker.
 */
fun DestructibleComponent.imgui(engine: Engine) {
    val strings = engine.stringManager
    val model = DestructibleInspectorModel
    ImGui.pushID(System.identityHashCode(this))
    reflectedImgui(engine)

    sectionHeader(strings.getString(model.key("shatter")))
    Tooltips.showIfPresent(strings, model.key("shatter") + Tooltips.SUFFIX)
    val status = model.status(this, FractureAssets::get, FractureAssets::failure)
    wrappedHint(
        when (status) {
            FractureStatus.NotShatter -> strings.getString(model.key("status.notShatter"))
            FractureStatus.Runtime -> strings.getString(model.key("status.runtime"))
            is FractureStatus.Missing -> strings.getString(model.key("status.missing"), status.reason)
            is FractureStatus.Ready -> strings.getString(model.key("status.ready"), status.pieces, status.anchored, status.persistent)
        },
    )

    gameObject?.let { go -> breakControls(engine, go, status) }

    val debris = engine.systemManager.getSystem<DebrisSystem>()
    inspectorRow(strings, "destructible.debris", model.key("debris")) {
        // EDT-157: wraps, so "no debris system running" fits a narrow dock
        ImGui.pushTextWrapPos(0f)
        ImGui.textDisabled(debris?.let { "${it.activeCount} / ${it.maxActiveDebris}" } ?: strings.getString(model.key("debris.none")))
        ImGui.popTextWrapPos()
    }
    ImGui.popID()
}

/** "Break now" in play mode (a real break), "Preview Break" held in edit mode (wireframes only). */
private fun DestructibleComponent.breakControls(engine: Engine, go: GameObject, status: FractureStatus) {
    val strings = engine.stringManager
    val model = DestructibleInspectorModel
    if (model.sceneOf(go)?.isRunning == true) {
        val destruction = engine.systemManager.getSystem<DestructionSystem>()
        ImGui.beginDisabled(destruction == null || broken)
        if (strings.tipped(MImGui.fitButton(strings.label(model.key("breakNow"))), model.key("breakNow"))) {
            destruction?.breakNow(go, WorldPose.of(go).position)
        }
        ImGui.endDisabled()
        if (destruction == null) wrappedHint(strings.getString(model.key("breakNow.noSystem")))
        return
    }
    val ready = status as? FractureStatus.Ready
    ImGui.beginDisabled(ready == null)
    strings.tipped(MImGui.fitButton(strings.label(model.key("preview"))), model.key("preview"))
    val held = ImGui.isItemActive()
    ImGui.endDisabled()
    val t = previewClock.update(this, held && ready != null, ImGui.getTime())
    if (t != null && ready != null) drawPreview(engine, model.preview(go, this, ready.data), t)
    if (ready == null) wrappedHint(strings.getString(model.key("preview.unavailable")))
}

private fun drawPreview(engine: Engine, preview: BreakPreview, t: Float) {
    val debug = engine.renderer.renderResources.renderers.debug
    val pieces = preview.fracture.pieces
    preview.forEachSegment(t) { from, to, index ->
        val color = when {
            pieces[index].anchored -> DestructibleInspectorModel.ANCHORED
            pieces[index].persistent -> DestructibleInspectorModel.PERSISTENT
            else -> DestructibleInspectorModel.PIECE
        }
        debug.addLine3D(Vector3f(from), Vector3f(to), color)
    }
}
