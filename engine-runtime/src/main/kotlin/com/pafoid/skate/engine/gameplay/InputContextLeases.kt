package com.pafoid.skate.engine.gameplay

import com.pafoid.skate.engine.input.ContextHandle
import com.pafoid.skate.engine.input.InputContextStack

/** The engine calls [releaseAll] and [retainOnly], so a context never outlives the character that asked for it. */
class InputContextLeases(private val stack: InputContextStack) {

    private class Lease(val requests: List<InputContextRequest>, val handles: List<ContextHandle>)

    private val leases = HashMap<Any, Lease>()

    val owners: Set<Any> get() = leases.keys

    fun hold(owner: Any, requests: List<InputContextRequest>) {
        val current = leases[owner]
        if (current?.requests == requests) return
        current?.handles?.forEach(stack::pop)
        if (requests.isEmpty()) {
            leases.remove(owner)
            return
        }
        val tag = "character:${System.identityHashCode(owner)}"
        leases[owner] = Lease(requests, requests.map { stack.push(it.context, it.priority, it.blocking, tag) })
    }

    fun release(owner: Any) = hold(owner, emptyList())

    fun retainOnly(owners: Set<Any>) {
        leases.keys.filter { it !in owners }.forEach(::release)
    }

    fun releaseAll() = leases.keys.toList().forEach(::release)
}
