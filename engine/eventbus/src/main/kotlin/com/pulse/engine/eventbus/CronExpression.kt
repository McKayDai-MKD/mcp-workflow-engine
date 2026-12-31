package com.pulse.engine.eventbus

import java.time.LocalDateTime

private val MONTH_NAMES = mapOf(
    "JAN" to 1, "FEB" to 2, "MAR" to 3, "APR" to 4, "MAY" to 5, "JUN" to 6,
    "JUL" to 7, "AUG" to 8, "SEP" to 9, "OCT" to 10, "NOV" to 11, "DEC" to 12,
)
private val DOW_NAMES = mapOf(
    "SUN" to 0, "MON" to 1, "TUE" to 2, "WED" to 3, "THU" to 4, "FRI" to 5, "SAT" to 6,
)

/**
 * Minimal 5-field cron expression matcher (minute hour day-of-month month day-of-week).
 * Supports wildcard, step values (star, range, and single-value forms like `5/15`), comma lists,
 * ranges, and JAN-DEC / SUN-SAT names in the month and day-of-week fields.
 * Day-of-week uses 0-7 (0 and 7 are both Sunday, including as the upper bound of a range such as `5-7`).
 * dom and dow are ANDed (classic cron OR semantics not implemented).
 */
class CronExpression(private val expr: String) {
    private val parts = expr.trim().split(Regex("\\s+"))

    fun matches(now: LocalDateTime): Boolean {
        if (parts.size != 5) return false
        val dow = cronDow(now.dayOfWeek.value)
        return matchField(parts[0], now.minute, 0, 59, null) &&
            matchField(parts[1], now.hour, 0, 23, null) &&
            matchField(parts[2], now.dayOfMonth, 1, 31, null) &&
            matchField(parts[3], now.monthValue, 1, 12, MONTH_NAMES) &&
            // Sunday is 0 in the java mapping, but a pattern may also spell it as 7
            (matchField(parts[4], dow, 0, 7, DOW_NAMES) || (dow == 0 && matchField(parts[4], 7, 0, 7, DOW_NAMES)))
    }

    // java: 1=Monday..7=Sunday -> cron: 0=Sunday, 1=Monday..6=Saturday
    private fun cronDow(javaDow: Int): Int = if (javaDow == 7) 0 else javaDow

    private fun matchField(field: String, value: Int, min: Int, max: Int, names: Map<String, Int>?): Boolean {
        return field.split(",").any { part -> matchPart(part.trim(), value, min, max, names) }
    }

    private fun matchPart(part: String, value: Int, min: Int, max: Int, names: Map<String, Int>?): Boolean {
        if (part.isEmpty()) return false
        val slash = part.indexOf('/')
        val base: String
        val step: Int
        if (slash >= 0) {
            // Only one "/" is allowed: <base>/<step>, step must be a positive integer
            if (part.indexOf('/', slash + 1) >= 0) return false
            base = part.substring(0, slash)
            step = part.substring(slash + 1).toIntOrNull() ?: return false
            if (step <= 0) return false
        } else {
            base = part
            step = 1
        }
        val range = when {
            base == "*" -> min..max
            base.contains("-") -> {
                val bounds = base.split("-")
                if (bounds.size != 2) return false
                val lo = parseValue(bounds[0], min, max, names) ?: return false
                val hi = parseValue(bounds[1], min, max, names) ?: return false
                // Ranges do not wrap; an inverted range such as 5-1 never matches
                if (lo > hi) return false
                lo..hi
            }
            else -> {
                val start = parseValue(base, min, max, names) ?: return false
                // "5/15" starts at 5 and repeats every 15 up to the field maximum (5, 20, 35, 50)
                if (slash >= 0) start..max else start..start
            }
        }
        if (value !in range) return false
        return (value - range.first) % step == 0
    }

    private fun parseValue(token: String, min: Int, max: Int, names: Map<String, Int>?): Int? {
        val v = token.toIntOrNull() ?: names?.get(token.uppercase()) ?: return null
        return if (v in min..max) v else null
    }
}
