package com.pafoid.skate.engine.ecs.components

/** Marks a component `String` field that may hold several lines: the generic inspector gives it a multi-line box. */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class MultilineText
