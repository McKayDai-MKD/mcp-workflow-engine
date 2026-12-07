package com.pulse.engine.model

data class EdgeConfig(
    val id: String,
    val source: String,
    val target: String,
    val label: String? = null,
    val condition: String? = null
)
