package com.pafoid.skate.engine.project

import kotlinx.serialization.Serializable

/**
 * How the project exports to Android. A blank [packageId] uses `com.skate.<name>`; a blank [keystorePath] signs with
 * the SDK's debug keystore. Passwords are never stored: the export asks for them or reads them from its environment.
 */
@Serializable
data class AndroidSettings(
    val packageId: String = "",
    val keystorePath: String = "",
    val keyAlias: String = "",
) {
    val usesDebugKeystore: Boolean get() = keystorePath.isBlank()
}
