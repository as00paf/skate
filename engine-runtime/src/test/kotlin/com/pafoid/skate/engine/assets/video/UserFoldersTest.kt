package com.pafoid.skate.engine.assets.video

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UserFoldersTest {
    private fun env(vararg entries: Pair<String, String>): (String) -> String? = mapOf(*entries)::get

    @Test
    fun Videos_FollowEachPlatform() {
        assertEquals(File("U/Videos"), userVideosDirectory(env("USERPROFILE" to "U"), "Windows 11", "H"))
        assertEquals(File("H/Videos"), userVideosDirectory(env(), "Windows 11", "H"))
        assertEquals(File("H/Movies"), userVideosDirectory(env("XDG_VIDEOS_DIR" to "X"), "Mac OS X", "H"))
        assertEquals(File("X"), userVideosDirectory(env("XDG_VIDEOS_DIR" to "X"), "Linux", "H"))
        assertEquals(File("H/Videos"), userVideosDirectory(env("XDG_VIDEOS_DIR" to " "), "Linux", "H"))
    }

    @Test
    fun ReplayFolder_FallsBackToVideos_WhenThePathCannotExistHere(@TempDir dir: File) {
        val videos = File(dir, "Videos")
        fun folder(chosen: String) = replayVideosDirectory(chosen, videos)
        assertEquals(videos, folder(" "))
        assertEquals(File(videos, "Clips"), folder("Clips"))
        assertEquals(File(dir, "New/Clips"), folder(File(dir, "New/Clips").path))
        assertEquals(videos, folder("../Elsewhere"))
        assertEquals(videos, folder("\\\\no-such-server\\share"))
        val missingDrive = ('A'..'Z').firstOrNull { !File("$it:/").exists() }
        missingDrive?.let { assertEquals(videos, folder("$it:/Clips")) }
    }

    @Test
    fun Cache_FollowsEachPlatform_WithASafeGameName() {
        assertEquals(File("L/a b/Cache"), gameCacheDirectory("a:b", env("LOCALAPPDATA" to "L"), "Windows 11", "H"))
        assertEquals(File("H/AppData/Local/Game/Cache"), gameCacheDirectory("..", env(), "Windows 11", "H"))
        assertEquals(File("H/Library/Caches/a"), gameCacheDirectory("a", env(), "Mac OS X", "H"))
        assertEquals(File("C/a"), gameCacheDirectory("a", env("XDG_CACHE_HOME" to "C"), "Linux", "H"))
        assertEquals(File("H/.cache/a"), gameCacheDirectory("a", env(), "Linux", "H"))
    }
}
