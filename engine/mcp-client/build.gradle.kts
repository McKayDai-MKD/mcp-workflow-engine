plugins {
    kotlin("jvm")
}

dependencies {
    implementation(project(":core"))
    implementation("io.micronaut:micronaut-context")
    implementation("io.micronaut.reactor:micronaut-reactor")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("io.micronaut.serde:micronaut-serde-jackson")
    implementation("io.modelcontextprotocol.sdk:mcp:2.0.0")

    testImplementation(kotlin("test"))
    testImplementation("io.micronaut.test:micronaut-test-junit5")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")
}

kotlin {
    jvmToolchain(21)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
