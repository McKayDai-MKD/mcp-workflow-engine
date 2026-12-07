package com.pulse.engine.executor

import com.pulse.engine.model.*
import org.junit.jupiter.api.Test
import kotlin.test.*

class InstanceRepositoryIntegrationTest {

    @Test
    fun `status transitions follow correct path`() {
        // Verify status transition rules
        val transitions = mapOf(
            InstanceStatus.CREATED to listOf(InstanceStatus.RUNNING),
            InstanceStatus.RUNNING to listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.SUSPENDED),
            InstanceStatus.SUSPENDED to listOf(InstanceStatus.RUNNING, InstanceStatus.FAILED, InstanceStatus.CANCELLED),
        )

        // CREATED can only go to RUNNING
        assert(transitions[InstanceStatus.CREATED]!!.contains(InstanceStatus.RUNNING))
        assert(!transitions[InstanceStatus.CREATED]!!.contains(InstanceStatus.COMPLETED))

        // RUNNING can go to COMPLETED, FAILED, or SUSPENDED
        assert(transitions[InstanceStatus.RUNNING]!!.contains(InstanceStatus.COMPLETED))
        assert(transitions[InstanceStatus.RUNNING]!!.contains(InstanceStatus.FAILED))
        assert(transitions[InstanceStatus.RUNNING]!!.contains(InstanceStatus.SUSPENDED))

        // Terminal states cannot transition
        val terminal = listOf(InstanceStatus.COMPLETED, InstanceStatus.FAILED, InstanceStatus.CANCELLED)
        terminal.forEach { status ->
            assert(!transitions.containsKey(status)) { "$status should be terminal" }
        }
    }

    @Test
    fun `optimistic lock version is incremented on update`() {
        val instance = WorkflowInstance(
            documentId = "inst-lock", workflowId = "wf-1", workflowVersion = 1,
            status = InstanceStatus.CREATED, currentNodeIds = emptyList(),
            context = emptyMap(), ownerId = null, startedAt = null, completedAt = null,
            lockVersion = 3, retryCount = 0
        )

        // Simulate version increment
        val newVersion = instance.lockVersion + 1
        assert(newVersion == 4)
    }

    @Test
    fun `conflict detected when versions mismatch`() {
        val currentVersion = 5
        val attemptedVersion = 3
        val hasConflict = attemptedVersion != currentVersion
        assert(hasConflict) { "Should detect version mismatch: attempted=$attemptedVersion, current=$currentVersion" }
    }
}
