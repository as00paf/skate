package com.pafoid.skate.engine.scripting.host

import java.io.File

/**
 * The project's game module as Kotlin scripts see it: [jar] joins their compile classpath, [classLoader] is the parent
 * of their classes, and [key] (the module's cache key) is part of every script cache key, so a module change recompiles.
 */
class ScriptModule(val jar: File, val key: String, val classLoader: ClassLoader)
