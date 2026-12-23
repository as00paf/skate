package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.lwjgl.BufferUtils

interface ScanProbeEntry

abstract class ScanProbeBase : ScanProbeEntry

class ScanProbeGame : ScanProbeBase() {
    val helper: ScanProbeEntry = object : ScanProbeEntry {}
}

class ScanProbeBackend {
    fun bufferType(): Class<*> = BufferUtils::class.java
}

class ScanProbeLiteral {
    fun text(): String = "org/lwjgl/BufferUtils"
}

class ModuleClassScanTest {

    private fun info(type: Class<*>): ModuleClassInfo =
        ModuleClassScan.read(
            type.getResourceAsStream("/" + type.name.replace('.', '/') + ".class").orFail().readBytes(),
        )

    private val anonymous: Class<*> get() = ScanProbeGame().helper.javaClass

    @Test
    fun Read_ClassFile_GivesNameSuperAndInterfaces() {
        val base = info(ScanProbeBase::class.java)

        assertEquals("com/pafoid/skate/engine/scripting/modules/ScanProbeBase", base.name)
        assertEquals("java/lang/Object", base.superName)
        assertEquals(listOf("com/pafoid/skate/engine/scripting/modules/ScanProbeEntry"), base.interfaces)
        assertTrue(base.isAbstract)
    }

    @Test
    fun EntryPoints_ConcreteNamedClassThroughModuleSuperclass_IsTheOnlyEntry() {
        val classes = listOf(ScanProbeEntry::class.java, ScanProbeBase::class.java, ScanProbeGame::class.java, anonymous).map(::info)

        val entries = ModuleClassScan.entryPoints(classes, "com/pafoid/skate/engine/scripting/modules/ScanProbeEntry")

        assertEquals(listOf("com/pafoid/skate/engine/scripting/modules/ScanProbeGame"), entries.map { it.name })
    }

    @Test
    fun ForbiddenReferences_ClassConstant_IsReportedButStringLiteralIsNot() {
        val classes = listOf(ScanProbeBackend::class.java, ScanProbeLiteral::class.java).map(::info)

        val found = ModuleClassScan.forbiddenReferences(classes, FORBIDDEN_MODULE_PACKAGES)

        assertEquals(mapOf("com/pafoid/skate/engine/scripting/modules/ScanProbeBackend" to listOf("org/lwjgl/")), found)
    }
}
