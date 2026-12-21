package com.pafoid.skate.architecture

import java.io.File
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

object SourceIndex {
    private val texts = ConcurrentHashMap<String, String>()
    private val scans = ConcurrentHashMap<String, KotlinSourceScan>()
    private val trees = ConcurrentHashMap<TreeKey, List<File>>()

    private data class TreeKey(val dir: File, val skip: Set<String>)

    private fun key(file: File): String = file.absoluteFile.normalize().path

    fun text(file: File): String = texts.computeIfAbsent(key(file)) { file.readText() }

    fun text(path: Path): String = text(path.toFile())

    fun lines(file: File): List<String> = splitLines(text(file))

    fun lines(path: Path): List<String> = lines(path.toFile())

    fun scan(file: File): KotlinSourceScan = scans.computeIfAbsent(key(file)) { scanKotlinSource(text(file)) }

    fun scan(path: Path): KotlinSourceScan = scan(path.toFile())

    fun code(file: File): String = scan(file).code

    fun code(path: Path): String = code(path.toFile())

    fun files(dir: File, skip: Set<String> = emptySet()): List<File> {
        val root = dir.absoluteFile.normalize()
        val prefix = root.path + File.separator
        val ancestor = trees.entries.firstOrNull { (k, _) ->
            k.skip == skip && prefix.startsWith(k.dir.path + File.separator) &&
                skippedBetween(k.dir, root, skip).isEmpty()
        }
        return when {
            !root.isDirectory -> emptyList()
            ancestor != null -> ancestor.value.filter {
                it.path.startsWith(prefix) && skippedBetween(root, it.parentFile, skip).isEmpty()
            }
            else -> trees.computeIfAbsent(TreeKey(root, skip)) {
                root.walkTopDown().onEnter { it == root || it.name !in skip }
                    .filter { it.isFile }.sortedBy { it.path }.toList()
            }
        }
    }

    fun files(dir: Path, skip: Set<String> = emptySet()): List<Path> = files(dir.toFile(), skip).map { it.toPath() }

    fun kotlinFiles(dir: File, skip: Set<String> = emptySet()): List<File> =
        files(dir, skip).filter { it.extension == "kt" }

    fun kotlinFiles(dir: Path, skip: Set<String> = emptySet()): List<Path> =
        kotlinFiles(dir.toFile(), skip).map { it.toPath() }

    fun preload(files: Collection<File>) {
        files.parallelStream().forEach { text(it) }
    }

    private fun skippedBetween(root: File, dir: File, skip: Set<String>): List<String> =
        dir.relativeTo(root).invariantSeparatorsPath.split('/').filter { it in skip }

    fun splitLines(text: String): List<String> {
        val lines = text.lines()
        val endsWithBreak = text.isEmpty() || text.last() == '\n' || text.last() == '\r'
        return if (endsWithBreak) lines.dropLast(1) else lines
    }
}
