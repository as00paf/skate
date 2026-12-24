val gatePrefix: String? = gradle.startParameter.projectProperties["skate.gate"]
val gatedTasks = setOf("testGpu", "run", "runGame")
val giveUpAfterMs = 4 * 3600 * 1000L

if (gatePrefix != null) {
    allprojects {
        tasks.named { it in gatedTasks }.configureEach {
            if (name == "testGpu") {
                mustRunAfter(rootProject.allprojects.map { p -> p.tasks.named { it == "testClasses" } })
            }
            (this as? Test)?.addTestListener(object : TestListener {
                private fun line(vararg parts: Any?) = File("$gatePrefix.classes")
                    .appendText(parts.joinToString("\t") { "$it".lineSequence().first().replace('\t', ' ') } + "\n")

                private fun isClass(suite: TestDescriptor) = suite.className != null && suite.name == suite.className

                override fun beforeSuite(suite: TestDescriptor) {
                    if (isClass(suite)) line("start", suite.className)
                }

                override fun afterSuite(suite: TestDescriptor, result: TestResult) {
                    if (isClass(suite)) line("class", suite.className, result.testCount, result.failedTestCount,
                        result.skippedTestCount, result.endTime - result.startTime)
                }

                override fun beforeTest(test: TestDescriptor) = Unit

                override fun afterTest(test: TestDescriptor, result: TestResult) {
                    if (result.resultType == TestResult.ResultType.FAILURE)
                        line("failed", "${test.className} > ${test.name}", result.exception?.message ?: "${result.exception}")
                }
            })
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
