import java.text.SimpleDateFormat
import java.util.Date

plugins {
    alias(libs.plugins.compose.compiler)
    id("com.android.application")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("android-app-dependencies")
    id("test-app-dependencies")
    id("jacoco-app-dependencies")
    // Metro must be applied here too: createGraphFactory is a compiler intrinsic, not a library call, so
    // the module that CREATES a graph needs the plugin. Koin needed no such thing (koinApplication is
    // an ordinary function) and kotlin-inject only needed the generated create() on the classpath.
    // It must come AFTER the plugin that registers the kotlin extension, or it fails to apply.
    alias(libs.plugins.metro)
}

repositories {
    mavenCentral()
    google()
}

fun generateDate(): String {
    val stringBuilder: StringBuilder = StringBuilder()
    // showing only date prevents app to rebuild everytime
    stringBuilder.append(SimpleDateFormat("yyyy.MM.dd").format(Date()))
    return stringBuilder.toString()
}

fun isMaster(): Boolean = !Versions.appVersion.contains("-")

// The git facts come from buildSrc `Git.kt`, shared with the other shells. Read once each, because
// every read starts git.
val gitBuild = providers.gitDescribe()
val gitAllCommitted = providers.gitAllCommitted()


/**
 * Which module owns which string names, generated rather than hand written.
 *
 * Android resolves through AAPT, so this registers the `R.string` id maps and every translation
 * keeps working. The list is `StringOwnerModules.ALL`, shared with the desktop and iOS shells, so a
 * module cannot be registered on one platform and forgotten on another.
 */
val generateAppStringOwners = tasks.register<GenerateStringOwnerRegistryTask>("generateAppStringOwners") {
    owners.set(StringOwnerModules.ALL)
    packageName.set("app.aaps.di")
    objectName.set("GeneratedStringOwners")
    useResourceIds.set(true)
    outputDir.set(layout.buildDirectory.dir("generated/stringOwners"))
}

// AGP will not take a Provider through the SourceSet API, so the directory is attached per variant.
// addGeneratedSourceDirectory also wires the task dependency, which a bare srcDir would not.
androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(generateAppStringOwners, GenerateStringOwnerRegistryTask::outputDir)
    }
}
// autoISF build: `-PaapsTestApp` builds the full app under its own id and name, so that it installs next to the real
// AAPS and cannot replace it or touch its data. For testing with the test pump and the test sensor.
// `-PaapsSensorTest` does the same under another id, for the sensors that AAPS reads itself.
val sensorTestApp = providers.gradleProperty("aapsSensorTest").isPresent
val testApp = sensorTestApp || providers.gradleProperty("aapsTestApp").isPresent
// `-PaapsTrial` builds the same app and the same AAPSClient as always, without the test pump and the test sensor, only under
// their own ids, names and icons. They install next to the working apps, to try a new version there first.
// The ids in `wear` and `wear/watchfacepush` follow, because a watch only talks to the phone app with its own id.
val trialApp = !testApp && providers.gradleProperty("aapsTrial").isPresent

