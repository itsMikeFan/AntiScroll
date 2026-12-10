import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin: the screen classifier and rules engine, testable on the JVM without a device.
plugins {
    kotlin("jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Tests read the shipped rules file and the golden screen dumps from the repo.
    systemProperty("rulesDir", rootProject.file("rules").absolutePath)
}
