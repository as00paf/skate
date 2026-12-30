package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.project.UserFiles
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class EditorCameraState(
    val position: List<Float>,
    val rotation: List<Float>,
    val orthographic: Boolean,
    val zoom: Float,
    val fov: Float,
    val farPlane: Float? = null,
) {
    fun applyTo(camera: CameraComponent, transform: Transform) {
        transform.translation.set(position[0], position[1], position[2])
        transform.rotation.set(rotation[0], rotation[1], rotation[2])
        camera.isOrthographic = orthographic
        camera.zoom = zoom
        camera.fov = fov
        farPlane?.let { camera.farPlane = it }
    }
}

@Serializable
private data class EditorCameraFile(val version: Int = 1, val scenes: Map<String, EditorCameraState> = emptyMap())

class EditorCameraMemory(
    private val camera: () -> CameraComponent,
    private val transform: () -> Transform,
    private val projectDir: () -> File?,
    private val warn: (String) -> Unit = {},
) {
    private val states = LinkedHashMap<String, EditorCameraState>()
    private var loadedFrom: File? = null

    var currentScene: String? = null
        private set

    fun stateOf(scene: String): EditorCameraState? {
        ensureLoaded()
        return states[scene]
    }

    fun switchTo(scene: String, otherwise: () -> Unit = {}) {
        ensureLoaded()
        if (scene == currentScene) return
        storeCurrent()
        currentScene = scene
        restore(scene, otherwise)
        save()
    }

    fun restore(scene: String, otherwise: () -> Unit = {}) {
        val state = stateOf(scene)
        if (state != null) state.applyTo(camera(), transform()) else otherwise()
    }

    fun onClosing(scene: String) {
        if (scene != currentScene) return
        storeCurrent()
        save()
        currentScene = null
    }

    fun flush() {
        storeCurrent()
        save()
    }

    fun reset() {
        states.clear()
        loadedFrom = null
        currentScene = null
    }

    private fun storeCurrent() {
        currentScene?.let { states[it] = editorCameraStateOf(camera(), transform()) }
    }

    private fun file(): File? = projectDir()?.let(::sceneCamerasFile)

    private fun ensureLoaded() {
        val file = file()
        if (file == loadedFrom) return
        states.clear()
        currentScene = null
        loadedFrom = file
        if (file == null || !file.isFile) return
        try {
            states.putAll(json.decodeFromString(EditorCameraFile.serializer(), file.readText()).scenes)
        } catch (e: Exception) {
            warn("Could not read the editor cameras in ${file.path}: ${e.message}")
        }
    }

    private fun save() {
        val file = file() ?: return
        if (file != loadedFrom) return
        try {
            UserFiles.write(file, json.encodeToString(EditorCameraFile.serializer(), EditorCameraFile(scenes = states)))
        } catch (e: Exception) {
            warn("Could not save the editor cameras to ${file.path}: ${e.message}")
        }
    }

    companion object {
        private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    }
}

fun sceneCamerasFile(projectDir: File): File = UserFiles.file(projectDir, "scene-cameras.json")

private fun editorCameraStateOf(camera: CameraComponent, transform: Transform) = EditorCameraState(
    listOf(transform.translation.x, transform.translation.y, transform.translation.z),
    listOf(transform.rotation.x, transform.rotation.y, transform.rotation.z),
    camera.isOrthographic, camera.zoom, camera.fov, camera.farPlane,
)
