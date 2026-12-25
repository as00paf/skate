package com.pafoid.skate.editor.project

import com.pafoid.skate.editor.events.EditorFocused
import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.editor.operations.EditorService
import com.pafoid.skate.editor.operations.EventListeners
import com.pafoid.skate.editor.systems.PROJECT_SCAN_SKIP_NAMES
import com.pafoid.skate.engine.core.EventSystem
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

class ProjectFilesOnFocus(
    private val events: EventSystem,
    private val projectDir: () -> File?,
    private val executor: StepExecutor,
) : EditorService {
    private data class Listing(val root: File, val paths: Set<String>)

    private val listeners = EventListeners(events)
    private var known: Listing? = null
    private var looking = false
    private var lookAgain = false

    override fun start() {
        listeners.listen<ProjectEvent.Opened> { look() }
        listeners.listen<ProjectEvent.Created> { look() }
        listeners.listen<EditorFocused> { look() }
    }

    override fun close() = listeners.close()

    private fun look() {
        val root = projectDir() ?: return
        if (looking) {
            lookAgain = true
            return
        }
        looking = true
        executor.background {
            val found = pathsIn(root)
            executor.main {
                looking = false
                if (found != null) compare(Listing(root, found))
                if (lookAgain) {
                    lookAgain = false
                    look()
                }
            }
        }
    }

    private fun compare(found: Listing) {
        val before = known
        known = found
        if (before?.root == found.root && before != found) {
            events.publish(FileSystemEvent.FileSystemChangedEvent(null))
        }
    }

    private fun pathsIn(root: File): Set<String>? {
        val top = root.toPath()
        val paths = HashSet<String>()
        val visitor = object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (dir == top) return FileVisitResult.CONTINUE
                val name = dir.fileName.toString()
                val skipped = name.startsWith(".") || (dir.parent == top && name in PROJECT_SCAN_SKIP_NAMES)
                return if (skipped) FileVisitResult.SKIP_SUBTREE else visitFile(dir, attrs)
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                paths += top.relativize(file).toString()
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE

            override fun postVisitDirectory(dir: Path, exc: IOException?) = FileVisitResult.CONTINUE
        }
        return try {
            Files.walkFileTree(top, visitor)
            paths
        } catch (_: IOException) {
            null
        }
    }
}
