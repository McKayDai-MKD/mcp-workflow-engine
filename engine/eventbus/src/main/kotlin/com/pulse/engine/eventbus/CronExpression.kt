package com.pulse.engine.eventbus

import java.time.LocalDateTime

/**
 * Minimal 5-field cron expression matcher (minute hour day-of-month month day-of-week).
 * Supports wildcard, step values, comma lists, and ranges. Day-of-week uses 0-7 (0/7 = Sunday).
 * dom and dow are ANDed (classic cron OR semantics not implemented).
 */
class CronExpression(private val expr: String) {
    private val parts = expr.trim().split(Regex("\\s+"))

    fun matches(now: LocalDateTime): Boolean {
        if (parts.size != 5) return false
        return matchField(parts[0], now.minute) &&
            matchField(parts[1], now.hour) &&
            matchField(parts[2], now.dayOfMonth) &&
            matchField(parts[3], now.monthValue) &&
            matchField(parts[4], cronDow(now.dayOfWeek.value))
    }

    // java: 1=Monday..7=Sunday -> cron: 0=Sunday, 1=Monday..6=Saturday
    private fun cronDow(javaDow: Int): Int = if (javaDow == 7) 0 else javaDow

    private fun matchField(field: String, value: Int): Boolean {
        return field.split(",").any { part -> matchPart(part.trim(), value) }
    }

    private fun matchPart(part: String, value: Int): Boolean {
        return when {
            part == "*" -> true
            part.startsWith("*/") -> {
                val step = part.substring(2).toIntOrNull() ?: return false
                value % step == 0
            }
            part.contains("-") -> {
                val (a, b) = part.split("-")
                val lo = a.toIntOrNull() ?: return false
                val hi = b.toIntOrNull() ?: return false
                value in lo..hi
            }
            else -> part.toIntOrNull() == value
        }
    }
}
