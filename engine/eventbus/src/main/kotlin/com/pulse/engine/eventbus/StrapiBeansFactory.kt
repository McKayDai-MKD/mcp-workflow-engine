package com.pulse.engine.eventbus

import com.pulse.engine.client.StrapiApiClient
import io.micronaut.context.annotation.Factory
import jakarta.inject.Singleton

@Factory
class StrapiBeansFactory {
    @Singleton
    fun strapiApiClient(): StrapiApiClient {
        val url = System.getenv("STRAPI_URL") ?: "http://127.0.0.1:1337"
        val token = System.getenv("STRAPI_TOKEN") ?: ""
        return StrapiApiClient(url, token)
    }
}
