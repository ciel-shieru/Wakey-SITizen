plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val androidxConcurrentVersion = libs.versions.androidxConcurrent.get()

configurations.configureEach {
    if (name.contains("AndroidTest") && name.endsWith("Classpath")) {
        // WorkManager's test artifact requires 1.2.0; keep test classpaths aligned
        // even if an existing dependency lock state pins an older release.
        resolutionStrategy.force(
            "androidx.concurrent:concurrent-futures:$androidxConcurrentVersion",
            "androidx.concurrent:concurrent-futures-ktx:$androidxConcurrentVersion",
        )
    }
}

val androidSdkDirectory = androidComponents.sdkComponents.sdkDirectory
val androidNdkVersion = libs.versions.androidNdk.get()
val tailcatAar = layout.buildDirectory.file("generated/tailcat/tailcat.aar")
val buildTailcat by tasks.registering(Exec::class) {
    val localSdkDirectory = androidSdkDirectory
    val localNdkVersion = androidNdkVersion
    inputs.dir(rootProject.file("native"))
    inputs.property("gomobileVersion", libs.versions.gomobile.get())
    inputs.property("ndkVersion", localNdkVersion)
    outputs.file(tailcatAar)
    doFirst {
        val task = this as Exec
        val sdk = localSdkDirectory.get().asFile
        task.environment("ANDROID_HOME", sdk.absolutePath)
        task.environment("ANDROID_NDK_HOME", sdk.resolve("ndk/$localNdkVersion").absolutePath)
    }
    commandLine("bash", rootProject.file("native/build-android.sh"), tailcatAar.get().asFile.absolutePath,
        libs.versions.gomobile.get(), layout.buildDirectory.dir("tailcat-work").get().asFile.absolutePath)
}

android {
    ndkVersion = androidNdkVersion
    namespace = "com.cielshieru.wakey"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cielshieru.wakey"
        minSdk = 36
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(files(tailcatAar).builtBy(buildTailcat))
    implementation(libs.zxing.embedded)
    // BOM
    implementation(platform(libs.androidx.compose.bom))

    // Compose
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // AndroidX
    implementation(libs.androidx.core.ktx)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx)

    // HTTP client
    implementation(libs.okhttp)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Lifecycle
    implementation(libs.androidx.lifecycle.process)

    // Debug
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.core.testing)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
