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
    implementation("io.micronaut.rabbitmq:micronaut-rabbitmq")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("io.micronaut:micronaut-http-server-netty")
    implementation("io.micronaut.reactor:micronaut-reactor-http-client")
    implementation("io.micronaut.r2dbc:micronaut-r2dbc-core")
    implementation("org.postgresql:r2dbc-postgresql")
    implementation("io.micronaut.serde:micronaut-serde-jackson")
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
    testImplementation("org.testcontainers:postgresql:1.20.4")
}

micronaut {
    version.set(providers.gradleProperty("micronautVersion"))
    processing {
        incremental(true)
        annotations.add("com.pulse.engine.*")
    }
}
application {
    mainClass.set("com.pulse.engine.eventbus.ApplicationKt")
}
