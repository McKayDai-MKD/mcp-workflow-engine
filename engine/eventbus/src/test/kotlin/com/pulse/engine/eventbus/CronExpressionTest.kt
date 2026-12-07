package com.pulse.engine.eventbus

import org.junit.jupiter.api.Test
import java.time.LocalDateTime
import kotlin.test.*

class CronExpressionTest {

    @Test
    fun `star matches any time`() {
        val cron = CronExpression("* * * * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 15, 42)))
    }

    @Test
    fun `specific hour and minute matches only that minute`() {
        val cron = CronExpression("0 9 * * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 0)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 1)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 10, 0)))
    }

    @Test
    fun `step every 15 minutes`() {
        val cron = CronExpression("*/15 * * * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 0)))
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 30)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 7)))
    }

    @Test
    fun `specific day of month`() {
        val cron = CronExpression("0 9 1 * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 1, 9, 0)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 2, 9, 0)))
    }

    @Test
    fun `specific day of week`() {
        // cron dow: 1 = Monday
        val cron = CronExpression("0 9 * * 1")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 10, 9, 0))) // Monday
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 0))) // Wednesday
    }

    @Test
    fun `invalid expression returns false`() {
        val cron = CronExpression("not a cron")
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 0)))
    }
}
