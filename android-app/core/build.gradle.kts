import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(project(":emulator-model"))
    testImplementation("junit:junit:4.13.2")
}

tasks.processResources {
    from("NOTICE") {
        into("META-INF")
        rename { "NOTICE-FastLED" }
    }
}

tasks.test {
    useJUnit()
    maxHeapSize = "1g"
}
