package com.victorhugosz.lrr.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ResponseModeTest {
    @Test
    fun eachModeHasItsOwnInstructionAndUnknownValuesUseAutomatic() {
        assertEquals(4, ResponseMode.entries.size)
        assertNotEquals(ResponseMode.FAST.systemInstruction, ResponseMode.RESEARCH.systemInstruction)
        assertEquals(ResponseMode.AUTO, ResponseMode.fromKey("unrecognized"))
    }
}
