package com.pulse.engine.model

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class TriggerConfig(
    val type: String,
    @JsonProperty("content_type") val contentType: String? = null,
    val event: String? = null,
    val conditions: Map<String, Any?>? = null,
    val cron: String? = null
)
