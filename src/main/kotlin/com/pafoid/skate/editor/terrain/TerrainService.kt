package com.pafoid.skate.editor.terrain

import com.pafoid.skate.editor.imgui.EditorToast
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.events.SceneAction
import java.io.File

class TerrainService(private val session: EditorSession) : EditorService {
    private val strings get() = session.engine.stringManager

    private val projectDir get() = session.projects.currentProject?.getProjectDirectory()?.absoluteFile

    val editing = TerrainEditing(
        dataDir = { projectDir?.let { File(it, "Assets/Data") } },
        register = { folder -> session.projects.assetRegistry()?.register(folder) },
        session = { session },
        created = { _, folder -> EditorToast.show(strings.getString(CREATED, folder.name)) },
        onError = { session.engine.logger.logEditor(it, LoggerService.LogLevel.ERROR) },
    )

    private val onSaved: (SceneAction.Saved) -> Unit = { e ->
        TerrainEditing.terrainsIn(e.scene).forEach(editing::save)
    }

    override fun start() {
        TerrainEditing.active = editing
        session.engine.eventSystem.subscribe(SceneAction.Saved::class, onSaved)
    }

    override fun close() {
        session.engine.eventSystem.unsubscribe(SceneAction.Saved::class, onSaved)
        if (TerrainEditing.active === editing) TerrainEditing.active = null
    }

    private companion object {
        const val CREATED = "component.TerrainComponent.asset.created"
    }
}
