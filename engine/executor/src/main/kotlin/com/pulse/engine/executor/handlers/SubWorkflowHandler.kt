package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class SubWorkflowHandler : NodeHandler {
    override fun nodeType() = "sub-workflow"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val workflowKey = config["workflow_key"] as? String
            ?: return Mono.just(NodeResult.failed("No workflow_key specified"))

        return Mono.just(NodeResult(
            output = mapOf("sub_workflow_key" to workflowKey),
            suspend = true,
            subWorkflowKey = workflowKey
        ))
    }
}
