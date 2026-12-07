package com.pulse.engine.executor

import com.pulse.engine.client.StrapiApiClient
import com.pulse.engine.mcp.client.MCPClientManager
import io.micronaut.context.annotation.Factory
import jakarta.inject.Singleton

/**
 * 把 core / mcp-client 模块的普通类装配成 Micronaut bean。
 * 这些模块本身不带 Micronaut KSP 处理，所以在 executor 里用 @Factory 创建。
 */
@Factory
class McpBeansFactory {
    @Singleton
    fun mcpClientManager(): MCPClientManager = MCPClientManager()

    @Singleton
    fun strapiApiClient(): StrapiApiClient {
        val url = System.getenv("STRAPI_URL") ?: "http://127.0.0.1:1337"
        val token = System.getenv("STRAPI_TOKEN") ?: ""
        return StrapiApiClient(url, token)
    }
}
