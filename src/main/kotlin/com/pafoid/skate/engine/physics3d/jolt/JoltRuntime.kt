package com.pafoid.skate.engine.physics3d.jolt

import com.github.stephengold.joltjni.Jolt
import com.github.stephengold.joltjni.JoltPhysicsObject
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.physics3d.native.NativeLibrarySpec

/**
 * One-time, process-wide Jolt setup: loads the jolt-jni native, then registers Jolt's allocator, callbacks, factory and
 * types. Worlds ([JoltPhysics3D]) are created only after [ensureLoaded] returned true.
 */
internal object JoltRuntime {
    private val bootstrap = JoltBootstrap(JoltBootstrap.Steps.REAL)

    /** Why the last [ensureLoaded] failed, or null. */
    val failure: String? get() = bootstrap.failure

    /** Loads and initialises Jolt once; returns false (see [failure]) when the native is missing or broken. */
    fun ensureLoaded(loader: NativeLibraryLoader = NativeLibraryLoader(spec = NativeLibrarySpec.JOLT)): Boolean =
        bootstrap.ensureLoaded {
            if (loader.loadNativeLibrary()) null else NativeLibraryLoader.failureOf(NativeLibrarySpec.JOLT.name).orEmpty()
        }
}

/**
 * Jolt's initialisation as idempotent, thread-safe steps (PHY-42). Each step runs once per process: a call after a
 * failure resumes at the step that failed, so a retry never repeats a step that must not run twice (a second
 * [Steps.newFactory] returns false while the first factory exists, which made one early failure permanent).
 */
internal class JoltBootstrap(private val steps: Steps) {
    /** The native calls, replaceable in tests. */
    interface Steps {
        fun installCallbacks()
        fun newFactory(): Boolean
        fun registerTypes()
        fun startCleaner()

        object REAL : Steps {
            override fun installCallbacks() {
                Jolt.registerDefaultAllocator()
                Jolt.installDefaultAssertCallback()
                Jolt.installDefaultTraceCallback()
            }

            override fun newFactory(): Boolean = Jolt.newFactory()
            override fun registerTypes() = Jolt.registerTypes()

            // Safety net: frees native objects the backend forgot to close once they are garbage collected
            override fun startCleaner() = JoltPhysicsObject.startCleaner()
        }
    }

    @Volatile
    private var ready = false
    private var nativeLoaded = false
    private var callbacksInstalled = false
    private var factoryCreated = false
    private var typesRegistered = false

    @Volatile
    var failure: String? = null
        private set

    /** [loadNative] returns null once the native is loaded, else why not. Returns true when Jolt is ready. */
    @Synchronized
    fun ensureLoaded(loadNative: () -> String?): Boolean {
        if (ready) return true
        failure = null
        try {
            if (!nativeLoaded) {
                loadNative()?.let {
                    failure = "jolt-jni native library could not be loaded" + if (it.isBlank()) "" else ": $it"
                    return false
                }
                nativeLoaded = true
            }
            if (!callbacksInstalled) {
                steps.installCallbacks()
                callbacksInstalled = true
            }
            if (!factoryCreated) {
                if (!steps.newFactory()) {
                    failure = "Jolt factory could not be created"
                    return false
                }
                factoryCreated = true
            }
            if (!typesRegistered) {
                steps.registerTypes()
                typesRegistered = true
            }
            steps.startCleaner()
            ready = true
        } catch (e: Throwable) {
            failure = "Jolt initialisation failed: ${e.message ?: e::class.simpleName}"
        }
        return ready
    }
}
