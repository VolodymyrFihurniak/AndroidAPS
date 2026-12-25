plugins {
    id("kmp-android-library")
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.metro)
}

// The BG source for sensors AAPS talks to by itself, with no other app. The drivers are in :driver.
kotlin {
    android {
        namespace = "app.aaps.plugins.nativecgm"
        androidResources { enable = true }
        withHostTest { isIncludeAndroidResources = true; isReturnDefaultValues = true }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:data"))
            implementation(project(":core:interfaces"))
            implementation(project(":core:keys"))
            implementation(project(":core:objects"))
            implementation(project(":core:ui"))
            implementation(project(":core:utils"))
            implementation(project(":plugins:source"))
            implementation(project(":plugins:source:nativecgm:driver"))

            api(libs.jetbrains.compose.runtime)
            api(libs.jetbrains.compose.foundation)
            api(libs.jetbrains.compose.ui)
            api(libs.jetbrains.compose.material3)
            api(libs.jetbrains.lifecycle.runtime.compose)
        }
        androidMain.dependencies {
            // Android is the only target of the Dexcom modules, so they cannot be in commonMain
            implementation(project(":plugins:source:dexcomg7:emulator"))
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core)
            // The codes on the box or the applicator of a sensor
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            implementation(libs.com.google.zxing.core)
        }
        // Hand written: the test convention plugins apply com.android.library, which a multiplatform module cannot.
        getByName("androidHostTest").dependencies {
            implementation(project(":shared:tests"))
            implementation(kotlin("test"))
            implementation(libs.org.junit.jupiter)
            implementation(libs.org.junit.jupiter.api)
            implementation(libs.org.mockito.junit.jupiter)
            implementation(libs.org.mockito.kotlin)
            implementation(libs.com.google.truth)
            implementation(libs.kotlinx.coroutines.test)
            // The real org.json: the platform stub answers null, and the profile fixtures of :shared:tests need text
            implementation(libs.org.json.android)
            // Robolectric draws the screens for the pictures. The vintage engine runs its JUnit 4 tests.
            implementation(libs.org.robolectric)
            implementation(libs.jetbrains.compose.ui.test.junit4)
            implementation(libs.androidx.compose.ui.test.manifest)
            runtimeOnly(libs.org.junit.vintage.engine)
            runtimeOnly(libs.org.junit.platform.launcher)
        }
    }
}
