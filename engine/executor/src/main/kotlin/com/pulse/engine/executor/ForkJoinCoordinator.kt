package com.pulse.engine.executor

import com.pulse.engine.model.WorkflowDefinition
import jakarta.inject.Singleton

@Singleton
class ForkJoinCoordinator {

    fun onArrival(
        definition: WorkflowDefinition,
        joinNodeId: String,
        completedSourceId: String,
        state: JoinState
    ): JoinOutcome {
        if (joinNodeId in state.fired) {
            return JoinOutcome(JoinDecision(fire = false, cancelNodeIds = emptyList()), state)
        }

        val joinNode = definition.nodes.find { it.id == joinNodeId }
        val strategy = (joinNode?.config?.get("strategy") as? String) ?: "ALL"
        val strategyUpper = strategy.uppercase()
        val incomingSources = definition.edges.filter { it.target == joinNodeId }.map { it.source }
        val total = incomingSources.size
        val n = (joinNode?.config?.get("n") as? Number)?.toInt() ?: total

        val current = state.arrivals[joinNodeId] ?: emptyList()
        val newArrivals = if (completedSourceId in current) current else current + completedSourceId
        val arrivedCount = newArrivals.size

        val fire = when (strategyUpper) {
            "ANY" -> arrivedCount >= 1
            "N" -> arrivedCount >= n
            else -> arrivedCount >= total
        }

        if (!fire) {
            val newState = state.copy(arrivals = state.arrivals + (joinNodeId to newArrivals))
            return JoinOutcome(JoinDecision(fire = false, cancelNodeIds = emptyList()), newState)
        }

        val pending = incomingSources.filter { it !in newArrivals }
        val cancelNodeIds = if (strategyUpper == "ALL") emptyList() else pending
        val newState = JoinState(
            arrivals = state.arrivals + (joinNodeId to newArrivals),
            fired = state.fired + joinNodeId
        )
        return JoinOutcome(JoinDecision(fire = true, cancelNodeIds = cancelNodeIds), newState)
    }
}

data class JoinState(
    val arrivals: Map<String, List<String>> = emptyMap(),
    val fired: List<String> = emptyList()
) {
    companion object {
        fun fromContext(context: Map<String, Any?>): JoinState {
            val arrivalsRaw = context["_join_arrivals"] as? Map<*, *> ?: emptyMap<Any, Any>()
            val arrivals: Map<String, List<String>> = arrivalsRaw.mapNotNull { (k, v) ->
                val key = k?.toString() ?: return@mapNotNull null
                val list = (v as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                key to list
            }.toMap()
            val fired = (context["_join_fired"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            return JoinState(arrivals = arrivals, fired = fired)
        }

        fun toContextPatch(state: JoinState): Map<String, Any?> {
            if (state.arrivals.isEmpty() && state.fired.isEmpty()) return emptyMap()
            return mapOf(
                "_join_arrivals" to state.arrivals,
                "_join_fired" to state.fired
            )
        }
    }
}

data class JoinDecision(
    val fire: Boolean,
    val cancelNodeIds: List<String>
)

data class JoinOutcome(
    val decision: JoinDecision,
    val state: JoinState
)
