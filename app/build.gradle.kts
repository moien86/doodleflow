plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.doodleflow"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.doodleflow"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 5
        versionName = "0.5.0"
        // Set with -Pdoodleflow.serverUrl=https://… or in ~/.gradle/gradle.properties. Empty: the app never goes online.
        val serverUrl = providers.gradleProperty("doodleflow.serverUrl").getOrElse("").trimEnd('/')
        require(serverUrl.isEmpty() || serverUrl.startsWith("https://")) { "doodleflow.serverUrl must start with https://" }
        buildConfigField("String", "SERVER_URL", "\"$serverUrl\"")
        // The app's public key from Myket's developer panel. Empty: Premium is not sold, and nothing is locked.
        val myketKey = providers.gradleProperty("doodleflow.myketPublicKey").getOrElse("")
        require(myketKey.matches(Regex("[A-Za-z0-9+/=]*"))) { "doodleflow.myketPublicKey must be the key alone, in one line" }
        buildConfigField("String", "MYKET_PUBLIC_KEY", "\"$myketKey\"")
    }

    buildTypes {
        // Debug builds are personal builds: drawing never costs tokens. Release builds always charge.
        debug {
            buildConfigField("boolean", "UNLIMITED_TOKENS", "true")
        }
        release {
            buildConfigField("boolean", "UNLIMITED_TOKENS", "false")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":core:database"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:home"))
    implementation(project(":feature:library"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:creations"))
    implementation(project(":feature:overlay"))
    implementation(project(":feature:settings"))
    implementation(project(":engine:image"))
    implementation(project(":engine:drawing"))
    implementation(project(":engine:billing"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
