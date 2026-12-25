package app.aaps.core.ui.compose.navigation

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Color palette for UI elements.
 * Provides consistent color coding for element types, display indicators, and graph overlays.
 * Action-type colors are mapped via [color]; graph-only colors are used directly.
 */
data class ElementColors(
    val insulin: Color,
    val carbs: Color,
    val extendedBolus: Color,
    val tempBasal: Color,
    val tempTarget: Color,
    val profileSwitch: Color,
    val careportal: Color, // Deprecated: use note or question instead. Remove after migration.
    val runningMode: Color,
    val userEntry: Color,
    val loop: Color,
    val pump: Color,
    val aaps: Color,
    val cgmXdrip: Color,
    val cgmDex: Color,
    val calibration: Color,
    val quickWizard: Color,
    val bgCheck: Color,
    val exercise: Color,
    val announcement: Color,
    val cob: Color,
    val sensitivity: Color,
    val automation: Color,
    // New fields for ElementType
    val bolusWizard: Color,
    val note: Color,
    val question: Color,
    val deviceMaintenance: Color,
    val siteRotation: Color,
    val settings: Color,
    // Navigation screens
    val treatments: Color,
    val statistics: Color,
    val scene: Color,               // scenes / situation presets
    val navigation: Color,          // history browser, setup wizard, maintenance, configuration
    // Graph overlay colors (no ElementType)
    val activity: Color,
    // Running mode belt graph background colors (no ElementType)
    val loopClosed: Color,
    val loopOpened: Color,
    val loopLgs: Color,
    val loopDisabled: Color,
    val loopSuperBolus: Color,
    val loopDisconnected: Color,
    val loopSuspended: Color
)

/**
 * Light mode color scheme for basic elements.
 * Colors match the light theme values from colors.xml.
 *
 * autoISF build: the colours the user sees most (BG ranges, predictions, warnings, loop) are of the palette of `AapsTheme` the
 * user chose: all of the same lightness and a little muted, so they do not fight each other. The comments after the
 * values still name the AAPS colour each one replaced.
 */
val LightElementColors = ElementColors(
    insulin = Color(0xFF1F62C9),         // insulin - bolus
    carbs = Color(0xFFA84B00),           // colorCarbsButton
    extendedBolus = Color(0xFF1F62C9),   // extendedBolus
    tempBasal = Color(0xFF1F62C9),       // actionBasal
    tempTarget = Color(0xFF6F3BB8),      // tempTargetConfirmation
    profileSwitch = Color(0xFF000000),   // profileSwitch (black for light mode)
    careportal = Color(0xFF4A5A5E),
    runningMode = Color(0xFF0A7A70),     // hardcoded in drawable
    userEntry = Color(0xFF4A5A5E),       // userOption
    loop = Color(0xFF0A7A70),            // loop
    pump = Color(0xFF4A5A5E),            // pump
    aaps = Color(0xFF4A5A5E),            // AAPS
    cgmXdrip = Color(0xFF4A5A5E),        // colorCalibrationButton
    cgmDex = Color(0xFF4A5A5E),          // byodaGray
    calibration = Color(0xFF4A5A5E),     // colorCalibrationButton
    quickWizard = Color(0xFFA84B00),     // colorQuickWizardButton
    bgCheck = Color(0xFF4A5A5E),         // calibrationButtonColor
    exercise = Color(0xFF6F3BB8),        // exercise
    announcement = Color(0xFF4A5A5E),    // announcement
    cob = Color(0xFFA84B00),             // deep orange — distinct from COB line (#FB8C00)
    sensitivity = Color(0xFF0A7A70),     // teal — autosens icon color
    automation = Color(0xFF6F3BB8),      // green — same as userEntry light
    bolusWizard = Color(0xFF4A5A5E),     // moved from generalColors.calculator
    note = Color(0xFF4A5A5E),            // was careportal
    question = Color(0xFF4A5A5E),        // distinct from note — amber/orange
    deviceMaintenance = Color(0xFF4A5A5E), // blue-grey — sensor/battery/cannula
    siteRotation = Color(0xFF4A5A5E),    // indigo
    settings = Color(0xFF4A5A5E),         // blue-grey 600 — distinct from pump grey
    scene = Color(0xFF6F3BB8),             // purple 700 — distinct from all other element colors
    // Navigation screens
    treatments = Color(0xFF4A5A5E),       // teal 600
    statistics = Color(0xFF4A5A5E),       // indigo 400
    navigation = Color(0xFF4A5A5E),       // blue-grey 500
    // Graph overlay colors
    activity = Color(0xFF6F3BB8),         // activity — yellow-green
    // Running mode belt graph background colors
    loopClosed = Color(0xFF0A7A70),       // green — normal operating state
    loopOpened = Color(0xFF1F62C9),       // blue
    loopLgs = Color(0xFF6F3BB8),          // purple
    loopDisabled = Color(0xFF8A0A30),     // red
    loopSuperBolus = Color(0xFFA84B00),   // orange
    loopDisconnected = Color(0xFF4A5A5E), // gray
    loopSuspended = Color(0xFF8A5200),    // yellow
)

