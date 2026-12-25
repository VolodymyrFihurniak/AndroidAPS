package app.aaps.plugins.nativecgm.driver.sibionics

import app.aaps.plugins.nativecgm.driver.sibionics.SibionicsConstants.Variant
import java.util.Locale

/**
 * What the code on the box says of a sensor. The rules are those of Glucy 1.3.4-Alpha (SibionicsRegistry).
 *
 * @param display the name the maker's app shows
 * @param shortCode its last four characters hold the sensitivity of the sensor
 * @param bleName the name the sensor may advertise, or empty
 * @param probeCode the serial number of a Sibionics 2 sensor when that one holds the sensitivity
 */
internal class SibionicsCode(val display: String, val shortCode: String, val bleName: String, val probeCode: String = "", val serial: String = "") {

    companion object {

        private const val MAKER = "0697283164"
        private val BOX = Regex("^\u001D?01(\\d{14})11\\d{6}17\\d{6}10[A-Z0-9]{8,20}\u001D?21([A-Z0-9]{10,20})(?:\u001D?240([A-Z0-9]{8,20}))?\u001D?$")
        private val BOX_GS1_PRO = Regex("^\u001D?01\\d{14}\u001D?11\\d{6}\u001D?17\\d{6}\u001D?10([A-Z0-9]+?)\u001D?21([A-Z0-9]+?)\u001D?240([A-Z0-9]+)\u001D?$")

        /** Null when [text] is neither a code from a box of this maker nor a name of 8 to 20 letters and digits. */
        fun read(text: String, variant: Variant): SibionicsCode? {
            val payload = clean(text)
            val plain = SibionicsConstants.normalizeBleName(text)
            if (MAKER !in payload) return typed(plain, variant)
            val box = BOX.matchEntire(payload) ?: return null
            if (!checkDigit(box.groupValues[1])) return null
            if (variant == Variant.GS1PRO_CN) return gs1Pro(payload)
            // The code of a Sibionics 2 is taken for no other type. The other way round it cannot be told
            if (isSecond(box.groupValues[2]) && variant != Variant.SIBIONICS2) return null
            val name = nameInBox(payload, variant == Variant.SIBIONICS2) ?: return null
            val display = name.takeLast(11)
            val probe = if (variant == Variant.SIBIONICS2) box.groupValues[2].takeIf { SibionicsProbeSensitivity.tryDecode(it) != null }.orEmpty() else ""
            return SibionicsCode(display, display.take(8), batch(plain).orEmpty(), probe, box.groupValues[2])
        }

        /** Whether the code from a box is one of a Sibionics 2 for sure. Null when it is no code of these sensors. */
        fun isSibionics2(text: String): Boolean? = BOX.matchEntire(clean(text))?.takeIf { checkDigit(it.groupValues[1]) }?.let { isSecond(it.groupValues[2]) }

        /** Whether the sensitivity of the sensor is known, or the maker's default would have to do. */
        fun SibionicsCode.hasSensitivity(): Boolean = probeCode.isNotEmpty() || SibionicsSensitivity.tryDecode(shortCode) != null

        private fun typed(name: String, variant: Variant): SibionicsCode? {
            if (name.length !in 8..20) return null
            return SibionicsCode(name, SibionicsSensitivity.deriveShortCode(name, variant.fallbackShortCode), name.takeIf { it.length <= 16 }.orEmpty(), serial = name)
        }

        private fun gs1Pro(payload: String): SibionicsCode? {
            val (batch, serial, more) = BOX_GS1_PRO.matchEntire(payload)?.destructured ?: return null
            if (batch.length < 8 || serial.length < 8 || more.length < 8) return null
            val name = batch.drop(2).take(6) + more.takeLast(8).take(4)
            return SibionicsCode(name, more.takeLast(8), name, serial = serial)
        }

        private fun isSecond(serial: String) = serial.startsWith("P") || serial.startsWith("XPT") || SibionicsProbeSensitivity.tryDecode(serial) != null

        private fun checkDigit(gtin: String): Boolean {
            if (!gtin.startsWith(MAKER)) return false
            val sum = gtin.dropLast(1).reversed().mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 3 else 1 }.sum()
            return (10 - sum % 10) % 10 == gtin.last().digitToInt()
        }

        private fun nameInBox(payload: String, second: Boolean): String? {
            if (payload.length < 50) return null
            if (second) serialOfSecond(payload)?.let { return "1" + it.dropLast(1) }
            if (payload.length >= 65) return payload.dropLast(1).takeLast(16)
            val end = payload.length - 49
            val start = 16 - end
            if (start < 0) return null
            return SibionicsConstants.normalizeBleName(payload.substring(22, 22 + start) + payload.substring(49))
        }

        private fun serialOfSecond(payload: String): String? {
            val separated = payload.indexOf("\u001D21", startIndex = payload.indexOf(MAKER) + 10)
            val from = if (separated >= 0) separated + 3
            else {
                // Without the separators the batch number has to be passed first: "21" can also be a part of a date
                val batch = batchAt(payload) ?: return null
                val serial = payload.indexOf("21", startIndex = batch + 8)
                if (serial < 0 || serial - batch !in 8..16) return null
                serial + 2
            }
            return payload.drop(from).take(16).takeIf { it.length == 16 && it.startsWith("P") && it.all(Char::isLetterOrDigit) }
        }

        private fun batch(plain: String): String? {
            val from = batchAt(plain) ?: return null
            val serial = plain.indexOf("21", startIndex = from + 8)
            return plain.substring(from, if (serial > from) serial else plain.length).takeIf { it.length in 8..16 }
        }

        private fun batchAt(text: String): Int? {
            var at = text.indexOf("10", startIndex = text.indexOf(MAKER).coerceAtLeast(0) + MAKER.length)
            while (at >= 0) {
                val from = at + 2
                val serial = text.indexOf("21", startIndex = from + 8)
                if (serial > from && serial - from in 8..16 || text.length - from in 8..16) return from
                at = text.indexOf("10", startIndex = at + 1)
            }
            return null
        }

        private fun clean(text: String): String =
            text.trim().uppercase(Locale.US).removePrefix("]D2").replace("^]", "\u001D").filter { it.isLetterOrDigit() || it == '\u001D' }
    }
}
