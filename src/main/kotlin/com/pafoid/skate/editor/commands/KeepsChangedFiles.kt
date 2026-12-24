package com.pafoid.skate.editor.commands

import java.io.File

interface KeepsChangedFiles {
    val keptFiles: List<File>
}
