val runJob: String? = gradle.startParameter.projectProperties["skate.run.job"]

if (runJob != null) {
    allprojects {
        tasks.withType<JavaExec>().matching { it.name == "run" || it.name == "runGame" }.configureEach {
            jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dskate.run.job=$runJob") })
        }
    }
}
