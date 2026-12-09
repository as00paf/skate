package com.pafoid.skate.engine.gameplay.navigation

/** A path search queued on `NavigationSystem`; [path] is valid once [done]. */
class NavPathRequest internal constructor(internal val query: NavPathQuery?) {
    val done: Boolean get() = query?.done ?: true
    val path: NavPath get() = query?.result ?: NO_PATH
}
