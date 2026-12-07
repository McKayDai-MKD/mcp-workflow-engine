package com.pulse.engine.executor

import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import kotlin.test.*

class NodeDispatcherTest {

    private class TestHandler(private val type: String) : NodeHandler {
        override fun nodeType() = type
        override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
            return Mono.just(NodeResult.success(mapOf("from" to type)))
        }
    }

    @Test
    fun `register and retrieve handler`() {
        val dispatcher = NodeDispatcher()
        val handler = TestHandler("start")
        dispatcher.register(handler)
        assertEquals(handler, dispatcher.getHandler("start"))
    }

    @Test
    fun `get unregistered handler returns null`() {
        val dispatcher = NodeDispatcher()
        assertNull(dispatcher.getHandler("nonexistent"))
    }

    @Test
    fun `get registered types returns all keys`() {
        val dispatcher = NodeDispatcher()
        dispatcher.register(TestHandler("start"))
        dispatcher.register(TestHandler("end"))
        dispatcher.register(TestHandler("condition"))
        val types = dispatcher.getRegisteredTypes()
        assertEquals(setOf("start", "end", "condition"), types)
    }
}
