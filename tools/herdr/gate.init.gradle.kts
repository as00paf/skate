val gatePrefix: String? = gradle.startParameter.projectProperties["skate.gate"]
val gatedTasks = setOf("testGpu", "run", "runGame")
val giveUpAfterMs = 4 * 3600 * 1000L

if (gatePrefix != null) {
    allprojects {
        tasks.named { it in gatedTasks }.configureEach {
            if (name == "testGpu") {
                mustRunAfter(rootProject.allprojects.map { p -> p.tasks.named { it == "testClasses" } })
            }
            doFirst {
                val started = System.currentTimeMillis()
                File("$gatePrefix.ready").writeText(path)
                while (!File("$gatePrefix.go").exists()) {
                    if (File("$gatePrefix.cancelled").exists()) throw GradleException("[gate] $path: the job was stopped")
                    if (System.currentTimeMillis() - started > giveUpAfterMs) throw GradleException("[gate] $path: no turn")
                    Thread.sleep(200)
                }
                logger.lifecycle("[gate] $path starts after ${(System.currentTimeMillis() - started) / 1000} s in line")
            }
        }
    }
}
