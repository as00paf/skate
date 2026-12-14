package com.pafoid.skate.editor.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RecentProjectsPruneTest {
    @Test
    fun WithoutMissingRecentProjects_KeepsOnlyExistingOnes_InOrder() {
        val settings = EditorSettings(recentProjects = listOf("a", "gone", "b", "also-gone"))
        val pruned = settings.withoutMissingRecentProjects { it in setOf("a", "b") }
        assertEquals(listOf("a", "b"), pruned.recentProjects)
    }

    @Test
    fun WithoutMissingRecentProjects_DefaultCheck_DropsPathsWithNoFile() {
        val settings = EditorSettings(recentProjects = listOf("does/not/exist/P.skateproject"))
        assertEquals(emptyList<String>(), settings.withoutMissingRecentProjects().recentProjects)
    }
}
