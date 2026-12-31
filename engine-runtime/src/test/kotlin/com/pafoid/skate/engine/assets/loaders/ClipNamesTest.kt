package com.pafoid.skate.engine.assets.loaders

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ClipNamesTest {
    @Test
    fun ClipNames_KeepTheFilesOwnNames_ButAreNeverBlankOrTwice() {
        assertEquals(listOf("running"), clipNames("Assets/running.fbx", listOf("mixamo.com")))
        assertEquals(listOf("wave", "kid", "wave 2"), clipNames("Assets/kid.glb", listOf("wave", " ", "wave")))
    }
}
