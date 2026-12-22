package com.pafoid.skate.testing

import org.opentest4j.AssertionFailedError
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

@OptIn(ExperimentalContracts::class)
fun <T : Any> T?.orFail(): T {
    contract { returns() implies (this@orFail != null) }
    return this ?: throw AssertionFailedError("expected a value but it is null")
}
