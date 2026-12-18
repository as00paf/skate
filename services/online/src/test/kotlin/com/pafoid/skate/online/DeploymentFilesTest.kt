package com.pafoid.skate.online

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Docker image and the Render Blueprint, checked without Docker: the paths the Dockerfile copies and runs exist
 * in the `installDist` output (the build stage's command, which the test task runs first), and render.yaml points at
 * this folder and holds no secret.
 */
class DeploymentFilesTest {
    private val dockerfile = File("Dockerfile").readText()
    private val installDir = File(requireNotNull(System.getProperty("online.installDir")))

    @Test
    fun Dockerfile_CopiesAndRunsTheInstallDistOutput() {
        assertTrue("RUN gradle --no-daemon --console=plain installDist" in dockerfile)
        assertTrue("COPY --from=build /src/build/install/online /app" in dockerfile)
        assertTrue("CMD [\"/app/bin/online\"]" in dockerfile)
        val script = File(installDir, "bin/online")
        assertTrue(script.isFile, "installDist made $script")
        assertTrue("-Xmx320m" in script.readText(), "the heap fits Render's 512 MB")
        val jars = File(installDir, "lib").list().orEmpty()
        assertTrue(jars.any { it.startsWith("online") }, "the service jar: ${jars.toList()}")
        assertTrue(jars.any { it.startsWith("postgresql-") })
    }

    @Test
    fun Dockerfile_UsesJava17Images() {
        assertTrue("FROM gradle:8.14-jdk17 AS build" in dockerfile)
        assertTrue("FROM eclipse-temurin:17-jre" in dockerfile)
    }

    @Test
    fun RenderYaml_PointsAtThisFolder_FreePlans_NoSecretValues() {
        val yaml = File("../../render.yaml")
        if (!yaml.isFile) return // the Docker build context holds only this folder
        val text = yaml.readText()
        assertTrue("dockerContext: ./services/online" in text)
        assertTrue("dockerfilePath: ./services/online/Dockerfile" in text)
        assertTrue("healthCheckPath: /healthz" in text)
        assertEquals(2, Regex("plan: free").findAll(text).count(), "the trial runs on the free tier")
        val adminBlock = text.substringAfter("- key: ADMIN_TOKEN").lines().drop(1).first().trim()
        assertEquals("sync: false", adminBlock, "the human types ADMIN_TOKEN in the dashboard")
        val valueLine = Regex("""^\s*value:\s*(.+)$""", RegexOption.MULTILINE)
        val literalValues = valueLine.findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("CF-Connecting-IP", "\"1\""),
            literalValues,
            "the only literal values are CLIENT_IP_HEADER and TRUSTED_PROXY_HOPS (checked on the live service)",
        )
    }
}
