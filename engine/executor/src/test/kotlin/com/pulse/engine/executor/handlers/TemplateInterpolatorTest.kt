package com.pulse.engine.executor.handlers

import org.junit.jupiter.api.Test
import kotlin.test.*

class TemplateInterpolatorTest {
    @Test
    fun `interpolates top-level placeholder`() {
        val context = mapOf("name" to "Alice")
        assertEquals("Hello Alice", TemplateInterpolator.interpolate("Hello {{name}}", context))
    }

    @Test
    fun `interpolates nested placeholder`() {
        val context = mapOf("entity" to mapOf("title" to "Article 1"))
        assertEquals("Title: Article 1", TemplateInterpolator.interpolate("Title: {{entity.title}}", context))
    }

    @Test
    fun `unresolvable placeholder renders empty`() {
        assertEquals("Hello ", TemplateInterpolator.interpolate("Hello {{missing}}", emptyMap()))
    }

    @Test
    fun `env placeholder renders empty when unset`() {
        // 识别 {{env:VAR}}（冒号被正则匹配）→ 未设置渲染空，而非原样保留占位符
        assertEquals("k=", TemplateInterpolator.interpolate("k={{env:PULSE_UNSET_ABC_123}}", emptyMap()))
    }

    @Test
    fun `env placeholder resolves existing var`() {
        // PATH 在 Linux 恒存在，用于验证 env: 前缀真的读到了环境变量
        val out = TemplateInterpolator.interpolate("{{env:PATH}}", emptyMap())
        assertTrue(out.isNotBlank(), "PATH 环境变量应可解析，实际: '$out'")
    }
}
