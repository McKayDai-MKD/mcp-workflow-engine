package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class ContentTransformHandler : NodeHandler {
    private val mapper = jacksonObjectMapper()

    override fun nodeType() = "content-transform"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        @Suppress("UNCHECKED_CAST")
        val mappings = config["mappings"] as? List<Map<String, Any?>> ?: emptyList()
        val transformed = mutableMapOf<String, Any?>()

        for (mapping in mappings) {
            val from = mapping["from"] as? String ?: continue
            val to = mapping["to"] as? String ?: continue
            val raw = context[from]
            val value = when {
                raw != null -> applyTransform(raw, mapping["transform"] as? String)
                mapping.containsKey("default") -> mapping["default"]
                else -> null
            }
            transformed[to] = value
        }

        context.putAll(transformed)
        return Mono.just(NodeResult.success(output = transformed))
    }

    private fun applyTransform(value: Any?, transform: String?): Any? {
        return when (transform) {
            "string" -> value.toString()
            "number" -> when (value) {
                is Number -> value
                is String -> value.toDoubleOrNull()?.let { if (it % 1.0 == 0.0) it.toInt() else it } ?: value
                else -> value
            }
            "boolean" -> when (value) {
                is Boolean -> value
                is String -> value.equals("true", ignoreCase = true)
                else -> value
            }
            "json" -> when (value) {
                is String -> mapper.readValue(value, Any::class.java)
                else -> mapper.writeValueAsString(value)
            }
            else -> value
        }
    }
}
