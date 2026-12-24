package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.assets.serialization.Serializer
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class GameObjectTagTest {
    private val scene = Scene("s")
    private val a = GameObject("a").also { it.tag = "enemy" }
    private val b = GameObject("b").also { it.tag = "enemy" }
    private val c = GameObject("c")

    init {
        scene.addChild(a); a.addChild(b); scene.addChild(c)
    }

    @Test
    fun Tag_FindByTagIncludesNestedInPreOrder() {
        assertEquals(listOf(a, b), scene.findByTag("enemy"))
        assertEquals(a, scene.findFirstByTag("enemy"))
        assertEquals(emptyList(), scene.findByTag("none"))
    }

    @Test
    fun Tag_SurvivesSerialization() {
        val serializer = Serializer()
        assertEquals("enemy", serializer.decode<GameObject>(serializer.encode(b)).tag)
    }

    @Test
    fun Scene_OldFileWithObjectLayersLoads() {
        val old = """{"name":"s","layer":0,"children":[{"name":"a","tag":"enemy","layer":3,"components":[]}]}"""
        val loaded = Serializer().decode<Scene>(old)
        assertEquals(listOf("a"), loaded.findByTag("enemy").map { it.name })
    }
}
