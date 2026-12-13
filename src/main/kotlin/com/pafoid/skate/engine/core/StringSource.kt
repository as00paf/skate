package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.assets.strings.StringTables
import java.io.File
import java.util.Properties

interface StringSource {
    val label: String

    fun baseTables(): List<String>

    fun read(name: String): Properties?

    companion object {
        fun files(path: String): StringSource = FileStringSource(path)

        fun memory(label: String, tables: Map<String, ByteArray>): StringSource = MemoryStringSource(label, tables)
    }
}

private class FileStringSource(path: String) : StringSource {
    private val source = File(path)
    override val label = path
    private val dir get() = if (source.isDirectory) source else source.absoluteFile.parentFile

    override fun baseTables() = StringTables.baseTables(source).filter { it.isFile }.map { it.name }

    override fun read(name: String): Properties? = File(dir, name).takeIf { it.isFile }?.let(StringTables::read)
}

private class MemoryStringSource(override val label: String, private val tables: Map<String, ByteArray>) : StringSource {
    override fun baseTables() = tables.keys
        .filter { it.endsWith(".properties") && !StringTables.isLocalized(it.removeSuffix(".properties")) }
        .sorted()

    override fun read(name: String): Properties? =
        tables[name]?.let { bytes -> Properties().apply { bytes.inputStream().reader(Charsets.UTF_8).use { load(it) } } }
}
