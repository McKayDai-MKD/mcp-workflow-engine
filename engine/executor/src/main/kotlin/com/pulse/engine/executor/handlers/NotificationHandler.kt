package com.pulse.engine.executor.handlers

import jakarta.inject.Singleton
import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import reactor.core.publisher.Mono

@Singleton
class NotificationHandler : NodeHandler {
    override fun nodeType() = "notification"

    override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
        val channel = config["channel"] as? String ?: "in-app"
        val template = config["template"] as? String ?: ""
        @Suppress("UNCHECKED_CAST")
        val recipients = config["recipients"] as? List<String> ?: emptyList()

        val message = TemplateInterpolator.interpolate(template, context)
        val resolvedRecipients = recipients.map { TemplateInterpolator.interpolate(it, context) }

        context["last_notification"] = mapOf(
            "channel" to channel,
            "message" to message,
            "recipients" to resolvedRecipients,
            "sent_at" to java.time.Instant.now().toString()
        )

        return Mono.just(NodeResult.success(output = mapOf(
            "notification_sent" to true,
            "channel" to channel,
            "message" to message,
            "recipients" to resolvedRecipients
        )))
    }
}
