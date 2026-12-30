package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult

sealed class ProjectEvent(eventName: String) : Event(eventName) {
    data class Opened(val project: Project) : ProjectEvent("editor.project_opened")

    data class Closing(val project: Project) : ProjectEvent("editor.project_closing")
    data class Closed(val project: Project) : ProjectEvent("editor.project_closed")
    data class Created(val project: Project) : ProjectEvent("editor.project_created")
    data class Reloaded(val project: Project) : ProjectEvent("editor.project_reloaded")
    data class Saved(val project: Project) : ProjectEvent("editor.project_saved")

    data class LoadLastProjectFinished(val opened: Boolean) : ProjectEvent("project.action.load_last_project_finished")

    data class ExportStarted(val project: Project) : ProjectEvent("project.action.export_started")
    data class ExportProgressed(val progress: ExportProgress) : ProjectEvent("project.action.export_progressed")
    data object ExportCancelling : ProjectEvent("project.action.export_cancelling")
    data class ExportFinished(val result: ExportResult) : ProjectEvent("project.action.export_finished")

    data class InstallAndroidFinished(val success: Boolean, val message: String) :
        ProjectEvent("project.action.install_android_finished")
}
