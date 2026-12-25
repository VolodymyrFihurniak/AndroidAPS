package app.aaps.plugins.nativecgm.compose

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.StringKey
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.LocalPreferences
import app.aaps.core.ui.compose.LocalProfileUtil
import app.aaps.plugins.dexcomg7.driver.identity.G7Gs1ApplicatorParser
import app.aaps.plugins.dexcomg7.driver.scan.G7ScanResult
import app.aaps.plugins.nativecgm.SensorNfc
import app.aaps.plugins.nativecgm.driver.SensorError
import app.aaps.plugins.nativecgm.driver.SensorErrorKind
import app.aaps.plugins.nativecgm.driver.SensorFamily
import app.aaps.plugins.nativecgm.driver.SensorHint
import app.aaps.plugins.nativecgm.driver.SensorPhase
import app.aaps.plugins.nativecgm.driver.SensorProblem
import app.aaps.plugins.nativecgm.driver.SensorReading
import app.aaps.plugins.nativecgm.driver.SensorSnapshot
import app.aaps.plugins.nativecgm.driver.libre2.LibreScanResult
import app.aaps.plugins.nativecgm.driver.libre3.LibreViewLogin
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * autoISF build: draws the sensor screens in every state, in Ukrainian, to `build/screenshots` of this module, and checks
 * the buttons that do something. Run with `./gradlew :plugins:source:nativecgm:testAndroidHostTest`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "uk-w393dp-h850dp-port-xxhdpi")
class SensorScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val preferences: Preferences = mock()
    private val dateUtil: DateUtil = mock()
    private val profileUtil: ProfileUtil = mock()
    private val minute = 60_000L
    private val day = 24 * 60 * minute

    /** 25 December 2026, 12:50 */
    private val now = 1_798_203_000_000L

    @Before
    fun setUp() {
        fun format(pattern: String, ms: Long) = SimpleDateFormat(pattern, Locale.forLanguageTag("uk")).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
        whenever(preferences.observe(StringKey.GeneralDarkMode)).thenReturn(MutableStateFlow("light"))
        whenever(preferences.get(UnitDoubleKey.OverviewHighMark)).thenReturn(10.0)
        whenever(preferences.get(UnitDoubleKey.OverviewLowMark)).thenReturn(4.0)
        whenever(profileUtil.units).thenReturn(GlucoseUnit.MMOL)
        whenever(profileUtil.fromMgdlToUnits(any(), any())).thenAnswer { it.getArgument<Double>(0) / 18.0 }
        whenever(profileUtil.fromMgdlToStringInUnits(anyOrNull(), any())).thenAnswer { String.format(Locale.forLanguageTag("uk"), "%.1f", it.getArgument<Double>(0) / 18.0) }
        whenever(dateUtil.timeString(any())).thenAnswer { format("HH:mm", it.getArgument(0)) }
        whenever(dateUtil.dateString(any())).thenAnswer { format("dd.MM.yy", it.getArgument(0)) }
        whenever(dateUtil.dateAndTimeString(any())).thenAnswer { format("dd.MM.yy HH:mm", it.getArgument(0)) }
    }

    private fun shot(name: String, dark: Boolean = false, title: String = "Датчик", content: @Composable () -> Unit) {
        if (dark) whenever(preferences.observe(StringKey.GeneralDarkMode)).thenReturn(MutableStateFlow("dark"))
        compose.setContent {
            CompositionLocalProvider(LocalPreferences provides preferences, LocalDateUtil provides dateUtil, LocalProfileUtil provides profileUtil) {
                AapsTheme {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        Column {
                            Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 64.dp, top = 18.dp, bottom = 10.dp))
                            content()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "sensor_$name${if (dark) "_dark" else ""}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun dexcom(phase: SensorPhase, startedAgo: Long = 3 * day, valueAgo: Long? = 2 * minute, contactAgo: Long? = 2 * minute) = SensorSnapshot(
        family = SensorFamily.DEXCOM_G7, model = "Dexcom G7 15 Day", serial = "123456789012", phase = phase, linked = contactAgo != null && phase != SensorPhase.NEEDS_SCAN,
        startedAtMs = now - startedAgo, warmupEndsAtMs = now - startedAgo + 62 * minute, endsAtMs = now - startedAgo + 15 * day + day / 2,
        lastReading = valueAgo?.let { SensorReading(now - it, 104.0, -0.4, fromHistory = false) }, lastContactMs = contactAgo?.let { now - it }
    )

    private fun sensor(
        phase: SensorPhase, startedAgo: Long = 3 * day - 90 * minute, valueAgo: Long? = 0, mgdl: Double = 122.0, rate: Double? = 1.5, contactAgo: Long? = 0,
        problem: SensorProblem? = null, temperature: Double? = 33.1
    ) = SensorSnapshot(
        family = SensorFamily.LIBRE_2, model = "Libre 2 Plus", serial = "3MH01AB2CDE", phase = phase, linked = contactAgo == 0L && phase != SensorPhase.NEEDS_SCAN,
        startedAtMs = now - startedAgo, warmupEndsAtMs = now - startedAgo + 60 * minute, endsAtMs = now - startedAgo + 15 * day,
        lastReading = valueAgo?.let { SensorReading(now - it, mgdl, rate, fromHistory = false) }, lastContactMs = contactAgo?.let { now - it },
        problem = problem, problemSinceMs = problem?.let { now - 24 * minute }, temperature = temperature
    )

    private val errors = listOf(
        SensorError(SensorErrorKind.TOO_COLD, "0xc000, 17.8 °C", now - 24 * minute, now - minute, 23),
        SensorError(SensorErrorKind.LINK_LOST, "NO_LINK, status 8", now - 190 * minute, now - 160 * minute, 3),
        SensorError(SensorErrorKind.LOGIN_REFUSED, "NO_LINK, status 19", now - 26 * 60 * minute, now - 26 * 60 * minute, 1),
        SensorError(SensorErrorKind.DAMAGED, "", now - 27 * 60 * minute, now - 27 * 60 * minute, 1),
        SensorError(SensorErrorKind.SCAN_MOVED, "READ, read blocks 12 failed", now - 3 * day, now - 3 * day + minute, 2)
    )

    private fun info(name: String, sensor: SensorSnapshot, dark: Boolean = false, bluetoothOn: Boolean = true, errors: List<SensorError> = emptyList(), fingerstick: String? = null, clicked: (String) -> Unit = {}) = shot(name, dark) {
        SensorInfoScreen(
            SensorInfoState(
                sensor, sensor.lastReading?.mgdl, now, bluetoothOn, if (sensor.family.isLibre()) 0.0 to 1.0 else null, errors,
                takesFingerstick = sensor.family in setOf(SensorFamily.MEDTRUM_NANO, SensorFamily.GLUTEC), fingerstick = fingerstick
            ),
            { clicked("scan") }, { clicked("new") }, { clicked("disconnect") }, { clicked("errors") }, { clicked("calibration") }, { clicked("fingerstick") }
        )
    }

    @Test fun dexcomCertificate() = shot("40_dexcom_certificate", title = "Dexcom G7 / ONE+") { CertificateScreen(refused = true, {}, {}) }
    @Test fun dexcomCode() = shot("41_dexcom_code", title = "Dexcom G7 / ONE+") { CodeScreen("", bluetoothOn = true, replacing = false, {}, {}, {}, {}) }
    @Test fun dexcomCodeTyped() = shot("41_dexcom_code_typed", dark = true, title = "Dexcom G7 / ONE+") { CodeScreen("4807", bluetoothOn = true, replacing = true, {}, {}, {}, {}) }
    @Test fun dexcomFind() = shot("42_dexcom_find", title = "Dexcom G7 / ONE+") {
        FindScreen(listOf(G7ScanResult("", "DXCM4k", -58), G7ScanResult("", "DX02aS", -84, phoneSlotHeld = true)), scanned = false, bluetoothOn = true, {}, {})
    }
    @Test fun dexcomWarmup() = info("43_dexcom_warmup", dexcom(SensorPhase.WARMING_UP, startedAgo = 21 * minute, valueAgo = null))
    @Test fun dexcomWorking() = info("44_dexcom_working", dexcom(SensorPhase.WORKING))
    @Test fun dexcomRefused() = info("45_dexcom_refused", dexcom(SensorPhase.NEEDS_SCAN, valueAgo = 40 * minute, contactAgo = 40 * minute))

    @Test
    fun aCodeOfFourDigitsLeadsOn() {
        val done = mutableListOf<String>()
        shot("41_dexcom_code_next") { CodeScreen("4807", bluetoothOn = true, replacing = false, { done += it }, { done += "scan" }, { done += "next" }, {}) }
        compose.onNodeWithText("Далі").performClick()
        assertEquals(listOf("next"), done)
        val scanned = G7Gs1ApplicatorParser.parse("0100386270001863211234567890123\u001d2404807")!!
        assertEquals(scanned, identityOf("4807", scanned))
        assertEquals(null, identityOf("1111", scanned)?.serial)
        assertEquals(null, identityOf("48", scanned))
    }

    @Test @Config(qualifiers = "uk-w393dp-h1150dp-port-xhdpi") fun choice() = shot("01_choice", title = "Новий датчик") { SensorChoiceScreen(emptyList(), now, {}, {}) }
    @Test fun scan() = shot("02_scan", title = "Libre 2 / 2 Plus") { SensorScanScreen(SensorNfc.State.READY, true, ScanProgress.Waiting, false, {}, {}) }
    @Test fun scanReading() = shot("02_scan_reading", title = "Libre 2 / 2 Plus") { SensorScanScreen(SensorNfc.State.READY, true, ScanProgress.Reading, false, {}, {}) }
    @Test fun scanProblem() = shot("02_scan_problem", title = "Libre 2 / 2 Plus") {
        SensorScanScreen(SensorNfc.State.READY, true, ScanProgress.Problem(LibreScanResult.Failed(LibreScanResult.Failed.Step.READ)), false, {}, {})
    }
    @Test fun scanNoNfc() = shot("02_scan_nfc_off", title = "Libre 2 / 2 Plus") { SensorScanScreen(SensorNfc.State.OFF, false, ScanProgress.Waiting, false, {}, {}) }
    @Test fun newSensor() = shot("03_new", title = "Libre 2 / 2 Plus") { NewSensorScreen(LibreScanResult.NotStarted("3MH01AB2CDE", "Libre 2 Plus", 60, 15 * 24 * 60), true, false, {}, {}) }

    // The families that are connected with a code or a name

    private fun connect(name: String, family: SensorFamily, input: ConnectInput = ConnectInput(), nearby: List<String> = emptyList(), clicked: (String) -> Unit = {}) =
        shot(name, title = SensorChoice.of(family).title) {
            ConnectScreen(connectForm(family)!!, input, nearby, bluetoothOn = true, replacing = false, { clicked("$it") }, { clicked("scan") }, { clicked(it.serial) }, {})
        }

    @Test fun connectMedtrum() = connect("50_connect_medtrum", SensorFamily.MEDTRUM_NANO, ConnectInput("1A2B3C4D"))
    @Test fun connectCareSens() = connect("51_connect_caresens", SensorFamily.CARESENS_AIR)
    @Test fun connectAccuChek() = connect("52_connect_accuchek", SensorFamily.ACCU_CHEK_SMARTGUIDE, ConnectInput(ACCU_CHEK_CODE, "123456"))
    @Test fun connectICan() = connect("53_connect_ican", SensorFamily.SINOCARE_ICAN)
    @Test @Config(qualifiers = "uk-w393dp-h1150dp-port-xhdpi") fun connectSibionics() = connect("54_connect_sibionics", SensorFamily.SIBIONICS, ConnectInput("AB12CD34"))
    @Test fun connectAiDex() = connect("55_connect_aidex", SensorFamily.AIDEX, nearby = listOf("222227A2BC", "222228X1YZ"))
    @Test fun connectAiDexF() = connect("55_connect_aidex_f", SensorFamily.AIDEX, ConnectInput("AiDEX F-222227A2BC"))
    @Test fun connectAnytime() = connect("56_connect_anytime", SensorFamily.ANYTIME, ConnectInput("SN0312345678"), nearby = listOf("SN0312345678"))
    @Test fun connectGlutec() = connect("57_connect_glutec", SensorFamily.GLUTEC, ConnectInput("MQ-0001"), nearby = listOf("MQ-0001"))

    // Libre 3: the scan with what is missing, the account, the number and the keys

    private fun libre3Scan(name: String, setup: Libre3Setup, dark: Boolean = false, problem: LibreScanResult? = null, clicked: (String) -> Unit = {}) = shot(name, dark, "Libre 3 / 3 Plus") {
        SensorScanScreen(SensorNfc.State.READY, true, problem?.let { ScanProgress.Problem(it) } ?: ScanProgress.Waiting, false, {}, {}) { Libre3SetupRows(setup, { clicked("account") }, { clicked("keys") }) }
    }

    private fun account(name: String, input: AccountInput = AccountInput(), has: Boolean = false, dark: Boolean = false, clicked: (String) -> Unit = {}) = shot(name, dark, "Акаунт LibreView") {
        Libre3AccountScreen(has, input, {}, { clicked("sign in") }, { clicked("$it") }, { clicked("forget") }, { clicked("done") })
    }

    private fun keys(name: String, setup: Libre3Setup, input: KeyInput = KeyInput(), dark: Boolean = false, clicked: (String) -> Unit = {}) = shot(name, dark, "Libre 3 / 3 Plus") {
        Libre3KeysScreen(setup, input, {}, { clicked("account $it") }, { clicked("file") }, { clicked("download") }, { clicked("remove") }, { clicked("done") })
    }

    private val nothing = Libre3Setup(0, hasAccount = false, useAccount = false)
    private val everything = Libre3Setup(2, hasAccount = true, useAccount = true)
    private val signIn = AccountInput("ivan@example.com", "made up")
    private val address = KeyInput(open = true, url = "https://example.com/libre3.json", sha256 = "0123456789abcdef".repeat(4))

    @Test fun libre3ScanEmpty() = libre3Scan("70_libre3_scan_empty", nothing)
    @Test fun libre3ScanEmptyDark() = libre3Scan("70_libre3_scan_empty", nothing, dark = true)
    @Test fun libre3ScanReady() = libre3Scan("70_libre3_scan_ready", everything)
    @Test @Config(qualifiers = "uk-w393dp-h1150dp-port-xhdpi") fun libre3ScanOther() =
        libre3Scan("70_libre3_scan_other_app", everything.copy(hasAccount = false, useAccount = false), problem = LibreScanResult.NotSupported(LibreScanResult.NotSupported.Kind.LIBRE_3_OTHER_APP))
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun libre3ScanSmall() = libre3Scan("75_small_scan", everything)

    @Test fun accountEmpty() = account("71_account_empty")
    @Test fun accountTyped() = account("71_account_typed", signIn)
    @Test fun accountTypedDark() = account("71_account_typed", signIn, dark = true)
    @Test fun accountAsking() = account("71_account_asking", signIn.copy(asking = true))
    @Test fun accountRefused() = account("71_account_refused", signIn.copy(password = "", problem = LibreViewLogin.Result.Refused("notAuthenticated")))
    @Test fun accountLocked() = account("71_account_locked", signIn.copy(password = "", problem = LibreViewLogin.Result.Locked(300)), dark = true)
    @Test fun accountManual() = account("71_account_manual", AccountInput(manual = true, id = "0a1b2c3d-4e5f"))
    @Test fun accountHas() = account("71_account_has", has = true)
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun accountSmall() = account("75_small_account", signIn)

    @Test fun keysNone() = keys("72_keys_none", nothing)
    @Test fun keysNoneDark() = keys("72_keys_none", nothing, dark = true)
    @Test @Config(qualifiers = "uk-w393dp-h1000dp-port-xhdpi") fun keysAddress() = keys("72_keys_address", nothing, address)
    @Test @Config(qualifiers = "uk-w393dp-h1000dp-port-xhdpi") fun keysOtherFile() = keys("72_keys_other_file", nothing, address.copy(sha256 = "0123", problem = KeyProblem.OTHER_FILE), dark = true)
    @Test fun keysHas() = keys("72_keys_has", everything)
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun keysSmall() = keys("75_small_keys", everything)

    @Test
    fun thePasswordIsNotShown() {
        account("71_account_password", signIn)
        fun drawn(text: String) = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(text))).fetchSemanticsNodes().size
        assertEquals(0, drawn("made up"))
        assertEquals(1, drawn("•".repeat("made up".length)))
        assertEquals(1, drawn("ivan@example.com"))
    }

    @Test
    fun anAccountIdIsSavedOnlyWhenItIsWhole() {
        val clicked = mutableListOf<String>()
        account("71_account_manual_whole", AccountInput(manual = true, id = "123456789")) { clicked += it }
        compose.onNodeWithText("Зберегти").performClick()
        assertThat(clicked).containsExactly("123456789")
    }

    @Test
    fun theKeysAreDownloadedOnlyFromAWholeAddress() {
        val clicked = mutableListOf<String>()
        keys("72_keys_address_click", nothing, address) { clicked += it }
        compose.onNodeWithText("Завантажити").performClick()
        assertThat(clicked).containsExactly("download")
    }

    @Test
    fun aHalfAddressHasNoButton() {
        keys("72_keys_address_half", nothing, address.copy(sha256 = "0123"))
        compose.onNodeWithText("Завантажити").assertDoesNotExist()
    }

    @Test fun fingerstick() = shot("60_fingerstick", title = "Проба з пальця") { FingerstickScreen("9,8", 9.8 * 18, 122.0, {}, {}, {}) }

    private fun other(family: SensorFamily, model: String, phase: SensorPhase, problem: SensorProblem? = null, hint: SensorHint? = null, startedAgo: Long? = 3 * day, valueAgo: Long? = minute) = SensorSnapshot(
        family = family, model = model, serial = "MADEUP01", phase = phase, linked = startedAgo != null, startedAtMs = startedAgo?.let { now - it } ?: 0,
        warmupEndsAtMs = startedAgo?.let { now - it + 60 * minute } ?: 0, endsAtMs = startedAgo?.let { now - it + 14 * day } ?: 0,
        lastReading = valueAgo?.let { SensorReading(now - it, 122.0, null, fromHistory = false) }, lastContactMs = startedAgo?.let { now - minute },
        problem = problem, problemSinceMs = problem?.let { now - 4 * minute }, hint = hint
    )

    @Test fun otherConnecting() = info("61_other_connecting", other(SensorFamily.CARESENS_AIR, "CareSens Air", SensorPhase.CONNECTING, startedAgo = null, valueAgo = null))
    @Test fun otherNeedsFingerstick() = info(
        "62_other_needs_fingerstick", other(SensorFamily.MEDTRUM_NANO, "Medtrum TouchCare Nano", SensorPhase.NO_VALUE, SensorProblem.NEEDS_CALIBRATION, startedAgo = 34 * minute, valueAgo = null)
    )
    @Test fun otherHint() = info("63_other_hint", other(SensorFamily.GLUTEC, "Glutec MQ", SensorPhase.WORKING, hint = SensorHint.WITHOUT_CORRECTION), fingerstick = "6,8, 09:15")

    @Test
    fun aSensorIsConnectedOnlyWithAWholeCode() {
        val clicked = mutableListOf<String>()
        connect("52_connect_accuchek_button", SensorFamily.ACCU_CHEK_SMARTGUIDE, ConnectInput(ACCU_CHEK_CODE, "123456")) { clicked += it }
        compose.onNodeWithText("Підключити").performClick()
        assertThat(clicked).containsExactly("AB123456789")

        fun form(family: SensorFamily) = connectForm(family)!!
        SensorFamily.entries.mapNotNull { connectForm(it) }.forEach { assertEquals(null, it.sensor(ConnectInput())) }
        assertEquals(null, form(SensorFamily.ACCU_CHEK_SMARTGUIDE).sensor(ConnectInput(ACCU_CHEK_CODE, "12")))
        assertEquals(null, form(SensorFamily.ACCU_CHEK_SMARTGUIDE).scanned(ConnectInput(), "4006381333931"))
        assertEquals(ACCU_CHEK_CODE, form(SensorFamily.ACCU_CHEK_SMARTGUIDE).scanned(ConnectInput(), ACCU_CHEK_CODE)?.code)
        // Which kind of Sibionics it is cannot be seen from the name, so the user says it
        val sibionics = form(SensorFamily.SIBIONICS)
        assertEquals("", sibionics.typeOf(ConnectInput("AB12CD34")))
        assertEquals("gs3", sibionics.typeOf(ConnectInput("AB12CD34", type = "gs3")))
    }

    @Test
    fun aFingerstickIsTakenWithAComma() {
        assertEquals(5.6, typedValue("5,6"))
        assertEquals(5.6, typedValue("5.6"))
        assertEquals(null, typedValue("5,6,"))
    }

    @Test fun warmup() = info("10_warmup", sensor(SensorPhase.WARMING_UP, startedAgo = 22 * minute, valueAgo = null, temperature = 32.4))
    @Test fun working() = info("11_working", sensor(SensorPhase.WORKING))
    @Test fun workingDark() = info("11_working", sensor(SensorPhase.WORKING), dark = true)
    @Test fun lost() = info("12_lost", sensor(SensorPhase.SIGNAL_LOST, valueAgo = 12 * minute, contactAgo = 12 * minute), errors = errors.drop(1))
    @Test fun noValue() = info("13_no_value", sensor(SensorPhase.NO_VALUE, valueAgo = 24 * minute, mgdl = 106.0, problem = SensorProblem.TOO_COLD, temperature = 17.8), errors = errors)
    @Test fun noValueDark() = info("13_no_value", sensor(SensorPhase.NO_VALUE, valueAgo = 24 * minute, mgdl = 106.0, problem = SensorProblem.TOO_COLD, temperature = 17.8), dark = true, errors = errors)
    @Test fun needsScan() = info("14_needs_scan", sensor(SensorPhase.NEEDS_SCAN, valueAgo = 9 * minute, mgdl = 130.0, contactAgo = 9 * minute), errors = errors.drop(2))
    @Test fun ended() = info("15_ended", sensor(SensorPhase.ENDED, startedAgo = 15 * day + 10 * minute, valueAgo = 10 * minute, mgdl = 146.0, contactAgo = 10 * minute))
    @Test fun lastDay() = info("16_last_day", sensor(SensorPhase.WORKING, startedAgo = 14 * day + 6 * 60 * minute))
    @Test fun bluetoothOff() = info("17_bluetooth_off", sensor(SensorPhase.SIGNAL_LOST, valueAgo = 12 * minute, contactAgo = 12 * minute), bluetoothOn = false)

    @Test fun errorList() = shot("20_errors", title = "Помилки датчика") { SensorErrorsScreen(errors) {} }
    @Test fun errorListDark() = shot("20_errors", dark = true, title = "Помилки датчика") { SensorErrorsScreen(errors) {} }
    @Test fun noErrors() = shot("21_no_errors", title = "Помилки датчика") { SensorErrorsScreen(emptyList()) {} }
    @Test @Config(qualifiers = "uk-w393dp-h5200dp-port-xhdpi") fun everyError() = shot("22_every_error", title = "Помилки датчика") {
        SensorErrorsScreen(SensorErrorKind.entries.map { SensorError(it, "status 0", now, now, 1) }) {}
    }

    // A narrow phone with big letters
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun workingSmall() = info("30_working_small", sensor(SensorPhase.WORKING), errors = errors)
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun warmupSmall() = info("30_warmup_small", sensor(SensorPhase.WARMING_UP, startedAgo = 22 * minute, valueAgo = null))
    @Test @Config(qualifiers = "uk-w320dp-h700dp-port-xhdpi", fontScale = 1.5f) fun scanSmall() = shot("30_scan_small") { SensorScanScreen(SensorNfc.State.READY, true, ScanProgress.Waiting, false, {}, {}) }

    @Test
    fun theButtonsOfAWorkingSensor() {
        val clicked = mutableListOf<String>()
        info("11_working", sensor(SensorPhase.WORKING)) { clicked += it }
        compose.onNodeWithText("Сканувати ще раз").performClick()
        compose.onNodeWithText("Від'єднати датчик").performClick()
        compose.onNodeWithText("Помилки датчика").performScrollTo().performClick()
        compose.onNodeWithText("Калібрування й згладжування").performScrollTo().performClick()
        assertThat(clicked).containsExactly("scan", "disconnect", "errors", "calibration").inOrder()
    }

    @Test
    fun theCopiedListHasNoSerialNumber() {
        val text = errorsAsText(errors, sensor(SensorPhase.NO_VALUE), dateUtil)
        assertThat(text).contains("TOO_COLD x23  0xc000, 17.8 °C")
        assertThat(text).contains("Libre 2 Plus, NO_VALUE")
        assertThat(text).doesNotContain("3MH01AB2CDE")
    }

    private companion object {

        const val ACCU_CHEK_CODE = "0104015630982343112512011726120121AB123456789"
    }
}
