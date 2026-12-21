package com.pafoid.skate.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

class EulerRoundTripGuardTest {

    private val root = MainSources.repo.absoluteFile.toPath().normalize()
    private val baselineFile = root.resolve("config/euler-round-trip-baseline.txt")

    private fun currentCounts(): Map<String, Int> = MainSources.kotlinRoots
        .flatMap { SourceIndex.kotlinFiles(it, setOf("build")) }
        .associate { f -> relative(f) to eulerReads(SourceIndex.code(f)) }
        .filterValues { it > 0 }.toSortedMap()

    private fun relative(f: File): String = root.relativize(f.absoluteFile.toPath().normalize()).toString()
        .replace('\\', '/')

    private fun loadBaseline(): Map<String, Int> {
        if (!baselineFile.isRegularFile()) return emptyMap()
        return baselineFile.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { it.substringBeforeLast(' ') to it.substringAfterLast(' ').trim().toInt() }
    }

    @Test
    fun EulerRoundTrip_NoFileGainsOne() {
        val current = currentCounts()
        if (System.getenv("SKATE_EULER_BASELINE_UPDATE") != null) {
            val rows = current.filterKeys { it !in ALLOWED }.entries
                .joinToString("\n", postfix = "\n") { "${it.key} ${it.value}" }
            Files.writeString(baselineFile, HEADER + rows)
            return
        }
        assertTrue(LIVE_PROBES.all { (current[it] ?: 0) > 0 },
            "the getEulerAngles* scan does not see the allowlisted Bvh/JointMotors uses: the guard is not live")
        val offenders = offenders(current, loadBaseline())
        assertTrue(
            offenders.isEmpty(),
            "ECS-69: engine code must not round-trip a quaternion through Euler angles. Use Transform.orientation, " +
                "setOrientation, rotate or rotateWorld; EulerMath is the only place Euler is derived:\n" +
                offenders.joinToString("\n"),
        )
    }

    @Test
    fun EulerRoundTrip_PlantedUseFails() {
        val planted = "val e = q.getEulerAnglesXYZ(Vector3f())\n" +
            "// q.getEulerAnglesZYX(e)\nval s = \"getEulerAnglesYXZ\"\n"
        val current = mapOf("engine-runtime/src/main/kotlin/Planted.kt" to eulerReads(scanKotlinSource(planted).code))
        assertEquals(1, current.values.single())
        assertEquals(1, offenders(current, emptyMap()).size)
        assertEquals(0, offenders(current, current).size)
    }

    private fun offenders(current: Map<String, Int>, baseline: Map<String, Int>): List<String> = current
        .filterKeys { it !in ALLOWED }
        .filter { (file, n) -> n > (baseline[file] ?: 0) }
        .map { (file, n) -> "$file: $n getEulerAngles* calls, baseline ${baseline[file] ?: 0}" }

    private fun eulerReads(code: String): Int = EULER_READ.findAll(code).count()

    private companion object {
        val EULER_READ = Regex("""\bgetEulerAngles\w*""")
        private const val RUNTIME = "engine-runtime/src/main/kotlin/com/pafoid/skate/engine"

        val LIVE_PROBES = setOf(
            "$RUNTIME/animation/mocap/Bvh.kt",
            "$RUNTIME/physics3d/constraints/JointMotors.kt",
        )

        val ALLOWED = LIVE_PROBES + setOf(
            "$RUNTIME/utils/EulerMath.kt",
            "$RUNTIME/ecs/components/Transform.kt",
        )

        const val HEADER = "# ECS-69 ratchet (QA-82): per file, getEulerAngles* calls in product code outside " +
            "EulerMath, Transform, Bvh and JointMotors.\n" +
            "# Counts may only shrink; each domain slice (ECS-78, PHY-82, ANI-71, GPL-110, EDT-273, SCR-65, " +
            "NET-38, REN-129) deletes its rows.\n"
    }
}
