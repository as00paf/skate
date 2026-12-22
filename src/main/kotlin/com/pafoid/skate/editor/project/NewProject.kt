package com.pafoid.skate.editor.project

import com.pafoid.skate.templates.NewProjectSettings

data class NewProject(
    val name: String,
    val folderPath: String,
    val settings: NewProjectSettings = NewProjectSettings(),
)
