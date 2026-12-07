plugins {
    kotlin("jvm")
    application
}

dependencies {
    implementation(project(":core"))

    // Official MCP SDK (server side, Streamable HTTP transport)
    implementation("io.modelcontextprotocol.sdk:mcp:2.0.0")

    // Embedded servlet container (Jetty 12, jakarta.servlet 6) hosting the SDK's
    // HttpServletStreamableServerTransportProvider.
    implementation("org.eclipse.jetty:jetty-server:12.0.16")
    implementation("org.eclipse.jetty.ee10:jetty-ee10-servlet:12.0.16")
    compileOnly("jakarta.servlet:jakarta.servlet-api:6.1.0")

    // Shared PostgreSQL (direct access, same DB as Strapi + engine)
    implementation("org.postgresql:postgresql:42.7.4")

    // RabbitMQ publishing (trigger / resume)
    implementation("com.rabbitmq:amqp-client:5.22.0")

    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.19.4")
    implementation("org.slf4j:slf4j-api:2.0.16")
    runtimeOnly("ch.qos.logback:logback-classic:1.5.15")

    testImplementation(kotlin("test"))
}

application {
    mainClass.set("com.pulse.engine.mcp.server.McpServerMainKt")
}

kotlin {
    jvmToolchain(21)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
