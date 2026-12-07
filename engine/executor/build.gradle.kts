plugins {
    kotlin("jvm")
    kotlin("plugin.allopen")
    id("io.micronaut.application")
    id("com.google.devtools.ksp")
}

allOpen {
    annotation("io.micronaut.http.annotation.Controller")
    annotation("io.micronaut.rabbitmq.annotation.RabbitListener")
}

kotlin {
    jvmToolchain(21)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

dependencies {
    implementation(project(":core"))
    implementation(project(":mcp-client"))
    implementation("io.micronaut.rabbitmq:micronaut-rabbitmq")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("io.micronaut.r2dbc:micronaut-r2dbc-core")
    implementation("org.postgresql:r2dbc-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    implementation("io.micronaut.serde:micronaut-serde-jackson")
    implementation("com.anthropic:anthropic-java:2.53.0")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("com.rabbitmq:amqp-client")

    runtimeOnly("ch.qos.logback:logback-classic")
    runtimeOnly("org.yaml:snakeyaml")

    testImplementation(kotlin("test"))
    testImplementation("io.micronaut.test:micronaut-test-junit5")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
    testImplementation("io.projectreactor:reactor-test")

    // Testcontainers for integration tests
    testImplementation("org.testcontainers:testcontainers:1.20.4")
    testImplementation("org.testcontainers:junit-jupiter:1.20.4")
    testImplementation("org.testcontainers:postgresql:1.20.4")
    testImplementation("org.testcontainers:rabbitmq:1.20.4")
    testImplementation("org.testcontainers:r2dbc:1.20.4")
    testImplementation("io.r2dbc:r2dbc-h2") // Fallback for simple integration tests
}

micronaut {
    version.set(providers.gradleProperty("micronautVersion"))
    processing {
        incremental(true)
        annotations.add("com.pulse.engine.*")
    }
}
application {
    mainClass.set("com.pulse.engine.executor.ApplicationKt")
}
