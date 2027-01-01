package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.editor.gizmos.ClothOverlay
import com.pafoid.skate.editor.gizmos.ColliderGizmo
import com.pafoid.skate.editor.gizmos.EditorCamera
import com.pafoid.skate.editor.gizmos.EditorVisuals
import com.pafoid.skate.editor.gizmos.GizmoMath
import com.pafoid.skate.editor.gizmos.GizmoTool.MEASURE_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.NONE
import com.pafoid.skate.editor.gizmos.GizmoTool.ROTATION_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.SCALE_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.SELECTION_GIZMO
import com.pafoid.skate.editor.gizmos.GizmoTool.TRANSLATE_GIZMO
import com.pafoid.skate.editor.gizmos.IkTargetGizmo
import com.pafoid.skate.editor.gizmos.MeasureTool
import com.pafoid.skate.editor.gizmos.PickResolver
import com.pafoid.skate.editor.gizmos.RotationGizmo
import com.pafoid.skate.editor.gizmos.ScaleGizmo
import com.pafoid.skate.editor.gizmos.SceneVisualsGizmo
import com.pafoid.skate.editor.gizmos.SelectionGizmo
import com.pafoid.skate.editor.gizmos.TerrainBrushTool
import com.pafoid.skate.editor.gizmos.TranslateGizmo
import com.pafoid.skate.editor.gizmos.UiRectGizmo
import com.pafoid.skate.editor.gizmos.WheelGizmo
import com.pafoid.skate.editor.gizmos.WorldTextGizmo
import com.pafoid.skate.editor.navigation.DrivingPathOverlay
import com.pafoid.skate.editor.navigation.NavigationOverlay
import com.pafoid.skate.editor.terrain.MeshTrailGround
import com.pafoid.skate.editor.terrain.TerrainEditing
import com.pafoid.skate.editor.terrain.TerrainTool
import com.pafoid.skate.editor.terrain.TerrainToolState
import com.pafoid.skate.editor.terrain.TrailOverlay
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f

