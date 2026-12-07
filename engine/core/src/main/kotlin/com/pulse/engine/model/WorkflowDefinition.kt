package com.pulse.engine.model

data class WorkflowDefinition(
    val documentId: String,
    val name: String,
    val key: String,
    val enabled: Boolean,
    val version: Int,
    val nodes: List<NodeConfig>,
    val edges: List<EdgeConfig>,
    val triggerConfig: TriggerConfig?
)
