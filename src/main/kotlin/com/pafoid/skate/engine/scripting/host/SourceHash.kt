package com.pafoid.skate.engine.scripting.host

import java.security.MessageDigest

internal fun sha256Hex(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
