package com.pafoid.skate.engine.animation

/** A named moment of a clip, in clip seconds: gameplay times itself by it, and it is sent as an event when it plays. */
data class ClipMark(val time: Float, val name: String)

/** Null when no mark has this name; the first one when several do. */
fun List<ClipMark>.timeOf(name: String): Float? = firstOrNull { it.name == name }?.time
