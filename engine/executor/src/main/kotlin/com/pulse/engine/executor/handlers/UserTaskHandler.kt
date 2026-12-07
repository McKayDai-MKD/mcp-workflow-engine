package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class UserTaskHandler : NodeHandler {
    override fun nodeType() = "user-task"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        context["task_status"] = "pending_approval"
        context["assignee_role"] = config["assignee_role"]
        return Mono.just(NodeResult.suspend())
    }
}
