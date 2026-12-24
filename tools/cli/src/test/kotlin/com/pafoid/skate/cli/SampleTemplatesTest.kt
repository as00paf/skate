package com.pafoid.skate.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SampleTemplatesTest {

    @Test
    fun CliArguments_SampleDefaultsToCurrentDirectory() {
        assertEquals(CliCommand.Sample("."), CliArguments.parse(listOf("sample")))
        assertEquals(CliCommand.Sample("x"), CliArguments.parse(listOf("sample", "--dir", "x")))
    }

    @Test
    fun CliArguments_SampleNameIsValidated() {
        assertEquals(CliCommand.Sample("x", "marble-run"), CliArguments.parse(listOf("sample", "marble-run", "--dir", "x")))
        assertFailsWith<CliParseException> { CliArguments.parse(listOf("sample", "nope")) }
    }
}
