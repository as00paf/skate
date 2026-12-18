package com.pafoid.skate.engine.net.online

import java.io.File

/** The service's golden JSON bodies (services/online/src/test/resources/api), found above the working folder. */
object ApiFixtures {
    fun read(name: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val f = File(dir, "services/online/src/test/resources/api/$name")
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("fixture $name not found above ${System.getProperty("user.dir")}")
    }
}
