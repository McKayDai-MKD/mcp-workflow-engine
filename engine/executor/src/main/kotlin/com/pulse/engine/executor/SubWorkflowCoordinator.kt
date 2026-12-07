package com.pulse.engine.executor

import com.pulse.engine.model.InstanceStatus
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono

@Singleton
class SubWorkflowCoordinator(
    private val definitionRepository: DefinitionRepository,
    private val instanceRepository: InstanceRepository,
    private val rabbitMQPublisher: RabbitMQPublisher
) {
    private val logger = LoggerFactory.getLogger(SubWorkflowCoordinator::class.java)

    fun triggerSubWorkflow(
        parentInstanceId: String,
        parentNodeId: String,
        childKey: String,
        parentContext: Map<String, Any?>
    ): Mono<Void> {
        return definitionRepository.findByKey(childKey).flatMap { childDef ->
            if (childDef == null) {
                logger.warn("Sub-workflow not found or not published: $childKey")
                Mono.error(IllegalStateException("Sub-workflow not found or not published: $childKey"))
            } else {
                val childContext = parentContext.toMutableMap().apply {
                    put("workflow_document_id", childDef.documentId)
                    put("parent_instance_id", parentInstanceId)
                }
                instanceRepository.createInstance(childDef.documentId, childDef.version, childContext).flatMap { childId ->
                    // 先挂起父，再启动子，避免「子秒完成、父未挂起」导致 resume 被 SUSPENDED 守卫丢弃
                    instanceRepository.updateContext(parentInstanceId, mapOf(
                        "waiting_for_child_instance" to childId,
                        "sub_workflow_key" to childKey
                    ))
                        .then(instanceRepository.updateCurrentNodes(parentInstanceId, listOf(parentNodeId)))
                        .then(instanceRepository.updateStatus(parentInstanceId, InstanceStatus.SUSPENDED))
                        .then(rabbitMQPublisher.sendInstanceStart(childId))
                        .doOnSuccess {
                            logger.info("Sub-workflow $childKey triggered: child=$childId, parent=$parentInstanceId")
                        }
                }
            }
        }
    }

    fun onChildCompleted(childInstanceId: String): Mono<Void> {
        return instanceRepository.findById(childInstanceId).flatMap { child ->
            if (child == null) {
                Mono.empty()
            } else {
                val parentId = child.context["parent_instance_id"] as? String
                if (parentId == null) {
                    Mono.empty()
                } else {
                    val resumeInput = mutableMapOf<String, Any?>(
                        "sub_workflow_output" to child.context,
                        "sub_workflow_status" to child.status.name.lowercase()
                    )
                    if (child.status == InstanceStatus.FAILED) {
                        resumeInput["sub_workflow_error"] = "Sub-workflow failed"
                    }
                    rabbitMQPublisher.sendInstanceResume(parentId, resumeInput)
                        .doOnSuccess { logger.info("Child $childInstanceId completed, resuming parent $parentId") }
                }
            }
        }
    }
}
