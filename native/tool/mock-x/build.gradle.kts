plugins {
    kotlin("jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// The stand-in for X the emulator and desktop checks read instead of x.com
// (README.md): a JDK HTTP server answering from the recorded responses in
// src/main/resources/fixtures. Never part of the apps.
application {
    mainClass.set("com.aimdi.xtanative.mockx.ServerKt")
}

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    // The tests read the stand-in with the apps' own client and parsers (MockXReadsTest).
    testImplementation(project(":core"))
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
