package com.pafoid.skate.engine.ecs.components

/**
 * Marks a component field that holds runtime state the inspector shows **read-only** (a live readout), such as a
 * network id the server assigns or a measured error. The generic inspector draws it as disabled text and never writes
 * it. Pair it with `kotlinx.serialization.Transient` when the value must not be saved in scene files.
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class Readout
