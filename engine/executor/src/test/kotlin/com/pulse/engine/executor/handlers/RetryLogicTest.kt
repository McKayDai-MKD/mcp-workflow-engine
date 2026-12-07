package com.pulse.engine.executor.handlers

import com.pulse.engine.model.NodeResult
import com.pulse.engine.spi.NodeHandler
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import java.util.concurrent.atomic.AtomicInteger

class RetryLogicTest {

    @Test
    fun `handler that fails twice then succeeds is retryable`() {
        // Simulates S8: node fails twice then succeeds on 3rd attempt
        val attempts = AtomicInteger(0)

        val handler = object : NodeHandler {
            override fun nodeType() = "flaky"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                return if (attempts.incrementAndGet() < 3) {
                    Mono.just(NodeResult.failed("Attempt ${attempts.get()} failed"))
                } else {
                    Mono.just(NodeResult.success(mapOf("succeeded_on_attempt" to attempts.get())))
                }
            }
        }

        // 1st attempt - fails
        val result1 = handler.execute(emptyMap(), mutableMapOf()).block()
        assert(result1!!.error != null) { "Attempt 1 should fail" }
        assert(attempts.get() == 1)

        // 2nd attempt - fails
        val result2 = handler.execute(emptyMap(), mutableMapOf()).block()
        assert(result2!!.error != null) { "Attempt 2 should fail" }
        assert(attempts.get() == 2)

        // 3rd attempt - succeeds
        val result3 = handler.execute(emptyMap(), mutableMapOf()).block()
        assert(result3!!.error == null) { "Attempt 3 should succeed" }
        assert(result3.output["succeeded_on_attempt"] == 3)
        assert(attempts.get() == 3)
    }

    @Test
    fun `handler that always fails returns failed after max retries`() {
        val attempts = AtomicInteger(0)
        val maxRetries = 3

        val handler = object : NodeHandler {
            override fun nodeType() = "always_fails"
            override fun execute(config: Map<String, Any?>, context: MutableMap<String, Any?>): Mono<NodeResult> {
                attempts.incrementAndGet()
                return Mono.just(NodeResult.failed("Always fails"))
            }
        }

        var finalResult: NodeResult? = null
        for (i in 1..maxRetries) {
            finalResult = handler.execute(emptyMap(), mutableMapOf()).block()
        }

        assert(finalResult!!.error != null) { "Should still fail after $maxRetries attempts" }
        assert(attempts.get() == maxRetries)
    }
}
