package com.pafoid.skate.android.video

import java.io.File
import java.net.URI

internal interface VideoGallery {
    class Entry(val id: Long, val file: File, val uri: URI)

    val folder: File
    val freeBytes: Long

    fun reserve(name: String): Entry

    fun unfinished(): List<Long>

    fun publish(id: Long): String

    fun delete(id: Long)
}
