package com.pafoid.skate.engine.export.android

import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportZipTest {

    @TempDir
    lateinit var dir: File

    @Test
    fun `rewriteZip skips, patches, keeps each method and appends after the copied entries`() {
        val template = File(dir, "template.zip")
        ZipOutputStream(template.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("dir/"))
            out.closeEntry()
            ExportZip.put(out, "dir/stored.txt", "stored".toByteArray(), stored = true)
            ExportZip.put(out, "deflated.txt", "deflated".toByteArray(), stored = false)
            ExportZip.put(out, "old.txt", "old".toByteArray(), stored = false)
        }
        val output = File(dir, "out.zip")
        ZipFile(template).use { zip ->
            ExportZip.rewriteZip(zip, output, { it == "old.txt" }, { name, bytes ->
                if (name == "deflated.txt") "patched".toByteArray() else bytes
            }) { out -> ExportZip.put(out, "new.txt", "new".toByteArray(), stored = true) }
        }
        ZipFile(output).use { zip ->
            val entries = zip.entries().toList()
            assertEquals(listOf("dir/stored.txt", "deflated.txt", "new.txt"), entries.map { it.name })
            assertEquals(listOf(ZipEntry.STORED, ZipEntry.DEFLATED, ZipEntry.STORED), entries.map { it.method })
            val contents = entries.map { e -> zip.getInputStream(e).use { String(it.readBytes()) } }
            assertEquals(listOf("stored", "patched", "new"), contents)
        }
    }
}
