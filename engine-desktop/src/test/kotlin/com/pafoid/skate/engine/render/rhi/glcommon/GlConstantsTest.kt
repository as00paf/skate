package com.pafoid.skate.engine.render.rhi.glcommon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.opengl.EXTTextureFilterAnisotropic
import org.lwjgl.opengl.GL33
import java.lang.reflect.Modifier

/** Every [Gl] value is the desktop GL 3.3 core number, which is what both backends rely on. */
class GlConstantsTest {
    /** Desktop names that differ from [Gl]'s, where GL ES spells them like an extension. */
    private val desktopNames = mapOf(
        "MAX_TEXTURE_MAX_ANISOTROPY" to EXTTextureFilterAnisotropic::class.java,
        "TEXTURE_MAX_ANISOTROPY" to EXTTextureFilterAnisotropic::class.java,
    )

    @Test
    fun EveryGlValue_MatchesLwjglsGl33Constant() {
        val fields = Gl::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
        assertTrue(fields.size > 90, "read ${fields.size} constants")
        val mismatches = fields.mapNotNull { field ->
            val name = field.name
            val holder = desktopNames[name] ?: GL33::class.java
            val glName = if (holder == GL33::class.java) "GL_$name" else "GL_${name}_EXT"
            val expected = runCatching { holder.getField(glName).getInt(null) }.getOrNull()
            val actual = field.getInt(null)
            if (expected == actual) null else "$name = $actual, LWJGL $glName = $expected"
        }
        assertEquals(emptyList<String>(), mismatches)
    }
}