/**
 * Dark mode color scheme for basic elements.
 * Colors match the dark theme values from colors.xml (night folder).
 *
 * autoISF build: the colours the user sees most (BG ranges, predictions, warnings, loop) are of the palette of `AapsTheme` the
 * user chose: all of the same lightness and a little muted, so they do not fight each other. The comments after the
 * values still name the AAPS colour each one replaced.
 */
val DarkElementColors = ElementColors(
    insulin = Color(0xFF7EB0FF),         // insulin - bolus
    carbs = Color(0xFFFFA24D),           // colorCarbsButton (night)
    extendedBolus = Color(0xFF7EB0FF),   // extendedBolus (night)
    tempBasal = Color(0xFF7EB0FF),       // actionBasal
    tempTarget = Color(0xFFC29BFF),      // tempTargetConfirmation (night)
    profileSwitch = Color(0xFFFFFFFF),   // profileSwitch (white for dark mode)
    careportal = Color(0xFFA9B8BB),
    runningMode = Color(0xFF5CCFC0),     // hardcoded in drawable
    userEntry = Color(0xFFA9B8BB),       // userOption (night)
    loop = Color(0xFF5CCFC0),            // loop
    pump = Color(0xFFA9B8BB),            // pump
    aaps = Color(0xFFA9B8BB),            // AAPS
    cgmXdrip = Color(0xFFA9B8BB),        // colorCalibrationButton
    cgmDex = Color(0xFFA9B8BB),          // byodaGray (night)
    calibration = Color(0xFFA9B8BB),     // colorCalibrationButton
    quickWizard = Color(0xFFFFA24D),     // colorQuickWizardButton (night)
    bgCheck = Color(0xFFA9B8BB),         // calibrationButtonColor
    exercise = Color(0xFFC29BFF),        // exercise
    announcement = Color(0xFFA9B8BB),    // announcement
    cob = Color(0xFFFFA24D),             // soft salmon — distinct from COB line (#FFB74D)
    sensitivity = Color(0xFF5CCFC0),     // teal — autosens icon color
    automation = Color(0xFFC29BFF),      // green — same as userEntry dark
    bolusWizard = Color(0xFFA9B8BB),     // moved from generalColors.calculator (night)
    note = Color(0xFFA9B8BB),            // was careportal
    question = Color(0xFFA9B8BB),        // distinct from note — warm amber
    deviceMaintenance = Color(0xFFA9B8BB), // blue-grey (night)
    siteRotation = Color(0xFFA9B8BB),    // indigo (night)
    settings = Color(0xFFA9B8BB),         // blue-grey 400 (night)
    scene = Color(0xFFC29BFF),             // purple 200 (night) — distinct from all other element colors
    // Navigation screens
    treatments = Color(0xFFA9B8BB),       // teal 400 (night)
    statistics = Color(0xFFA9B8BB),       // indigo 300 (night)
    navigation = Color(0xFFA9B8BB),       // blue-grey 300 (night)
    // Graph overlay colors
    activity = Color(0xFFC29BFF),         // activity — yellow-green
    // Running mode belt graph background colors
    loopClosed = Color(0xFF5CCFC0),       // green — normal operating state
    loopOpened = Color(0xFF7EB0FF),       // blue
    loopLgs = Color(0xFFC29BFF),          // purple
    loopDisabled = Color(0xFFFF8FA8),     // red
    loopSuperBolus = Color(0xFFFFA24D),   // orange
    loopDisconnected = Color(0xFFA9B8BB), // gray
    loopSuspended = Color(0xFFFFC94D),    // yellow
)

/**
 * CompositionLocal providing treatment icon colors based on current theme (light/dark).
 * Accessed via AapsTheme.treatmentIconColors in composables.
 */
internal val LocalElementColors = compositionLocalOf { LightElementColors }
