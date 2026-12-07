plugins {
    id("io.micronaut.application") version "4.4.5" apply false
    kotlin("jvm") version "2.1.0" apply false
    kotlin("plugin.allopen") version "2.1.0" apply false
    id("com.google.devtools.ksp") version "2.1.0-1.0.29" apply false
}

subprojects {
    group = "com.pulse.engine"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }

    tasks.withType<Test> {
        useJUnitPlatform()
        jvmArgs("-ea")
        testLogging {
            events("passed", "failed", "skipped")
            showStandardStreams = false
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}
