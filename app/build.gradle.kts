import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("com.google.devtools.ksp")
}

// Signing key: keystore.properties (not in git) has storeFile, storePassword, keyAlias and
// keyPassword. Without it (F-Droid's build server) release builds unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Bump this for each version. Release gets baseVersionCode * 10 and beta * 10 + 1, so on the
// Play closed track a tester always gets the beta build over the production one.
val baseVersionCode = 1

android {
    namespace = "dev.josesantosl.scontrino"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.josesantosl.scontrino"
        minSdk = 24
        targetSdk = 36
        versionCode = baseVersionCode * 10
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // OpenCV/Tesseract/zxing-cpp ship native libs. Real devices only need ARM.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        // Tools for people testing the app (OCR lab, share image + JSON...). Never in release:
        // there it is a constant false, so R8 strips that code.
        buildConfigField("boolean", "TESTER_TOOLS", "false")
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "TESTER_TOOLS", "true")
            // Allow running on the x86_64 emulator during development.
            ndk {
                abiFilters += "x86_64"
            }
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // For testers, by APK or on the Play closed testing track: release as it will be
        // published (R8, ARM only, same package and signing) plus the tester tools.
        // (Gradle forbids build type names starting with "test", hence "beta".)
        create("beta") {
            initWith(getByName("release"))
            buildConfigField("boolean", "TESTER_TOOLS", "true")
            versionNameSuffix = "-beta"
            // Libraries (:opencv) have no beta build type.
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // AGP otherwise embeds a dependency list encrypted for Google in the APK/AAB: F-Droid
    // rejects it, and it breaks reproducible builds.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

androidComponents {
    onVariants(selector().withBuildType("beta")) { variant ->
        variant.outputs.forEach { it.versionCode.set(baseVersionCode * 10 + 1) }
    }
}

// Adding, removing or bumping a dependency? Update the list in ui/screens/LicensesScreen.kt.
dependencies {
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.material:material-icons-extended")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation("com.google.zxing:core:3.5.3")
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.cpp)
    implementation(project(":opencv"))
    implementation(libs.tesseract4android)
    implementation(libs.androidx.exifinterface)
    implementation(libs.reorderable)
    testImplementation(libs.junit)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
}