class GizmoSystem(
    private val engine: Engine,
    private val settingsManager: EditorSettingsManager,
    private val undoRedoManager: UndoRedoManager,
    private val editorCamera: EditorCamera,
    private val inputState: EditorInputState,
) {
    var usingGizmo = TRANSLATE_GIZMO

    var uiGizmo: UiRectGizmo? = null

    var localSpace = false
    var snapEnabled = false
        private set

    val translateSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.translate else 0f
    val rotateSnapDegrees: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.rotateDegrees else 0f
    val scaleSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.scale else 0f
    val uiSnap: Float get() = if (snapEnabled) settingsManager.editorSettings.gizmoSnap.ui else 0f

    val snapSteps get() = settingsManager.editorSettings.gizmoSnap

    fun toggleSnap() {
        snapEnabled = !snapEnabled
    }

    fun toggleSpace() {
        localSpace = !localSpace
    }

    private val debugRenderer by lazy { engine.renderer.renderResources.renderers.debug }
    private val translateGizmo by lazy { TranslateGizmo(engine, undoRedoManager, debugRenderer) }
    private val rotationGizmo by lazy { RotationGizmo(engine, undoRedoManager, debugRenderer) }
    private val scaleGizmo by lazy { ScaleGizmo(engine, undoRedoManager, debugRenderer) }
    val selectionGizmo by lazy { SelectionGizmo(undoRedoManager, engine) }
    val sceneVisuals by lazy { SceneVisualsGizmo(debugRenderer) }

    val ikTargetGizmo by lazy { IkTargetGizmo(debugRenderer) }

    private val worldTextGizmo by lazy {
        val texts = engine.renderer.renderResources.renderPasses.geometry.renderer2D.worldText
        WorldTextGizmo(debugRenderer) { texts.labels }
    }

    private val clothOverlay by lazy { ClothOverlay { a, b, color -> debugRenderer.addOverlayLine3D(a, b, color) } }

    val colliderGizmo by lazy { ColliderGizmo(engine.inputProvider, debugRenderer) }

    val wheelGizmo by lazy { WheelGizmo(engine.inputProvider, debugRenderer) }

    private var viewBasis = EditorVisuals.viewBasis(editorCamera.transform.rotation)

    private fun iconSizeAt(position: org.joml.Vector3f): Float {
        val cam = editorCamera.camera
        val depth = EditorVisuals.viewDepth(editorCamera.transform.translation, viewBasis.forward, position, cam.nearPlane)
        return GizmoMath.gizmoSize(cam, depth, ICON_SCREEN_FRACTION)
    }

    val measureGizmo by lazy { MeasureTool(engine, undoRedoManager, debugRenderer, settingsManager) }

    val terrainTool by lazy { TerrainBrushTool(engine, undoRedoManager, debugRenderer) }

    fun update(dt: Float) {
        wheelGizmo.frontLabel = null
        val scene = engine.sceneManager.currentScene ?: return
        translateGizmo.inUse = false
        rotationGizmo.inUse = false
        scaleGizmo.inUse = false
        selectionGizmo.inUse = false
        measureGizmo.inUse = false

        if (scene.isRunning) {
            terrainTool.endStroke()
            colliderGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation)
            wheelGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation)
            return
        }

        val scene0 = scene
        viewBasis = EditorVisuals.viewBasis(editorCamera.transform.rotation)
        sceneVisuals.draw(scene0, editorCamera.camera, ::iconSizeAt, viewBasis)
        ikTargetGizmo.draw(scene0, ::iconSizeAt)
        worldTextGizmo.draw(scene0, editorCamera.transform.translation)
        engine.systemManager.getSystem<ClothSystem>()?.let { cloths ->
            clothOverlay.draw(scene.selectedGameObjects, cloths::solverOf, viewBasis)
        }
        selectionGizmo.fallbackPick = {
            val ray = engine.inputProvider.screenToRay(editorCamera.camera)
            sceneVisuals.pick(scene0, ray, ::iconSizeAt) ?: ikTargetGizmo.pick(scene0, ray, ::iconSizeAt)
        }

        selectionGizmo.markerPick = {
            val ray = engine.inputProvider.screenToRay(editorCamera.camera)
            DrivingPathOverlay.pick(scene0.selectedGameObjects, ray, ::iconSizeAt)
        }

        if (uiGizmo?.claimsMouse == true) return

        when (usingGizmo) {
            TRANSLATE_GIZMO -> translateGizmo.inUse = true
            ROTATION_GIZMO -> rotationGizmo.inUse = true
            SCALE_GIZMO -> scaleGizmo.inUse = true
            SELECTION_GIZMO -> selectionGizmo.inUse = true
            MEASURE_GIZMO -> measureGizmo.inUse = true
        }

        val toolKey = inputState.toolKey
        if (toolKey != NONE) usingGizmo = toolKey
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

        val handleHeld = colliderGizmo.dragging || wheelGizmo.dragging
        val mouseFree = handleHeld || !updateTransformTool(scene)
        if (colliderGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation, mouseFree) ||
            wheelGizmo.update(scene, editorCamera.camera, editorCamera.transform.translation, mouseFree)
        ) {
            selectionGizmo.inUse = false
            translateGizmo.inUse = false
            rotationGizmo.inUse = false
            scaleGizmo.inUse = false
            measureGizmo.inUse = false
            return
        }

        when (usingGizmo) {
            SELECTION_GIZMO -> selectionGizmo.update(scene)
            MEASURE_GIZMO -> measureGizmo.update(editorCamera.camera)
        }
    }

    private fun updateTransformTool(scene: Scene): Boolean {
        val targets = SelectionLogic.roots(scene.selectedGameObjects.filterNot { it.isLocked })
        val camera = editorCamera.camera
        val eye = editorCamera.transform.translation
        val tool = when (usingGizmo) {
            TRANSLATE_GIZMO -> translateGizmo.also {
                it.localSpace = localSpace
                it.snapStep = translateSnap
                it.update(targets, camera, eye)
            }

            ROTATION_GIZMO -> rotationGizmo.also {
                it.localSpace = localSpace
                it.snapDegrees = rotateSnapDegrees
                it.update(targets, camera, eye)
            }

            SCALE_GIZMO -> scaleGizmo.also {
                it.localSpace = localSpace
                it.snapStep = scaleSnap
                it.update(targets, camera, eye)
            }

            else -> null
        }
        return tool?.claimsMouse == true
    }

    fun drawnObjectUnderMouse(scene: Scene): GameObject? {
        val mouse = engine.inputProvider.getNormalizedMousePos()
        return PickResolver.findByUid(scene, engine.renderer.readPixel(mouse.x, mouse.y))?.let(PickResolver::pickable)
    }

    private val meshTrailGround = MeshTrailGround()

    fun drawOverlays() {
        val scene = engine.sceneManager.currentScene ?: return
        drawTrails(scene)
        val lines = DebugLines { a, b, c -> debugRenderer.addLine3D(a, b, c) }
        val selected = scene.selectedGameObjects
        NavigationOverlay.draw(scene, eye(scene), selected, engine.assetsManager.paths, lines)
        DrivingPathOverlay.draw(selected, lines)
        if (!scene.isRunning) DrivingPathOverlay.drawPoints(selected, ::iconSizeAt, lines)
    }

    private fun eye(scene: Scene): Vector3f = if (scene.isRunning) {
        engine.cameraManager.camera.gameObject?.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f())
            ?: editorCamera.transform.translation
    } else editorCamera.transform.translation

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
        val meshTrails = scene.meshTrails.store
        if (meshTrails.tileCount == 0) return
        meshTrailGround.update(scene)
        TrailOverlay.draw(meshTrails, Vector3f(), meshTrailGround::heightAt, eye) { a, b, c ->
            debugRenderer.addLine3D(a, b, c)
        }
    }

    fun toggleGizmo(gizmo: Int) {
        usingGizmo = gizmo
    }
}

private const val ICON_SCREEN_FRACTION = 0.03f
