package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class AssetBrowserScanTest {
    private val jobs = ArrayDeque<() -> Unit>()
    private var builds = 0
    private var root: File? = File("A")
    private var published: Map<AssetFolder, List<BrowserEntry>>? = null

    private val scan = AssetBrowserScan(
        runIO = { jobs.addLast(it) },
        build = { builds++; mapOf(AssetFolder.MODELS to listOf(BrowserEntry(File("cube.obj"), AssetFolder.MODELS))) },
        publish = { published = it },
        projectRoot = { root },
    )

    @Test
    fun ManyRequestsInAFrame_MakeOneScan() {
        repeat(11) { scan.request() }
        scan.update()
        scan.update()
        assertEquals(1, jobs.size)
        jobs.removeFirst()()
        assertEquals(1, builds)
        assertEquals(listOf("cube.obj"), published.orFail()[AssetFolder.MODELS].orFail().map { it.name })
    }

    @Test
    fun IsFirst_UntilTheOpenProjectWasScanned() {
        assertTrue(scan.isFirst)
        scan.request(); scan.update()
        assertTrue(scan.isFirst, "the scan still runs")
        jobs.removeFirst()()
        assertFalse(scan.isFirst)
        scan.request(); scan.update()
        assertFalse(scan.isFirst, "a refresh keeps the tiles")
        root = File("B")
        jobs.removeFirst()()
        assertTrue(scan.isFirst, "that scan was of the project before")
        scan.request(); scan.update()
        jobs.removeFirst()()
        assertFalse(scan.isFirst)
    }

    @Test
    fun NoRequest_NoScan() {
        scan.update()
        assertEquals(0, jobs.size)
    }

    @Test
    fun ARequestDuringAScan_RunsOneMoreAfterIt() {
        scan.request(); scan.update()
        scan.request(); scan.update()
        assertEquals(1, jobs.size, "waits for the running scan")
        jobs.removeFirst()()
        scan.update()
        assertEquals(1, jobs.size, "then scans again")
        jobs.removeFirst()()
        assertEquals(2, builds)
    }
}
