package com.pulse.engine.model

data class NodeConfig(
    val id: String,
    val type: String,
    val label: String,
    val position: NodePosition? = null,
    val config: Map<String, Any?> = emptyMap()
)

data class NodePosition(
    val x: Double,
    val y: Double
)
