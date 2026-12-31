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

    @Test
    fun `sunday accepts both 0 and 7`() {
        // 2026-08-16 is a Sunday
        val sunday = LocalDateTime.of(2026, 8, 16, 9, 0)
        assertTrue(CronExpression("0 9 * * 7").matches(sunday))
        assertTrue(CronExpression("0 9 * * 0").matches(sunday))
        assertFalse(CronExpression("0 9 * * 7").matches(LocalDateTime.of(2026, 8, 15, 9, 0)))
    }

    @Test
    fun `day of week range may end on 7`() {
        val saturday = LocalDateTime.of(2026, 8, 15, 9, 0)
        val sunday = LocalDateTime.of(2026, 8, 16, 9, 0)
        val friday = LocalDateTime.of(2026, 8, 14, 9, 0)
        val weekend = CronExpression("0 9 * * 6-7")
        assertTrue(weekend.matches(saturday))
        assertTrue(weekend.matches(sunday))
        assertFalse(weekend.matches(friday))
    }

    @Test
    fun `step on a range starts from the range lower bound`() {
        val cron = CronExpression("10-20/5 * * * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 10)))
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 15)))
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 20)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 12)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 25)))
    }

    @Test
    fun `step on a single value starts at that value`() {
        val cron = CronExpression("5/15 * * * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 5)))
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 20)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 0)))
    }

    @Test
    fun `star step in a range starts at the range lower bound`() {
        val cron = CronExpression("*/15 9 10-20 * *")
        assertTrue(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 30))) // day 12 is a multiple of 15 from 10
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 12, 9, 7)))
        assertFalse(cron.matches(LocalDateTime.of(2026, 8, 2, 9, 30)))
    }

    @Test
    fun `named months and weekdays are accepted case-insensitively`() {
        assertTrue(CronExpression("0 9 * JAN-MAR *").matches(LocalDateTime.of(2026, 2, 12, 9, 0)))
        assertFalse(CronExpression("0 9 * JAN-MAR *").matches(LocalDateTime.of(2026, 4, 12, 9, 0)))
        assertTrue(CronExpression("0 9 * * mon-fri").matches(LocalDateTime.of(2026, 8, 14, 9, 0)))
        assertFalse(CronExpression("0 9 * * MON-FRI").matches(LocalDateTime.of(2026, 8, 15, 9, 0)))
        assertTrue(CronExpression("0 9 * * SUN").matches(LocalDateTime.of(2026, 8, 16, 9, 0)))
    }

    @Test
    fun `malformed fields return false instead of throwing`() {
        val now = LocalDateTime.of(2026, 8, 12, 9, 0)
        assertFalse(CronExpression("*/0 * * * *").matches(now))
        assertFalse(CronExpression("*/abc * * * *").matches(now))
        assertFalse(CronExpression("1-2-3 * * * *").matches(now))
        assertFalse(CronExpression("0 9 * 13 *").matches(now))
    }
}
