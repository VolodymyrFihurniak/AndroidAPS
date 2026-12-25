package app.aaps.plugins.configuration.setupwizard

import app.aaps.core.keys.interfaces.TextRef
import app.aaps.plugins.configuration.ConfigurationStrings

/**
 * autoISF build: the stages of the first run. The wizard has up to 19 pages, and 19 circles on top of each said only that
 * it is long. Pages of one stage stand together, so a person knows what comes and what to have at hand.
 */
enum class SetupStage(val title: TextRef, val detail: TextRef) {

    PHONE(ConfigurationStrings.stage_phone, ConfigurationStrings.stage_phone_detail),
    SENSOR(ConfigurationStrings.stage_sensor, ConfigurationStrings.stage_sensor_detail),
    MASTER(ConfigurationStrings.stage_master, ConfigurationStrings.stage_master_detail),
    PROFILE(ConfigurationStrings.stage_profile, ConfigurationStrings.stage_profile_detail),
    PUMP(ConfigurationStrings.stage_pump, ConfigurationStrings.stage_pump_detail),
    ALGORITHM(ConfigurationStrings.stage_algorithm, ConfigurationStrings.stage_algorithm_detail)
}

/** Where a page is: [stage] is number [number] of [count], and the page is [page] of [pages] in it. All count from one. */
data class SetupPlace(val stage: SetupStage, val number: Int, val count: Int, val page: Int, val pages: Int)

/** The stages of a wizard with these pages, null for a page of none, such as the welcome. Each once, in their order. */
fun stagesOf(pages: List<SetupStage?>): List<SetupStage> = pages.filterNotNull().distinct()

/** The place of the page number [index] among [pages], or null for a page that is of no stage. */
fun setupPlace(pages: List<SetupStage?>, index: Int): SetupPlace? {
    val stage = pages.getOrNull(index) ?: return null
    val stages = stagesOf(pages)
    return SetupPlace(
        stage = stage,
        number = stages.indexOf(stage) + 1,
        count = stages.size,
        page = pages.take(index + 1).count { it == stage },
        pages = pages.count { it == stage }
    )
}
