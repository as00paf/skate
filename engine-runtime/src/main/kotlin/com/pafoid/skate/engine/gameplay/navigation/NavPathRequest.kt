package com.pafoid.skate.engine.gameplay.navigation

class NavPathRequest internal constructor(internal val query: NavPathQuery?) {
    val done: Boolean get() = query?.done ?: true
    val path: NavPath get() = query?.result ?: NO_PATH
}
