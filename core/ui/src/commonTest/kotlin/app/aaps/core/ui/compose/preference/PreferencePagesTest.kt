package app.aaps.core.ui.compose.preference

import app.aaps.core.keys.BooleanKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.keys.IntKey
import app.aaps.core.keys.interfaces.TextRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** autoISF build: the order of a settings page, and the way to a setting that was searched for. */
class PreferencePagesTest {

    private val inner = PreferenceSubScreenDef(key = "inner", title = TextRef.Literal("Inner"), items = listOf(BooleanKey.AlertMissedBgReading))
    private val group = PreferenceSubScreenDef(key = "group", title = TextRef.Literal("Group"), items = listOf(IntKey.SafetyMaxCarbs, inner))
    private val other = PreferenceSubScreenDef(key = "other", title = TextRef.Literal("Other"))
    private val root = PreferenceSubScreenDef(key = "root", title = TextRef.Literal("Root"), items = listOf(DoubleKey.SafetyMaxBolus, group, other, BooleanKey.AlertCarbsRequired))

    @Test
    fun settingsAndGroupsKeepTheirOrder() {
        assertEquals(listOf(listOf(DoubleKey.SafetyMaxBolus), listOf(group, other), listOf(BooleanKey.AlertCarbsRequired)), root.items.inBlocks())
        assertEquals(emptyList(), other.items.inBlocks())
    }

    @Test
    fun theWayToASettingNamesEveryPage() {
        assertEquals(emptyList(), pathTo(root, DoubleKey.SafetyMaxBolus.key))
        assertEquals(listOf("group"), pathTo(root, IntKey.SafetyMaxCarbs.key))
        assertEquals(listOf("group", "inner"), pathTo(root, BooleanKey.AlertMissedBgReading.key))
        assertNull(pathTo(root, "not there"))
        assertNull(pathTo(root, null))
    }
}
