package com.pulse.engine.model

data class WorkflowInstance(
    val documentId: String,
    val workflowId: String,
    val workflowVersion: Int,
    val status: InstanceStatus,
    val currentNodeIds: List<String>,
    val context: Map<String, Any?>,
    val ownerId: String?,
    val startedAt: String?,
    val completedAt: String?,
    val lockVersion: Int,
    val retryCount: Int,
    val errorLog: List<Map<String, Any?>> = emptyList()
)

enum class InstanceStatus {
    CREATED, RUNNING, SUSPENDED, COMPLETED, FAILED, CANCELLED
}
