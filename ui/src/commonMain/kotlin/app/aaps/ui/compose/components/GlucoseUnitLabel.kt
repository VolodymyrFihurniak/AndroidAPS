package app.aaps.ui.compose.components

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings

/**
 * The glucose unit in the language of the app.
 *
 * autoISF build: [GlucoseUnit.displayLabel] is always English, so a dialog said "mmol/L" while the main
 * screen said the same unit in the user's language.
 */
internal val GlucoseUnit.labelRef: TextRef
    get() = when (this) {
        GlucoseUnit.MGDL -> CoreUiStrings.mgdl
        GlucoseUnit.MMOL -> CoreUiStrings.mmol
    }
