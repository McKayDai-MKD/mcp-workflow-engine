package com.pulse.engine.executor

import com.pulse.engine.model.*
import org.junit.jupiter.api.Test
import kotlin.test.*

class ForkJoinCoordinatorTest {

    private fun definition(joinConfig: Map<String, Any?> = mapOf("strategy" to "ALL")): WorkflowDefinition {
        return WorkflowDefinition(
            documentId = "wf", name = "wf", key = "wf", enabled = true, version = 1,
            nodes = listOf(
                NodeConfig("p", "parallel", "Parallel", config = emptyMap()),
                NodeConfig("a", "task", "A", config = emptyMap()),
                NodeConfig("b", "task", "B", config = emptyMap()),
                NodeConfig("c", "task", "C", config = emptyMap()),
                NodeConfig("j", "join", "Join", config = joinConfig),
                NodeConfig("end", "end", "End", config = emptyMap())
            ),
            edges = listOf(
                EdgeConfig("ep-a", "p", "a"),
                EdgeConfig("ep-b", "p", "b"),
                EdgeConfig("ep-c", "p", "c"),
                EdgeConfig("ea-j", "a", "j"),
                EdgeConfig("eb-j", "b", "j"),
                EdgeConfig("ec-j", "c", "j"),
                EdgeConfig("ej-end", "j", "end")
            ),
            triggerConfig = null
        )
    }

    @Test
    fun `ALL fires only after all branches arrive`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ALL"))
        var state = JoinState()

        val o1 = coord.onArrival(def, "j", "a", state); state = o1.state
        assertFalse(o1.decision.fire)
        val o2 = coord.onArrival(def, "j", "b", state); state = o2.state
        assertFalse(o2.decision.fire)
        val o3 = coord.onArrival(def, "j", "c", state); state = o3.state
        assertTrue(o3.decision.fire)
        assertTrue(o3.decision.cancelNodeIds.isEmpty())
    }

    @Test
    fun `ANY fires on first arrival and cancels the rest`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ANY"))
        val o = coord.onArrival(def, "j", "a", JoinState())
        assertTrue(o.decision.fire)
        assertEquals(listOf("b", "c"), o.decision.cancelNodeIds.sorted())
    }

    @Test
    fun `N fires when n branches arrive and cancels the rest`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "N", "n" to 2))
        var state = JoinState()

        val o1 = coord.onArrival(def, "j", "a", state); state = o1.state
        assertFalse(o1.decision.fire)
        val o2 = coord.onArrival(def, "j", "b", state); state = o2.state
        assertTrue(o2.decision.fire)
        assertEquals(listOf("c"), o2.decision.cancelNodeIds)
    }

    @Test
    fun `duplicate arrival is deduped`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ALL"))
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state
        state = coord.onArrival(def, "j", "a", state).state  // duplicate
        val o = coord.onArrival(def, "j", "b", state)
        // still not fired: a(dup) + b = 2 arrivals < 3
        assertFalse(o.decision.fire)
        assertEquals(2, o.state.arrivals["j"]!!.size)
    }

    @Test
    fun `fired join never fires again`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "ANY"))
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state  // fires
        assertTrue("j" in state.fired)
        val o = coord.onArrival(def, "j", "b", state)  // late arrival after fire
        assertFalse(o.decision.fire)
    }

    @Test
    fun `N defaults to total when n missing`() {
        val coord = ForkJoinCoordinator()
        val def = definition(mapOf("strategy" to "N"))  // no n -> behaves like ALL (total=3)
        var state = JoinState()

        state = coord.onArrival(def, "j", "a", state).state
        state = coord.onArrival(def, "j", "b", state).state
        val o = coord.onArrival(def, "j", "c", state)
        assertTrue(o.decision.fire)
    }

    @Test
    fun `fromContext and toContextPatch round trip`() {
        val state = JoinState(
            arrivals = mapOf("j" to listOf("a", "b")),
            fired = listOf("j")
        )
        val patch = JoinState.toContextPatch(state)
        val restored = JoinState.fromContext(patch)
        assertEquals(state, restored)
    }

    @Test
    fun `fromContext handles empty context`() {
        val restored = JoinState.fromContext(emptyMap())
        assertEquals(JoinState(), restored)
    }

    @Test
    fun `toContextPatch returns empty map for empty state`() {
        assertEquals(emptyMap<String, Any?>(), JoinState.toContextPatch(JoinState()))
    }
}
