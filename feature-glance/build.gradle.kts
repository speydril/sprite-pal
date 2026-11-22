// The rear display's native layer for notifications and music: a pull-down notification shade,
// a peek card for arrivals, a now-playing pill and a pull-up player, in frosted glass with real
// fonts. Rear sheets (see :rear-kit's RearSheet) built with Compose, composed only while shown.
// Depends on the kit alone; GlanceBoundaryTest keeps it apart from the creature's modules.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.spritepal.feature.glance"
    compileSdk = 36

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.systemProperty("moduleDir", projectDir.absolutePath)
            it.systemProperty("rootDir", rootDir.absolutePath)
        }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":rear-kit"))

    implementation(platform("androidx.compose:compose-bom:2025.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    // The sheets compose into a plain Activity: they bring their own lifecycle and saved state.
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    implementation("androidx.savedstate:savedstate-ktx:1.3.1")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
