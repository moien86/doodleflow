plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.doodleflow.core.domain"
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
}

dependencies {
    // Both are api: models appear in every signature, and DoodleFlowException plus the permission
    // helpers are part of what features and engines must be able to reference.
    api(project(":core:model"))
<<<<<<< HEAD
    api(project(":core:common"))
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.truth)
=======
    // DoodleFlowException is thrown by use cases in this module, so it must be on consumers' compile classpath.
    api(project(":core:common"))
    api(libs.kotlinx.coroutines.core)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
>>>>>>> a06cb0ce3ce6e51f3e418e5b1967e9bd783bb068bbef3088fe22b8d5b5a53b63
}
