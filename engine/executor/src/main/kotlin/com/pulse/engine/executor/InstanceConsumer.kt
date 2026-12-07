package com.pulse.engine.executor

import com.pulse.engine.model.*
import com.rabbitmq.client.*
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets

@Singleton
class InstanceConsumer(
    private val workflowEngine: WorkflowEngine,
    private val instanceRepository: InstanceRepository,
    private val definitionRepository: DefinitionRepository,
    private val executionRecorder: ExecutionRecorder,
    private val rabbitMQPublisher: RabbitMQPublisher,
    private val forkJoinCoordinator: ForkJoinCoordinator,
    private val subWorkflowCoordinator: SubWorkflowCoordinator
) {
    private val logger = LoggerFactory.getLogger(InstanceConsumer::class.java)

    fun handleInstanceStart(instanceId: String): Mono<Void> {
        logger.info("Handling instance.start: $instanceId")
        return processStep(instanceId)
    }

    fun handleNodeExecute(instanceId: String, nodeIds: List<String>): Mono<Void> {
        logger.info("Handling node.execute: instance=$instanceId, nodes=$nodeIds")
        return processStep(instanceId)
    }

    fun handleInstanceResume(instanceId: String, input: Map<String, Any?>): Mono<Void> {
        logger.info("Handling instance.resume: $instanceId")

        val instance = instanceRepository.findById(instanceId).block()
            ?: return Mono.error(IllegalStateException("Instance not found: $instanceId"))

        if (instance.status != InstanceStatus.SUSPENDED) {
            logger.info("Instance $instanceId not suspended (status=${instance.status}), ignoring resume")
            return Mono.empty()
        }

        val ctx = instance.context.toMutableMap()
        ctx.putAll(input)
        instanceRepository.updateContext(instance.documentId, ctx).block()

        val wfDocId = ctx["workflow_document_id"] as? String
            ?: return Mono.error(IllegalStateException("No workflow_document_id in instance context"))
        val definition = definitionRepository.findById(wfDocId, instance.workflowVersion).block()
            ?: return Mono.error(IllegalStateException("Definition not found: $wfDocId"))

        // 手动节点 resume：把当前节点视为完成，根据审批 action 计算下一节点
        val currentNodes = instance.currentNodeIds
        val action = input["action"] as? String
        val nextNodes = mutableListOf<String>()
        for (nodeId in currentNodes) {
            val node = definition.nodes.find { it.id == nodeId }
            val nodeType = node?.type ?: "user-task"
            val actions = (node?.config?.get("actions") as? List<*>)?.filterIsInstance<String>()

            // user-task 审批节点：审批选项 = 出边 condition/label，精确匹配，不 fallback 单边
            // （否则 reject 会静默走唯一那条「通过」边，见设计文档 2026-08-13）
            if (nodeType == "user-task" && !actions.isNullOrEmpty()) {
                val matched = definition.edges.find { it.source == nodeId && (it.condition == action || it.label == action) }
                if (matched == null) {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.FAILED).block()
                    instanceRepository.appendError(instance.documentId, mapOf(
                        "nodeId" to nodeId,
                        "error" to "Invalid approval action '${action ?: "null"}' for user-task '$nodeId' (valid: $actions)"
                    )).block()
                    logger.warn("Instance ${instance.documentId} FAILED (invalid approval action '$action' on $nodeId)")
                    return Mono.empty()
                }
                nextNodes.add(matched.target)
                executionRecorder.record(instance.documentId, nodeId, nodeType, ctx, input, null).block()
                logger.info("Node $nodeId ($nodeType) completed on approval '$action', next: ${matched.target}")
            } else {
                val found = workflowEngine.findNextNodes(definition, nodeId, action ?: "default")
                nextNodes.addAll(found)
                // 记录节点完成（幂等），节点类型从定义查（timer / wait-event 等走此路径）
                executionRecorder.record(instance.documentId, nodeId, nodeType, ctx, input, null).block()
                logger.info("Node $nodeId completed on resume, next: $found")
            }
        }

        return if (nextNodes.isEmpty()) {
            instanceRepository.updateStatus(instance.documentId, InstanceStatus.COMPLETED).block()
            logger.info("Instance $instanceId COMPLETED (resume, no next nodes)")
            Mono.empty()
        } else {
            instanceRepository.updateCurrentNodes(instance.documentId, nextNodes).block()
            instanceRepository.updateStatus(instance.documentId, InstanceStatus.RUNNING).block()
            rabbitMQPublisher.sendNodeExecute(instance.documentId, nextNodes).block()
            logger.info("Instance $instanceId resumed, advanced to: $nextNodes")
            Mono.empty()
        }
    }

    private fun processStep(instanceId: String): Mono<Void> {
        return Mono.fromCallable {
            val instance = instanceRepository.findById(instanceId).block()
                ?: throw IllegalStateException("Instance not found: $instanceId")

            if (instance.status in listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED)) {
                logger.info("Instance $instanceId is in terminal state: ${instance.status}, skipping")
                return@fromCallable
            }

            val wfDocId = instance.context["workflow_document_id"] as? String
                ?: throw IllegalStateException("No workflow_document_id in instance context")
            val definition = definitionRepository.findById(wfDocId, instance.workflowVersion).block()
                ?: throw IllegalStateException("Definition not found: $wfDocId")

            val currentNodeIds = if (instance.currentNodeIds.isEmpty()) {
                listOf(workflowEngine.getStartNode(definition))
            } else {
                instance.currentNodeIds
            }

            instanceRepository.updateStatus(instance.documentId, InstanceStatus.RUNNING).block()

            logger.info("Executing nodes: $currentNodeIds for instance $instanceId")
            var joinState = JoinState.fromContext(instance.context)
            val cancelledNodeIds = mutableSetOf<String>()
            var allNextNodes = mutableListOf<String>()
            var shouldSuspend = false
            val failedNodeIds = mutableListOf<String>()
            var allOutput = mutableMapOf<String, Any?>()
            var suspendResumeAfterSeconds: Long? = null
            var suspendResumeInput: Map<String, Any?>? = null
            var suspendSubWorkflowKey: String? = null
            var suspendSubWorkflowNodeId: String? = null

            for (nodeId in currentNodeIds) {
                if (nodeId in cancelledNodeIds) {
                    logger.info("Node $nodeId cancelled by join, skipping")
                    continue
                }
                val alreadyExecuted = executionRecorder.findCompleted(instance.documentId, nodeId).block()
                if (alreadyExecuted == true) {
                    logger.info("Node $nodeId already executed, skipping")
                    continue
                }

                val result = workflowEngine.executeNode(instance, definition, nodeId)
                when (result) {
                    is EngineStepResult.Advanced -> {
                        // 记录节点执行成功，使 findCompleted 幂等检查生效（崩溃重投时不再重复执行）
                        val nodeType = definition.nodes.find { it.id == nodeId }?.type ?: "unknown"
                        executionRecorder.record(instance.documentId, nodeId, nodeType, instance.context, result.output, null).block()
                        allOutput.putAll(result.output)
                        for (nextId in result.nextNodeIds) {
                            if (workflowEngine.isJoinNode(definition, nextId)) {
                                val outcome = forkJoinCoordinator.onArrival(definition, nextId, nodeId, joinState)
                                joinState = outcome.state
                                if (outcome.decision.fire && nextId !in allNextNodes) {
                                    allNextNodes.add(nextId)
                                }
                                cancelledNodeIds.addAll(outcome.decision.cancelNodeIds)
                            } else {
                                if (nextId !in allNextNodes) allNextNodes.add(nextId)
                            }
                        }
                    }
                    is EngineStepResult.Suspended -> {
                        allOutput.putAll(result.output)
                        shouldSuspend = true
                        suspendResumeAfterSeconds = result.resumeAfterSeconds
                        suspendResumeInput = result.resumeInput
                        suspendSubWorkflowKey = result.subWorkflowKey
                        suspendSubWorkflowNodeId = result.currentNodeId
                    }
                    is EngineStepResult.Failed -> {
                        failedNodeIds.add(result.nodeId)
                        allOutput.putAll(result.output)
                        instanceRepository.appendError(instance.documentId, mapOf(
                            "nodeId" to result.nodeId,
                            "error" to result.error
                        )).block()
                    }
                    is EngineStepResult.NoMoreNodes -> {}
                }
            }

            // 主动取消 + 补偿未到达分支（ANY/N 触发时）：回溯分支，逆序补偿已执行的节点
            if (cancelledNodeIds.isNotEmpty()) {
                val compensateContext = instance.context.toMutableMap().apply { putAll(allOutput) }
                for (cancelledId in cancelledNodeIds) {
                    for (nodeId in backtrackBranch(definition, cancelledId)) {
                        val completed = executionRecorder.findCompleted(instance.documentId, nodeId).block()
                        if (completed == true) {
                            workflowEngine.compensateNode(definition, nodeId, compensateContext).block()
                            logger.info("Compensated node $nodeId (cancelled branch $cancelledId)")
                        }
                    }
                }
            }

            // 持久化合并后的 context（节点输出 + join 状态）
            val contextPatch = allOutput.toMutableMap()
            contextPatch.putAll(JoinState.toContextPatch(joinState))
            if (contextPatch.isNotEmpty()) {
                instanceRepository.updateContext(instance.documentId, contextPatch).block()
            }

            when {
                failedNodeIds.isNotEmpty() -> {
                    val maxRetries = 3
                    if (instance.retryCount < maxRetries) {
                        instanceRepository.updateRetryCount(instance.documentId, instance.retryCount + 1).block()
                        instanceRepository.updateCurrentNodes(instance.documentId, failedNodeIds).block()
                        rabbitMQPublisher.sendNodeExecute(instance.documentId, failedNodeIds).block()
                        logger.warn("Retrying failed nodes $failedNodeIds (attempt ${instance.retryCount + 1}/$maxRetries)")
                    } else {
                        instanceRepository.updateStatus(instance.documentId, InstanceStatus.FAILED).block()
                        rabbitMQPublisher.sendToDLQ(instance.documentId, "Max retries exceeded").block()
                        if (instance.context["parent_instance_id"] != null) {
                            subWorkflowCoordinator.onChildCompleted(instance.documentId).block()
                        }
                        logger.warn("Instance $instanceId FAILED (retries exhausted, sent to DLQ)")
                    }
                }
                suspendSubWorkflowKey != null -> {
                    subWorkflowCoordinator.triggerSubWorkflow(
                        instance.documentId,
                        suspendSubWorkflowNodeId ?: currentNodeIds.first(),
                        suspendSubWorkflowKey,
                        instance.context + allOutput
                    ).block()
                    logger.info("Instance $instanceId SUSPENDED (sub-workflow $suspendSubWorkflowKey)")
                }
                shouldSuspend -> {
                    instanceRepository.updateCurrentNodes(instance.documentId, currentNodeIds).block()
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.SUSPENDED).block()
                    if (suspendResumeAfterSeconds != null) {
                        rabbitMQPublisher.scheduleDelayedResume(
                            instance.documentId, suspendResumeAfterSeconds, suspendResumeInput ?: emptyMap()
                        ).block()
                        logger.info("Scheduled delayed resume for $instanceId in ${suspendResumeAfterSeconds}s")
                    }
                    logger.info("Instance $instanceId SUSPENDED")
                }
                allNextNodes.isEmpty() -> {
                    instanceRepository.updateStatus(instance.documentId, InstanceStatus.COMPLETED).block()
                    if (instance.context["parent_instance_id"] != null) {
                        subWorkflowCoordinator.onChildCompleted(instance.documentId).block()
                    }
                    logger.info("Instance $instanceId COMPLETED")
                }
                else -> {
                    instanceRepository.updateCurrentNodes(instance.documentId, allNextNodes).block()
                    rabbitMQPublisher.sendNodeExecute(instance.documentId, allNextNodes).block()
                    logger.info("Instance $instanceId advanced to: $allNextNodes")
                }
            }
        }.then()
    }

    /**
     * 从分支尾巴反向回溯到分支起点（parallel 或 start），返回逆序节点列表（尾巴在前）。
     * 用于取消分支时找到该分支已执行的节点并补偿。
     */
    private fun backtrackBranch(definition: WorkflowDefinition, branchTail: String): List<String> {
        val result = mutableListOf<String>()
        var current: String? = branchTail
        while (current != null) {
            result.add(current)
            val node = definition.nodes.find { it.id == current }
            if (node?.type == "parallel" || node?.type == "start") break
            current = definition.edges.find { it.target == current }?.source
        }
        return result
    }
}