android {

    namespace = "app.aaps"

    defaultConfig {
        minSdk = Versions.minSdk
        targetSdk = Versions.targetSdk

        buildConfigField("String", "VERSION", "\"$version\"")
        buildConfigField("String", "BUILDVERSION", "\"$gitBuild-${generateDate()}\"")
        buildConfigField("String", "REMOTE", "\"${providers.gitRemoteUrl()}\"")
        buildConfigField("String", "HEAD", "\"$gitBuild\"")
        buildConfigField("String", "COMMITTED", "\"$gitAllCommitted\"")
        // autoISF build: the test sensor and the test pump exist only in the separate test apps
        buildConfigField("boolean", "TEST_DEVICES", "$testApp")

        // Runner for instrumentation tests in this module.
        testInstrumentationRunner = "app.aaps.runners.AapsTestRunner"
    }

    flavorDimensions += "standard"
    productFlavors {
        create("full") {
            isDefault = true
            applicationId = when {
                sensorTestApp -> "info.nightscout.androidaps.sensortest"
                testApp       -> "info.nightscout.androidaps.test"
                trialApp      -> "info.nightscout.androidaps.trial"
                else          -> "info.nightscout.androidaps"
            }
            dimension = "standard"
            resValue("string", "app_name", if (sensorTestApp) "AAPS Sensor" else if (testApp) "AAPS Test" else if (trialApp) "AAPS Тест" else "AAPS")
            versionName = Versions.appVersion
            manifestPlaceholders["appIcon"] = if (trialApp) "@mipmap/ic_trial" else "@mipmap/ic_launcher"
            manifestPlaceholders["appIconRound"] = if (trialApp) "@mipmap/ic_trial" else "@mipmap/ic_launcher_round"
        }
        create("pumpcontrol") {
            applicationId = "info.nightscout.aapspumpcontrol"
            dimension = "standard"
            resValue("string", "app_name", "Pumpcontrol")
            versionName = Versions.appVersion + "-pumpcontrol"
            manifestPlaceholders["appIcon"] = "@mipmap/ic_pumpcontrol"
            manifestPlaceholders["appIconRound"] = "@null"
        }
        create("aapsclient") {
            applicationId = if (trialApp) "info.nightscout.aapsclient.trial" else "info.nightscout.aapsclient"
            dimension = "standard"
            // Short, so that the word stays whole under the icon
            resValue("string", "app_name", if (trialApp) "Client Тест" else "AAPSClient")
            versionName = Versions.appVersion + "-aapsclient"
            manifestPlaceholders["appIcon"] = if (trialApp) "@mipmap/ic_client_trial" else "@mipmap/ic_yellowowl"
            manifestPlaceholders["appIconRound"] = if (trialApp) "@mipmap/ic_client_trial" else "@mipmap/ic_yellowowl"
        }
        create("aapsclient2") {
            applicationId = "info.nightscout.aapsclient2"
            dimension = "standard"
            resValue("string", "app_name", "AAPSClient2")
            versionName = Versions.appVersion + "-aapsclient2"
            manifestPlaceholders["appIcon"] = "@mipmap/ic_blueowl"
            manifestPlaceholders["appIconRound"] = "@mipmap/ic_blueowl"
        }
        create("aapsclient3") {
            applicationId = "info.nightscout.aapsclient3"
            dimension = "standard"
            resValue("string", "app_name", "AAPSClient3")
            versionName = Versions.appVersion + "-aapsclient3"
            manifestPlaceholders["appIcon"] = "@mipmap/ic_greenowl"
            manifestPlaceholders["appIconRound"] = "@mipmap/ic_greenowl"
        }
    }

    useLibrary("org.apache.http.legacy")

    buildFeatures {
        buildConfig = true
        compose = true
        resValues = true
    }


    sourceSets {
        // autoISF build: the test apps give up the permission that the real AAPS on the phone owns
        if (testApp || trialApp) getByName("release") { manifest.srcFile("src/testApp/AndroidManifest.xml") }
        if (trialApp) getByName("main") { res.directories.add("src/trial/res") }

        getByName("aapsclient2") { kotlin.directories.add("src/aapsclient/kotlin") }
        getByName("aapsclient3") { kotlin.directories.add("src/aapsclient/kotlin") }

        // Instrumented tests that drive one pump, added only where that pump is in the build. An e2e
        // test for a Dana emulator has nothing to test without :pump:dana:danar, so it should not compile
        // there - and before this it did not compile for a follower either, it just failed unnoticed
        // because CI only builds `full`: :app:compileAapsclientDebugAndroidTestKotlin was red on dev
        // with "Unresolved reference 'dana'".
        //
        // Keyed on the module being in settings.gradle, the same single source of truth the driver
        // dependencies above are derived from, so removing a pump takes its tests with it. Dana R and
        // Dana RS are separate keys so either one can be removed alone; `dana/common` holds the base
        // class both use and needs only :pump:dana:common.
        val pumpTestSources = mapOf(
            ":pump:carelevo" to "src/androidTestPumps/carelevo/kotlin",
            ":pump:dana:common" to "src/androidTestPumps/dana/common/kotlin",
            ":pump:dana:danar" to "src/androidTestPumps/dana/danar/kotlin",
            ":pump:dana:danars" to "src/androidTestPumps/dana/danars/kotlin",
            ":pump:diaconn" to "src/androidTestPumps/diaconn/kotlin",
            ":pump:equil" to "src/androidTestPumps/equil/kotlin"
        )
        listOf("androidTestFull", "androidTestPumpcontrol").forEach { name ->
            findByName(name)?.let { set ->
                pumpTestSources.forEach { (path, dir) ->
                    if (rootProject.findProject(path) != null) set.kotlin.directories.add(dir)
                }
            }
        }
    }
}

