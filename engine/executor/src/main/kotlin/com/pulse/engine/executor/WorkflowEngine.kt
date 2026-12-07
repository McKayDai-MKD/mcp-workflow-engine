package com.pulse.engine.executor

import com.pulse.engine.model.*
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class WorkflowEngine(
    private val nodeDispatcher: NodeDispatcher
) {
    private val logger = LoggerFactory.getLogger(WorkflowEngine::class.java)

    fun executeNode(
        instance: WorkflowInstance,
        definition: WorkflowDefinition,
        nodeId: String
    ): EngineStepResult {
        val node = definition.nodes.find { it.id == nodeId }
            ?: return EngineStepResult.NoMoreNodes

        val handler = nodeDispatcher.getHandler(node.type)
            ?: return EngineStepResult.Failed("No handler for node type: ${node.type}", nodeId, emptyMap())

        val context = instance.context.toMutableMap()

        logger.info("Executing node: ${node.label} (${node.id}, type=${node.type})")

        return try {
            val result = handler.execute(node.config, context).block()
            if (result == null) {
                EngineStepResult.Failed("Handler returned null", nodeId, emptyMap())
            } else if (result.suspend) {
                EngineStepResult.Suspended(
                    output = result.output,
                    currentNodeId = nodeId,
                    resumeAfterSeconds = result.resumeAfterSeconds,
                    resumeInput = result.resumeInput,
                    subWorkflowKey = result.subWorkflowKey
                )
            } else if (result.error != null) {
                EngineStepResult.Failed(error = result.error!!, nodeId = nodeId, output = result.output)
            } else {
                val nextNodes = findNextNodes(definition, nodeId, result.next)
                EngineStepResult.Advanced(output = result.output, nextNodeIds = nextNodes)
            }
        } catch (e: Exception) {
            logger.error("Node execution failed: ${node.id}", e)
            EngineStepResult.Failed(error = e.message ?: "Unknown error", nodeId = nodeId, output = emptyMap())
        }
    }

    fun findNextNodes(definition: WorkflowDefinition, currentNodeId: String, nextLabel: String): List<String> {
        val node = definition.nodes.find { it.id == currentNodeId }
        val outgoingEdges = definition.edges.filter { it.source == currentNodeId }
        if (outgoingEdges.isEmpty()) return emptyList()

        // parallel: fan out to all branches
        if (node?.type == "parallel") {
            return outgoingEdges.map { it.target }
        }

        val matchedEdge = outgoingEdges.find { it.condition == nextLabel || it.label == nextLabel }
            // fallback 1: 无 condition 且无 label 的边
            ?: outgoingEdges.firstOrNull { it.condition == null && it.label == null }
            // fallback 2: 只有一条出边时，直接走它（处理 resume 等 label 不匹配 default 的情况）
            ?: outgoingEdges.singleOrNull()

        return if (matchedEdge != null) listOf(matchedEdge.target) else emptyList()
    }

    fun isJoinNode(definition: WorkflowDefinition, nodeId: String): Boolean {
        return definition.nodes.find { it.id == nodeId }?.type == "join"
    }

    fun compensateNode(definition: WorkflowDefinition, nodeId: String, context: MutableMap<String, Any?>): Mono<Void> {
        val node = definition.nodes.find { it.id == nodeId } ?: return Mono.empty()
        val handler = nodeDispatcher.getHandler(node.type) ?: return Mono.empty()
        return handler.compensate(node.config, context)
    }

    fun getStartNode(definition: WorkflowDefinition): String {
        return definition.nodes.find { it.type == "start" }?.id
            ?: definition.nodes.first().id
    }
}

sealed class EngineStepResult {
    data class Advanced(
        val output: Map<String, Any?>,
        val nextNodeIds: List<String>
    ) : EngineStepResult()

    data class Suspended(
        val output: Map<String, Any?>,
        val currentNodeId: String,
        val resumeAfterSeconds: Long? = null,
        val resumeInput: Map<String, Any?>? = null,
        val subWorkflowKey: String? = null
    ) : EngineStepResult()

    data class Failed(
        val error: String,
        val nodeId: String,
        val output: Map<String, Any?>
    ) : EngineStepResult()

    data object NoMoreNodes : EngineStepResult()
}
