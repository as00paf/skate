package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.project.PropertiesText
import java.io.File

class SetGameTextCommand(table: File, key: String, value: String?, reload: () -> Unit) :
    WriteTextFileCommand(table, "error.save_game_text.title", key, reload, {
        PropertiesText.withEntry(if (table.isFile) table.readText() else "", key, value)
    })