allprojects {
    repositories {
    }
}

dependencies {
    implementation(project(":shared:impl"))
    implementation(project(":core:data"))
    implementation(project(":core:objects"))
    implementation(project(":core:interfaces"))
    implementation(project(":core:keys"))
    implementation(project(":core:nssdk"))
    implementation(project(":core:utils"))
    implementation(project(":core:ui"))
    implementation(project(":ui"))
    // The shell carries the navigation graph and, with it, the feature plugins - as `api`, so the DI
    // graph built here still sees every plugin that self-registers into the plugin map.
    implementation(project(":appshell"))
    implementation(project(":implementation"))
    implementation(project(":database:impl"))
    implementation(project(":database:persistence"))
    implementation(project(":pump:virtual"))
    implementation(project(":workflow"))

    // Pump drivers — only for full + pumpcontrol flavors. Derived from the :pump:* modules included
    // in settings.gradle (single source of truth) minus one exception:
    //  - :pump:virtual is @AllConfigs (all flavors) and is wired above as a plain implementation,
    //    so listing it again per flavor would declare it twice for different configurations.
    // buildFile.exists() skips the phantom :pump:omnipod and :pump:dana containers Gradle
    // auto-creates from the nested :pump:omnipod:* and :pump:dana:* includes (they have no build
    // script / no consumable variant).
    //
    // Support modules nested under a driver (:pump:combov2:comboctl, :pump:omnipod:common,
    // :pump:dana:common, and the :protocol and :emulator modules of carelevo, equil and the Dana
    // drivers) need NO exception. They arrive transitively through their driver anyway, and naming
    // the same project path twice resolves to one node in the graph rather than two copies -
    // verified by building an APK with comboctl un-excluded. Keeping
    // them out of this list would only be tidiness, and it is tidiness that has to be maintained by
    // hand every time a module is added.
    val pumpExclusions = setOf(":pump:virtual")
    rootProject.subprojects
        .filter { it.path.startsWith(":pump:") && it.path !in pumpExclusions && it.buildFile.exists() }
        .forEach {
            "fullImplementation"(project(it.path))
            "pumpcontrolImplementation"(project(it.path))
        }

    implementation(libs.androidx.core)
    implementation(libs.androidx.lifecycle.process)

    testImplementation(project(":shared:tests"))
    androidTestImplementation(project(":shared:tests"))
    androidTestImplementation(libs.androidx.test.rules)
    // UiAutomator for the in-process E2E UI test (app/src/androidTest/.../e2e). Drives the real
    // Compose UI via the accessibility bridge.
    androidTestImplementation(libs.androidx.test.uiautomator)
    // Initializes WorkManager for instrumented tests (BaseTestApp), since the production
    // Configuration.Provider/manifest initializer do not apply under the test application.
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.org.skyscreamer.jsonassert)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    // Rhino is needed by the openAPS adapter test fixtures under app/src/androidTest
    // (these files reference org.mozilla.javascript.* classes directly).
    androidTestImplementation(libs.org.mozilla.rhino)

    debugImplementation(libs.com.squareup.leakcanary.android)




    // MainApp
    implementation(libs.com.uber.rxdogtag2.rxdogtag)
    // Remote config
    api(libs.com.google.firebase.config)
    // Navigation Compose
    api(libs.jetbrains.androidx.compose.navigation)
}


println("-------------------")
println("isMaster: ${isMaster()}")
val gitAvailable = providers.gitAvailable()
println("gitAvailable: $gitAvailable")
println("allCommitted: $gitAllCommitted")
println("-------------------")
if (!gitAvailable) {
    throw GradleException("GIT system is not available. On Windows try to run Android Studio as an Administrator. Check if GIT is installed and Studio have permissions to use it")
}
//if (isMaster() && !allCommitted()) {
//    throw GradleException("There are uncommitted changes. Clone sources again as described in wiki and do not allow gradle update")
//}
