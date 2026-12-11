package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.gizmos.ColliderGizmo
import com.pafoid.skate.editor.gizmos.WheelGizmo
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.gizmos.EditorVisuals
import com.pafoid.skate.editor.gizmos.GizmoMath
import com.pafoid.skate.editor.gizmos.IkTargetGizmo
import com.pafoid.skate.editor.gizmos.MeasureTool
import com.pafoid.skate.editor.gizmos.SceneVisualsGizmo
import com.pafoid.skate.editor.gizmos.RotationGizmo
import com.pafoid.skate.editor.gizmos.ScaleGizmo
import com.pafoid.skate.editor.gizmos.SelectionGizmo
import com.pafoid.skate.editor.gizmos.TranslateGizmo
import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.gizmos.GizmoTool.MEASURE_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.NONE
import com.pafoid.skate.editor.gizmos.GizmoTool.ROTATION_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.SCALE_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.SELECTION_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.TRANSLATE_GIZMO
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.editor.gizmos.TerrainBrushTool
import com.pafoid.skate.editor.gizmos.UiRectGizmo
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.terrain.TrailOverlay
import com.pafoid.skate.editor.navigation.NavigationOverlay
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class GizmoSystem(
    private val engine: Engine,
    private val settingsManager: EditorSettingsManager,
    private val undoRedoManager: UndoRedoManager,
    private val editorCamera: EditorCamera,
    private val inputState: EditorInputState,
) {
    var usingGizmo = NONE

    /** UI authoring gizmo; while it claims the mouse the 3D gizmos stay idle. */
    var uiGizmo: UiRectGizmo? = null

    var localSpace = false
    /** The toolbar's Snap toggle; the steps come from Editor Settings › Scene view (EDT-57), read live. */
    var snapEnabled = false
        private set

    /** Translation snap step in world units; 0 while snapping is off. */
    val translateSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.translate else 0f
    val rotateSnapDegrees: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.rotateDegrees else 0f
    val scaleSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.scale else 0f
    /** UI rect gizmo snap step in canvas units; 0 while snapping is off (EDT-75). */
    val uiSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.ui else 0f

    fun toggleSnap() {
        snapEnabled = !snapEnabled
    }

    fun toggleSpace() {
        localSpace = !localSpace
    }

    /**
     * Objects the gizmos act on: the whole selection (EDT-74), without objects whose ancestor is also selected, which
     * already move with it. The gizmo sits at their centre.
     */
    private fun selection(scene: Scene) = SelectionLogic.roots(scene.selectedGameObjects)

    // Gizmos are owned directly by this system, not registered as separate systems
    private val debugRenderer by lazy { engine.renderer.renderResources.renderers.debug }
    private val translateGizmo by lazy { TranslateGizmo(engine, undoRedoManager, debugRenderer) }
    private val rotationGizmo by lazy { RotationGizmo(engine, undoRedoManager, debugRenderer) }
    private val scaleGizmo by lazy { ScaleGizmo(engine, undoRedoManager, debugRenderer) }
    private val selectionGizmo by lazy { SelectionGizmo(undoRedoManager, engine) }
    val sceneVisuals by lazy { SceneVisualsGizmo(debugRenderer) }

    /** IK target spheres and tripods, pickable; a selected target highlights the chains it drives (ANI-31). */
    val ikTargetGizmo by lazy { IkTargetGizmo(debugRenderer) }

    /** Wireframes and size/offset handles of the selection's colliders (PHY-31); a handle drag wins over the tools. */
    val colliderGizmo by lazy { ColliderGizmo(engine.inputProvider, undoRedoManager, debugRenderer) }

    /** Wheels of the selected vehicle with a handle per mount offset (PHY-32); a handle drag wins over the tools. */
    val wheelGizmo by lazy { WheelGizmo(engine.inputProvider, undoRedoManager, debugRenderer) }

    /** Editor camera axes for this frame, taken from its transform (EDT-44: `camera.view` is one frame behind). */
    private var viewBasis = EditorVisuals.viewBasis(editorCamera.transform.rotation)

    /** Icon size for a constant screen size: perspective scales with view depth, not straight-line distance (EDT-44). */
    private fun iconSizeAt(position: org.joml.Vector3f): Float {
        val cam = editorCamera.camera
        val depth = EditorVisuals.viewDepth(editorCamera.transform.translation, viewBasis.forward, position, cam.nearPlane)
        return GizmoMath.gizmoSize(cam.isOrthographic, depth, cam.fov, cam.zoom, cam.viewportHeight, ICON_SCREEN_FRACTION)
    }

    val measureGizmo by lazy { MeasureTool(engine, undoRedoManager, debugRenderer, settingsManager) }

    /** Terrain sculpt, paint and stamp tools (EDT-92), chosen in the terrain inspector. */
    val terrainTool by lazy { TerrainBrushTool(engine, undoRedoManager, debugRenderer) }

    fun update(dt: Float) {
        val scene = engine.sceneManager.currentScene ?: return
        // Reset all gizmos to inactive state
        translateGizmo.inUse = false
        rotationGizmo.inUse = false
        scaleGizmo.inUse = false
        selectionGizmo.inUse = false
        measureGizmo.inUse = false

        if (scene.isRunning) {
            terrainTool.endStroke()
            colliderGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation) // ends a drag
            wheelGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation) // ends a drag
            return
        }

        val scene0 = scene
        viewBasis = EditorVisuals.viewBasis(editorCamera.transform.rotation)
        sceneVisuals.draw(scene0, editorCamera.camera, editorCamera.transform.translation, ::iconSizeAt, viewBasis)
        ikTargetGizmo.draw(scene0, ::iconSizeAt)
        selectionGizmo.fallbackPick = {
            val ray = engine.inputProvider.screenToRay(editorCamera.camera)
            sceneVisuals.pick(scene0, ray, ::iconSizeAt) ?: ikTargetGizmo.pick(scene0, ray, ::iconSizeAt)
        }

        if (uiGizmo?.claimsMouse == true) return

        // Activate the selected gizmo
        when (usingGizmo) {
            TRANSLATE_GIZMO -> translateGizmo.inUse = true
            ROTATION_GIZMO -> rotationGizmo.inUse = true
            SCALE_GIZMO -> scaleGizmo.inUse = true
            SELECTION_GIZMO -> selectionGizmo.inUse = true
            MEASURE_GIZMO -> measureGizmo.inUse = true
        }

        val toolKey = inputState.toolKey
        if (toolKey != NONE) usingGizmo = toolKey
        // A gizmo key hands the viewport back from the terrain tools (EDT-92)
        if (toolKey != NONE) TerrainToolState.shared.tool = TerrainTool.NONE
        val terrain = terrainTool.claims(scene.selectedGameObjects)
        if (terrain != null) {
            selectionGizmo.inUse = false
            translateGizmo.inUse = false
            rotationGizmo.inUse = false
            scaleGizmo.inUse = false
            measureGizmo.inUse = false
            terrainTool.update(terrain, editorCamera.camera, editorCamera.transform.translation, dt)
            return
        }
        terrainTool.endStroke()

        if (colliderGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation) ||
            wheelGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation)
        ) {
            selectionGizmo.inUse = false
            translateGizmo.inUse = false
            rotationGizmo.inUse = false
            scaleGizmo.inUse = false
            measureGizmo.inUse = false
            return
        }

        // Update only the active gizmo
        when (usingGizmo) {
            SELECTION_GIZMO -> selectionGizmo.update(scene)
            TRANSLATE_GIZMO -> translateGizmo.also {
                it.localSpace = localSpace
                it.snapStep = translateSnap
            }.update(selection(scene), editorCamera.camera, editorCamera.transform.translation)

            ROTATION_GIZMO -> rotationGizmo.also {
                it.localSpace = localSpace
                it.snapDegrees = rotateSnapDegrees
            }.update(selection(scene), editorCamera.camera, editorCamera.transform.translation)

            SCALE_GIZMO -> scaleGizmo.also {
                it.localSpace = localSpace
                it.snapStep = scaleSnap
            }.update(selection(scene), editorCamera.camera, editorCamera.transform.translation)
            MEASURE_GIZMO -> measureGizmo.update(editorCamera.camera)
        }
    }

    /**
     * The overlays drawn in edit mode and in Play, every frame (EDT-167): the deformation overlay, and the navigation
     * overlay with the selected objects' bake box and AI senses ([NavigationOverlay]).
     */
    fun drawOverlays() {
        val scene = engine.sceneManager.currentScene ?: return
        drawTrails(scene)
        NavigationOverlay.draw(scene, eye(scene), scene.selectedGameObjects, engine.assetsManager.paths) { a, b, c -> debugRenderer.addLine3D(a, b, c) }
    }

    /** Where the overlays are drawn round: the editor camera, or the game's camera while the scene runs. */
    private fun eye(scene: Scene): Vector3f = if (scene.isRunning) {
        engine.cameraManager.camera.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
            ?: editorCamera.transform.translation
    } else editorCamera.transform.translation

    /**
     * The deformation overlay (EDT-150), in edit mode and Play: around the editor camera, or the game's camera while
     * the scene runs.
     */
    private fun drawTrails(scene: Scene) {
        if (!TrailOverlay.enabled) return
        val eye = eye(scene)
        for (terrain in TerrainEditing.terrainsIn(scene)) {
            val origin = terrain.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: Vector3f()
            val field = terrain.runtime.heightField
            TrailOverlay.draw(terrain.runtime.trails, origin, { x, z -> field?.heightAt(x, z) ?: 0f }, eye) { a, b, c ->
                debugRenderer.addLine3D(a, b, c)
            }
        }
    }

    fun toggleGizmo(gizmo: Int) {
        usingGizmo = if (usingGizmo == gizmo) {
            NONE
        } else {
            gizmo
        }
    }
}

private const val ICON_SCREEN_FRACTION = 0.03f
