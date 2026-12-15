package com.pafoid.skate.engine.scripting.host

/** Script and project-code compiles share the embedded compiler's static state, so they never run at the same time. */
internal object EmbeddedKotlinCompiler {
    val lock = Any()
}
