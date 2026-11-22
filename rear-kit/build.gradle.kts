// Living on the rear display: the Shizuku shell service, the watchdog, the host activity and the
// extension points (RearPage, RearAction). It knows nothing about what is shown there, so it has
// no project dependencies at all; KitBoundaryTest keeps it that way.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.spritepal.rear"
    compileSdk = 36

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        aidl = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all { it.systemProperty("kitDir", projectDir.absolutePath) }
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // RearController.running is a StateFlow, so coroutines are part of the API.
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    // @StringRes on RearAction.labelRes.
    api("androidx.annotation:annotation:1.9.1")

    // Shell-level calls for the rear display, lent by the Shizuku app.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    // Needed only to set one hidden MIUI window flag (double-tap on the rear screen).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
