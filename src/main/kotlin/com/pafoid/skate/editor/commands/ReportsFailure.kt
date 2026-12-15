package com.pafoid.skate.editor.commands


interface ReportsFailure : ExecutionTrackedCommand {
    val errorTitleKey: String

    fun undoFailure(): String? = null
}
