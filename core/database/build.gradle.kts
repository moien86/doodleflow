plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.doodleflow.core.database"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests {
            // DAO tests run under Robolectric (real SQLite on the unit-test classpath).
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    sourceSets {
        getByName("androidTest").assets.srcDir(projectDir.resolve("schemas"))
    }
}

// Exported Room schemas are checked into schemas/ and consumed by MigrationTestHelper. KSP is a top-level
// extension, so the args live here rather than inside android/defaultConfig.
ksp {
    arg("room.schemaLocation", projectDir.resolve("schemas").absolutePath)
    arg("room.incremental", "true")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Test libraries that the version catalog (owned by Agent 01) already defines use catalog aliases; only
    // Robolectric and androidx.test:core lack aliases and stay pinned inline (catalog promotion is a follow-up).
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation(libs.kotlinx.coroutines.core)
}
