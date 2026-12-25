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
            runtimeOnly(libs.org.junit.platform.launcher)
        }
    }
}
