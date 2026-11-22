// Pure Kotlin: composes the whole low-resolution scene (scenery, creature, particles) into an
// ARGB pixel array. No Android classes, so frames can be rendered and inspected in JVM tests.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(project(":pet"))
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    // Snapshot tests read real sprites from here when the folder exists.
    systemProperty("spriteDir", rootProject.layout.projectDirectory.dir("../Gen5").asFile.absolutePath)
    systemProperty("snapshotDir", layout.buildDirectory.dir("snapshots").get().asFile.absolutePath)
}
