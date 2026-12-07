package com.pulse.engine.executor

import com.pulse.engine.spi.NodeHandler
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory

@Singleton
class NodeDispatcher {
    private val logger = LoggerFactory.getLogger(NodeDispatcher::class.java)
    private val handlers = mutableMapOf<String, NodeHandler>()

    fun register(handler: NodeHandler) {
        handlers[handler.nodeType()] = handler
        logger.info("Registered NodeHandler: ${handler.nodeType()}")
    }

    fun getHandler(nodeType: String): NodeHandler? {
        return handlers[nodeType]
    }

    fun getRegisteredTypes(): Set<String> = handlers.keys.toSet()
}
