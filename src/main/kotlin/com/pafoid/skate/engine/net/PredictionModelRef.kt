package com.pafoid.skate.engine.net

/**
 * Marks a component `String` field that holds the **id** of a [PredictionModel] registered in [PredictionModels]
 * (NET-09). The generic inspector shows such fields as a text field plus a dropdown of the registered ids, and flags an
 * id that is not registered. An empty value means "no model".
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class PredictionModelRef
