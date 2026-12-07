package com.pulse.engine.model

data class NodeResult(
    val output: Map<String, Any?> = emptyMap(),
    val next: String = "default",
    val suspend: Boolean = false,
    val error: String? = null,
    val resumeAfterSeconds: Long? = null,
    val resumeInput: Map<String, Any?>? = null,
    val subWorkflowKey: String? = null
) {
    companion object {
        fun success(output: Map<String, Any?> = emptyMap(), next: String = "default"): NodeResult {
            return NodeResult(output = output, next = next, suspend = false)
        }

        fun suspend(delaySeconds: Long? = null, resumeInput: Map<String, Any?>? = null): NodeResult {
            return NodeResult(suspend = true, resumeAfterSeconds = delaySeconds, resumeInput = resumeInput)
        }

        fun failed(error: String): NodeResult {
            return NodeResult(error = error)
        }
    }
}
