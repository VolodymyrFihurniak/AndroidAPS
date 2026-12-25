plugins {
    id("kmp-android-library")
    id("kotlinx-serialization")
}

// The drivers of the sensors AAPS reads by itself, and their emulators: protocol and calculation only, all in
// commonMain, or in androidMain where it needs java.*. No screens, no database, no dependency injection: :plugins:source:nativecgm has those.
kotlin {
    android {
        namespace = "app.aaps.plugins.nativecgm.driver"
        withHostTest { isReturnDefaultValues = true }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:interfaces"))
            api(project.dependencies.platform(libs.kotlinx.serialization.bom))
            api(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            // Android is the only target of the Dexcom modules, so they cannot be in commonMain
            api(project(":plugins:source:dexcomg7:driver"))
            // A key file for Libre 3 can come packed
            implementation(libs.org.tukaani.xz)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(project(":plugins:source:dexcomg7:emulator"))
        }
    }
}
