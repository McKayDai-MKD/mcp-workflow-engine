package com.pulse.engine.executor

import com.pulse.engine.executor.handlers.*
import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import jakarta.inject.Singleton
import org.slf4j.LoggerFactory

@Singleton
class ExecutorBootstrap(
    private val nodeDispatcher: NodeDispatcher,
    private val workflowEngine: WorkflowEngine,
    private val instanceConsumer: InstanceConsumer,
    // All 17 node handlers
    private val startHandler: StartHandler,
    private val endHandler: EndHandler,
    private val conditionHandler: ConditionHandler,
    private val parallelHandler: ParallelHandler,
    private val joinHandler: JoinHandler,
    private val subWorkflowHandler: SubWorkflowHandler,
    private val strapiEntityHandler: StrapiEntityHandler,
    private val contentTransformHandler: ContentTransformHandler,
    private val aiTaskHandler: AITaskHandler,
    private val aiClassifyHandler: AIClassifyHandler,
    private val aiTranslateHandler: AITranslateHandler,
    private val aiContentGenerateHandler: AIContentGenerateHandler,
    private val userTaskHandler: UserTaskHandler,
    private val notificationHandler: NotificationHandler,
    private val mcpToolHandler: MCPToolHandler,
    private val webhookHandler: WebhookHandler,
    private val timerHandler: TimerHandler,
    private val waitEventHandler: WaitEventHandler
) : ApplicationEventListener<StartupEvent> {
    private val logger = LoggerFactory.getLogger(ExecutorBootstrap::class.java)

    override fun onApplicationEvent(event: StartupEvent) {
        logger.info("Pulse Executor starting...")

        nodeDispatcher.register(startHandler)
        nodeDispatcher.register(endHandler)
        nodeDispatcher.register(conditionHandler)
        nodeDispatcher.register(parallelHandler)
        nodeDispatcher.register(joinHandler)
        nodeDispatcher.register(subWorkflowHandler)
        nodeDispatcher.register(strapiEntityHandler)
        nodeDispatcher.register(contentTransformHandler)
        nodeDispatcher.register(aiTaskHandler)
        nodeDispatcher.register(aiClassifyHandler)
        nodeDispatcher.register(aiTranslateHandler)
        nodeDispatcher.register(aiContentGenerateHandler)
        nodeDispatcher.register(userTaskHandler)
        nodeDispatcher.register(notificationHandler)
        nodeDispatcher.register(mcpToolHandler)
        nodeDispatcher.register(webhookHandler)
        nodeDispatcher.register(timerHandler)
        nodeDispatcher.register(waitEventHandler)

        val types = nodeDispatcher.getRegisteredTypes()
        logger.info("Registered ${types.size} node handlers: $types")
        logger.info("Pulse Executor started successfully")
    }
}
