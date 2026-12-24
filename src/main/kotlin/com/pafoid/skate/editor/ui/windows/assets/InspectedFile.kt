package com.pafoid.skate.editor.ui.windows.assets

import java.io.File

class InspectedFile(private val exists: (File) -> Boolean = File::isFile) {
    private var file: File? = null
    private var objectAtSelect: Any? = null

    fun select(file: File, currentObject: Any?) {
        this.file = file
        objectAtSelect = currentObject
    }

    fun clear() {
        file = null
        objectAtSelect = null
    }

    fun current(currentObject: Any?): File? {
        val f = file ?: return null
        if (currentObject !== objectAtSelect || !exists(f)) {
            clear()
            return null
        }
        return f
    }
}

interface FileInspector {
    fun handles(file: File): Boolean

    fun render(file: File)
}
