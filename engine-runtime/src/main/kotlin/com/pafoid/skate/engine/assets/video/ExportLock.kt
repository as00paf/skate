package com.pafoid.skate.engine.assets.video

import java.io.Closeable
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap

internal class ExportLock private constructor(private val file: File, private val channel: FileChannel) : Closeable {
    override fun close() {
        try {
            channel.close()
            Files.deleteIfExists(file.toPath())
        } finally {
            held -= file
        }
    }

    companion object {
        private val held: MutableSet<File> = ConcurrentHashMap.newKeySet()

        fun tryAcquire(file: File): ExportLock? {
            val key = file.absoluteFile.normalize()
            if (!held.add(key)) return null
            var channel: FileChannel? = null
            var locked = false
            try {
                channel = FileChannel.open(key.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                locked = channel.tryLock() != null
                return if (locked) ExportLock(key, channel) else null
            } finally {
                if (!locked) {
                    channel?.close()
                    held -= key
                }
            }
        }
    }
}
