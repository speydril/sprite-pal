// Pure Kotlin: the pet's behaviour, gestures and pixel warping. No Android classes allowed here,
// so all of it runs in plain JVM tests.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
