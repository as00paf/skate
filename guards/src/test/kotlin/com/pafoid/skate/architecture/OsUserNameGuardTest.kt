package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OsUserNameGuardTest {

    private val readsOsUser = Regex(
        """user\.name|\bUSERNAME\b|COMPUTERNAME|HOSTNAME|getLocalHost|canonicalHostName|getenv\(\s*"(USER|LOGNAME)"""",
    )

    @Test
    fun OsUserName_TheEngineNeverReadsTheUserOrComputerName() {
        val files = MainSources.texts("engine") + MainSources.texts("android")
        assertTrue(files.size > 100, "the scan found no engine sources: the guard is not live")
        val offenders = files.flatMap { (file, text) ->
            text.lines().withIndex().filter { (_, line) -> readsOsUser.containsMatchIn(line) }
                .map { "${file.path}:${it.index + 1}" }
        }
        assertTrue(offenders.isEmpty(), "A game may send these to other players or a service:\n" +
            offenders.joinToString("\n"))
    }

    @Test
    fun OsUserName_ThePatternFindsTheKnownReads() {
        val reads = listOf(
            "System.getProperty(\"user.name\")",
            "System.getenv(\"USERNAME\")",
            "System.getenv(\"USER\")",
            "InetAddress.getLocalHost()",
        )
        assertEquals(reads, reads.filter(readsOsUser::containsMatchIn))
    }
}
