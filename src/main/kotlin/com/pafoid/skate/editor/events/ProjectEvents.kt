package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportResult

sealed class ProjectEvent(eventName: String) : Event(eventName) {
    data class Opened(val project: Project) : ProjectEvent("editor.project_opened")

    /** Published (synchronously) before a project's scenes are saved and closed: Play stops here. */
    data class Closing(val project: Project) : ProjectEvent("editor.project_closing")
    data class Closed(val project: Project) : ProjectEvent("editor.project_closed")
    data class Created(val project: Project) : ProjectEvent("editor.project_created")
    data class Saved(val project: Project) : ProjectEvent("editor.project_saved")
    object SaveAsRequested : ProjectEvent("project.action.save_project_as_requested")

    /** Start-up (ProjectControls.openAtStartup): whether the last project, or the one given at launch, opened. */
    data class LoadLastProjectFinished(val opened: Boolean) : ProjectEvent("project.action.load_last_project_finished")

    /** Published on the main thread for every export step while an export runs. */
    data class ExportProgressed(val progress: ExportProgress) : ProjectEvent("project.action.export_progressed")
    data class ExportFinished(val result: ExportResult) : ProjectEvent("project.action.export_finished")

    /** [message]: adb's output, or why the install failed. */
    data class InstallAndroidFinished(val success: Boolean, val message: String) : ProjectEvent("project.action.install_android_finished")
}
