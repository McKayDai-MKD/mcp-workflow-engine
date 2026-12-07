package com.pulse.engine.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NodeResultTest {

    @Test
    fun `success result has suspend false and correct output`() {
        val result = NodeResult.success(mapOf("key" to "value"), next = "true")
        assertEquals(mapOf("key" to "value"), result.output)
        assertEquals("true", result.next)
        assertFalse(result.suspend)
        assertEquals(null, result.error)
    }

    @Test
    fun `suspend result has suspend true`() {
        val result = NodeResult.suspend()
        assertTrue(result.suspend)
        assertEquals("default", result.next)
    }

    @Test
    fun `suspend result carries delay and resume input`() {
        val result = NodeResult.suspend(
            delaySeconds = 60,
            resumeInput = mapOf("action" to "timeout", "timeout" to true)
        )
        assertTrue(result.suspend)
        assertEquals(60L, result.resumeAfterSeconds)
        assertEquals(mapOf("action" to "timeout", "timeout" to true), result.resumeInput)
    }

    @Test
    fun `suspend result defaults resume fields to null`() {
        val result = NodeResult.suspend()
        assertEquals(null, result.resumeAfterSeconds)
        assertEquals(null, result.resumeInput)
    }

    @Test
    fun `failed result has error message`() {
        val result = NodeResult.failed("something went wrong")
        assertEquals("something went wrong", result.error)
    }
}
