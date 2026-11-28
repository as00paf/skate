package com.pafoid.skate.engine.input

/**
 * Marks a component `String` field that holds the **id** of an input action (INP-12), e.g. the action that advances
 * a camera cycle. The generic inspector shows such fields as a text field plus a dropdown of the actions the
 * [ActionMap] knows (code and project actions), and flags an id it does not know. Runtime code reads the id with the
 * usual `InputReader` calls; an empty value means "no action".
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class InputActionRef
