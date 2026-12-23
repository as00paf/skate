package com.pafoid.skate.android.video

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import com.pafoid.skate.engine.assets.video.gameFolderName
import java.io.File
import java.io.IOException
import java.net.URI

internal class MediaStoreGallery(
    private val resolver: ContentResolver,
    gameName: String,
    private val packageName: String,
) : VideoGallery {
    private val relativePath = "${Environment.DIRECTORY_MOVIES}/${gameFolderName(gameName)}/"

    override val folder: File = File(relativePath)

    override val freeBytes: Long get() = Environment.getExternalStorageDirectory().usableSpace

    override fun reserve(name: String): VideoGallery.Entry {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType(name))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(COLLECTION, values) ?: throw IOException("Cannot create $relativePath$name")
        val id = ContentUris.parseId(uri)
        var created = false
        try {
            val file = File(text(id, MediaStore.MediaColumns.DATA))
            val descriptor = resolver.openFileDescriptor(uri, "rw") ?: throw IOException("Cannot write $file")
            descriptor.close()
            created = true
            return VideoGallery.Entry(id, file, URI(uri.toString()))
        } finally {
            if (!created) delete(id)
        }
    }

    override fun unfinished(): List<Long> {
        val own = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val query = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, own)
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(packageName, relativePath))
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY)
        }
        return resolver.query(COLLECTION, arrayOf(MediaStore.MediaColumns._ID), query, null)?.use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getLong(0)) }
        }.orEmpty()
    }

    override fun publish(id: Long): String {
        val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
        if (resolver.update(uriOf(id), values, null) == 0) throw IOException("The video in $relativePath was deleted")
        return text(id, MediaStore.MediaColumns.DISPLAY_NAME)
    }

    override fun delete(id: Long) {
        resolver.delete(uriOf(id), null)
    }

    private fun text(id: Long, column: String): String {
        val query = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
        val value = resolver.query(uriOf(id), arrayOf(column), query, null)?.use { rows ->
            if (rows.moveToFirst()) rows.getString(0) else null
        }
        return value ?: throw IOException("The video in $relativePath is missing")
    }

    private fun uriOf(id: Long): Uri = ContentUris.withAppendedId(COLLECTION, id)

    private fun mimeType(name: String) = if (name.endsWith(".avi")) "video/x-msvideo" else "video/mp4"

    private companion object {
        val COLLECTION: Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }
}
