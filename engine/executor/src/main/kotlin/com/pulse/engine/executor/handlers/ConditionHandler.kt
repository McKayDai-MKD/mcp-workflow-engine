package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class ConditionHandler : NodeHandler {
    override fun nodeType() = "condition"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val expression = config["expression"] as? String ?: return Mono.just(NodeResult.failed("No expression configured"))

        return try {
            val result = evaluateExpression(expression, context)
            val next = if (result) "true" else "false"
            Mono.just(NodeResult.success(
                output = mapOf("result" to result, "evaluated_expression" to expression),
                next = next
            ))
        } catch (e: Exception) {
            Mono.just(NodeResult.failed("Expression evaluation failed: ${e.message}"))
        }
    }

    private fun evaluateExpression(expression: String, context: MutableMap<String, Any?>): Boolean {
        val replaced = expression.replace("context.", "")
        val parts = replaced.split(" ")
        var exp = replaced

        for ((key, value) in context) {
            val strVal = when (value) {
                is Boolean -> value.toString()
                is Number -> value.toString()
                is String -> "\"$value\""
                else -> value.toString()
            }
            exp = exp.replace(key, strVal)
        }

        return when {
            exp.contains(">") -> {
                val sides = exp.split(">").map { it.trim().replace("\"", "") }
                (sides[0].toDoubleOrNull() ?: 0.0) > (sides[1].toDoubleOrNull() ?: 0.0)
            }
            exp.contains("<") -> {
                val sides = exp.split("<").map { it.trim().replace("\"", "") }
                (sides[0].toDoubleOrNull() ?: 0.0) < (sides[1].toDoubleOrNull() ?: 0.0)
            }
            exp.contains("==") -> {
                val sides = exp.split("==").map { it.trim().replace("\"", "") }
                sides[0] == sides[1]
            }
            exp.contains("!=") -> {
                val sides = exp.split("!=").map { it.trim().replace("\"", "") }
                sides[0] != sides[1]
            }
            else -> exp.toBooleanStrictOrNull() ?: false
        }
    }
}
