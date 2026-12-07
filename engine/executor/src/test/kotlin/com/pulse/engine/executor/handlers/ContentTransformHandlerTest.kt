package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class ContentTransformHandlerTest {
    @Test
    fun `content transform copies fields by mapping`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("source_field" to "hello", "other" to 42)
        val mappings = listOf(
            mapOf("from" to "source_field", "to" to "target_field"),
            mapOf("from" to "other", "to" to "other_copy")
        )
        val result = handler.execute(mapOf("mappings" to mappings), context).block()

        assertNotNull(result)
        assertFalse(result!!.suspend)
        assertEquals("hello", result.output["target_field"])
        assertEquals(42, result.output["other_copy"])
        assertEquals("hello", context["target_field"])
    }

    @Test
    fun `content transform with empty mappings returns empty output`() {
        val handler = ContentTransformHandler()
        val result = handler.execute(emptyMap(), mutableMapOf()).block()

        assertNotNull(result)
        assertTrue(result!!.output.isEmpty())
    }

    @Test
    fun `content transform applies string transform`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("count" to 42)
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "count", "to" to "count_str", "transform" to "string")
        )), context).block()

        assertNotNull(result)
        assertEquals("42", result!!.output["count_str"])
    }

    @Test
    fun `content transform applies number transform`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("int_str" to "42", "float_str" to "3.14")
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "int_str", "to" to "n1", "transform" to "number"),
            mapOf("from" to "float_str", "to" to "n2", "transform" to "number")
        )), context).block()

        assertNotNull(result)
        assertEquals(42, result!!.output["n1"])
        assertEquals(3.14, result.output["n2"])
    }

    @Test
    fun `content transform applies boolean transform`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("a" to "true", "b" to "False")
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "a", "to" to "x", "transform" to "boolean"),
            mapOf("from" to "b", "to" to "y", "transform" to "boolean")
        )), context).block()

        assertNotNull(result)
        assertEquals(true, result!!.output["x"])
        assertEquals(false, result.output["y"])
    }

    @Test
    fun `content transform applies json transform parsing string`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("raw" to "{\"a\":1}")
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "raw", "to" to "parsed", "transform" to "json")
        )), context).block()

        assertNotNull(result)
        assertEquals(mapOf("a" to 1), result!!.output["parsed"])
    }

    @Test
    fun `content transform applies json transform serializing object`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("obj" to mapOf("a" to 1))
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "obj", "to" to "json_str", "transform" to "json")
        )), context).block()

        assertNotNull(result)
        assertEquals("{\"a\":1}", result!!.output["json_str"])
    }

    @Test
    fun `content transform applies default when field missing`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("present" to "x")
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "missing", "to" to "out", "default" to "fallback")
        )), context).block()

        assertNotNull(result)
        assertEquals("fallback", result!!.output["out"])
    }

    @Test
    fun `content transform applies default when field null`() {
        val handler = ContentTransformHandler()
        val context = mutableMapOf<String, Any?>("present" to null)
        val result = handler.execute(mapOf("mappings" to listOf(
            mapOf("from" to "present", "to" to "out", "default" to "fallback")
        )), context).block()

        assertNotNull(result)
        assertEquals("fallback", result!!.output["out"])
    }
}
