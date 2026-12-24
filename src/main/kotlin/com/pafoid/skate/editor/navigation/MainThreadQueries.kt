package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

class MainThreadQueries(private val target: ScenePhysicsQueries) : ScenePhysicsQueries {

    private class Request(val run: () -> Any?) {
        val result = CompletableFuture<Any?>()
    }

    private val queue = LinkedBlockingQueue<Request>()

    @Volatile
    var cancelled: Boolean = false
        private set

    private val rays = AtomicInteger()

    val raycastAllCount: Int get() = rays.get()

    fun serve(budgetNanos: Long, idleNanos: Long = DEFAULT_IDLE_NANOS): Int {
        val end = System.nanoTime() + budgetNanos
        var served = 0
        while (true) {
            val request = next(minOf(end, System.nanoTime() + idleNanos)) ?: break
            if (cancelled) {
                request.result.completeExceptionally(CancellationException())
                continue
            }
            try {
                request.result.complete(request.run())
            } catch (e: Throwable) {
                request.result.completeExceptionally(e)
            }
            served++
            if (System.nanoTime() >= end) break
        }
        return served
    }

    fun cancel() {
        cancelled = true
        while (true) queue.poll()?.result?.completeExceptionally(CancellationException()) ?: break
    }

    private fun next(deadline: Long): Request? {
        while (true) {
            queue.poll()?.let { return it }
            if (System.nanoTime() >= deadline) return null
            // A timed wait can sleep a whole timer tick on Windows
            Thread.onSpinWait()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> call(block: () -> T): T {
        if (cancelled) throw CancellationException()
        val request = Request(block)
        queue.put(request)
        if (cancelled) cancel()
        try {
            return request.result.get() as T
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
        val a = Vector3f(from)
        val b = Vector3f(to)
        return call { target.raycast(a, b, layerMask, excludeBody) }
    }

    override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): List<PhysicsHit> {
        val a = Vector3f(from)
        val b = Vector3f(to)
        return call { target.raycastAll(a, b, layerMask, excludeBody) }.also { rays.incrementAndGet() }
    }

    override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
        val a = Vector3f(from)
        val b = Vector3f(to)
        return call { target.shapeCast(shape, a, b, layerMask, excludeBody) }
    }

    override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?): List<GameObject> {
        val p = Vector3f(position)
        val r = Quaternionf(rotation)
        return call { target.overlap(shape, p, r, layerMask, excludeBody) }
    }

    companion object {
        const val DEFAULT_IDLE_NANOS = 300_000L
    }
}
