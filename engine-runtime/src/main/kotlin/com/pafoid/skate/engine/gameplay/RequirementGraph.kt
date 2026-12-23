package com.pafoid.skate.engine.gameplay

/** True when following [next] from any of [ids] comes back to an id already on the way. */
internal fun hasRequirementCycle(ids: Iterable<String>, next: (String) -> List<String>): Boolean {
    val done = HashSet<String>()
    val path = HashSet<String>()
    fun visit(id: String): Boolean {
        val cyclic = id in path || (id !in done && path.add(id) && next(id).any { visit(it) })
        path.remove(id)
        done.add(id)
        return cyclic
    }
    return ids.any { visit(it) }
}
