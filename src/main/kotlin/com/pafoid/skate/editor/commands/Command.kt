package com.pafoid.skate.editor.commands

import com.pafoid.skate.editor.operations.OpKind
import kotlinx.coroutines.Job

interface Command {
    val opKind: OpKind get() = OpKind.EDIT
    val labelKey: String get() = "command.${javaClass.simpleName}"
    val labelArgs: List<Any> get() = emptyList()
    val errorTitleKey: String? get() = null

    fun execute()
    fun undo()
    fun getTargetName(): String?
    fun wasSuccessful(): Boolean = true
    fun getFailureReason(): String? = null
    fun undoFailure(): String? = null
    fun getCompletionJob(): Job? = null
}
