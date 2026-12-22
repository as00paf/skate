package com.pafoid.skate.editor.assetstore

import com.pafoid.skate.editor.commands.assetstore.ImportRunner
import com.pafoid.skate.editor.events.AssetStoreEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Job
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AssetStoreImportsTest {
    @TempDir
    lateinit var tmp: File

    private val events = EventSystem()
    private val finished = mutableListOf<AssetStoreEvent.ImportFinished>().also { list ->
        events.subscribe<AssetStoreEvent.ImportFinished> { list += it }
    }
    private var projectDir: File? = null

    private fun imports(): AssetStoreImports {
        val engine = mockk<Engine>(relaxed = true) { every { eventSystem } returns events }
        val projects = mockk<ProjectManager>(relaxed = true) {
            every { getProjectDirectory() } answers { projectDir }
            every { assetRegistry() } answers { projectDir?.let(::AssetRegistry) }
        }
        val runner = ImportRunner { io, main -> io(); main(); Job().apply { complete() } }
        return AssetStoreImports(EditorSession(engine, projects, mockk(relaxed = true)), runner)
    }

    private fun request(project: File): StoreImportRequest {
        val staging = StorePaths.stagingDir(project, "polyhaven", "WoodenTable_01", "gltf-1k")
        val variant = StoreVariant("gltf-1k", SourceFormat.GLTF, "1k", null)
        return StoreImportRequest(cc0Details(), variant, staging, ImportPlan(listOf(ImportEntry("a.gltf", "a.gltf"))))
    }

    @Test
    fun withoutAProject_TheImportIsRefused() {
        imports().import(request(File(tmp, "Game")))
        assertEquals(listOf(AssetStoreEvent.ImportFinished("Wooden Table 01", false, "No project is open")), finished)
    }

    @Test
    fun aDownloadStagedForAnotherProject_IsRefused() {
        projectDir = File(tmp, "Game").apply { mkdirs() }
        imports().import(request(File(tmp, "Other")))
        val reason = "The download belongs to another project"
        val refused = AssetStoreEvent.ImportFinished("Wooden Table 01", false, reason)
        assertEquals(listOf(refused), finished)
    }

    @Test
    fun theService_IsActiveFromStartToClose() {
        val service = imports()
        service.start()
        assertSame(service, AssetStoreImports.active)
        service.close()
        assertNull(AssetStoreImports.active)
    }
}
