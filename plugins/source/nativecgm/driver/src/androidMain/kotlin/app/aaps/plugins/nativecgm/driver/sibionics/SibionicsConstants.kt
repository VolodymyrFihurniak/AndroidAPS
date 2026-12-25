/* autoISF build: taken from Glucy 1.3.4-Alpha (GPL-3.0-or-later), tk.glucodata.drivers.sibionics, and cut down to what is used here. See NOTICE. */
package app.aaps.plugins.nativecgm.driver.sibionics

import java.util.Locale

object SibionicsConstants {
    const val MGDL_PER_MMOLL = 18.0f
    const val READING_INTERVAL_MS = 60_000L
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val MAX_ALGORITHM_GLUCOSE_MMOL = 50.0f

    enum class ProtocolMode {
        UNKNOWN,
        CHINESE,
        V120,
    }

    internal fun initialProtocolMode(variant: Variant, persisted: ProtocolMode): ProtocolMode =
        when {
            variant == Variant.SIBIONICS2 -> ProtocolMode.V120
            persisted != ProtocolMode.UNKNOWN -> persisted
            variant.prefersChineseProbe -> ProtocolMode.CHINESE
            else -> ProtocolMode.UNKNOWN
        }

    enum class Variant(
        val id: String,
        val displayLabel: String,
        val appId: String,
        val registrationKeyHex: String,
        val fallbackShortCode: String,
    ) {
        EU(
            id = "eu",
            displayLabel = "Sibionics GS1 EU",
            appId = "com.sisensing.sijoy",
            registrationKeyHex = "56CE249349040C94F8B4B2375A8752D5CBE7A17814B502D9132489C0BFDFC99F0CAC670E8CBB085AF1C780B3D282E3",
            fallbackShortCode = "YMWD016F",
        ),
        HEMATONIX(
            id = "hematonix",
            displayLabel = "Hematonix",
            appId = "com.sisensing.rusibionics",
            registrationKeyHex = "60B05FEB7C0A148DEED2B3375A8754D9D0E6A5751BCE02D9132489C0BFDFC99F0CAC670E8DA7115CEACF87B7DE8FD4612E1B7638C2",
            fallbackShortCode = "YEZ1450H",
        ),
        CHINESE(
            id = "chinese",
            displayLabel = "Sibionics GS1 CN",
            appId = "com.sisensing.sisensingcgm",
            registrationKeyHex = "4E8E1CAF43051F97EEC9C1475A8752D5C387D17A65B002D9132489C0BFDFC99F0CAC670E8CBB1150E6D581B7D08FC03404052C57AD58",
            fallbackShortCode = "GEPD802J",
        ),
        SIBIONICS2(
            id = "sibionics2",
            displayLabel = "Sibionics 2",
            appId = "com.sisensing.eco",
            registrationKeyHex = "068449FA5C1B1F97EEC9C1475A8752D5C387D17A65B002D9132489C0BFDFC99F0CAC670E9AB10D62FDE0B2B1E7",
            fallbackShortCode = "0316015A",
        ),
        GS3(
            id = "gs3",
            displayLabel = "Sibionics GS3",
            appId = "com.sisensing.gs3",
            registrationKeyHex = "46C04E9267430C94F8B4B2375A8752D5CBE7A17814B502D9132489C0BFDFC99F0CAC670E98A1510AEA9186FAC6",
            fallbackShortCode = "YEZ1450H",
        ),

        /**
         * GS1 Pro sold in China: a separately registered model (国械注准20253072746) speaking the
         * AES-framed V3 protocol ([SibionicsV3Protocol]). It shares the CN registration blob as the
         * first candidate; whether the firmware accepts it is unconfirmed.
         */
        GS1PRO_CN(
            id = "gs1procn",
            displayLabel = "Sibionics GS1 Pro",
            appId = "com.sisensing.sisensingcgm",
            registrationKeyHex = "4E8E1CAF43051F97EEC9C1475A8752D5C387D17A65B002D9132489C0BFDFC99F0CAC670E8CBB1150E6D581B7D08FC03404052C57AD58",
            fallbackShortCode = "GEPD802J",
        ),

        /**
         * GS3 sold in China. Not the international [GS3]: it is paired with the CN app, so it
         * shares the CN registration key, and it speaks its own AES-framed protocol
         * ([SibionicsGs3Protocol]), not the V120 one.
         */
        GS3_CN(
            id = "gs3cn",
            displayLabel = "Sibionics GS3 CN",
            appId = "com.sisensing.sisensingcgm",
            registrationKeyHex = "4E8E1CAF43051F97EEC9C1475A8752D5C387D17A65B002D9132489C0BFDFC99F0CAC670E8CBB1150E6D581B7D08FC03404052C57AD58",
            fallbackShortCode = "GEPD802J",
        );

        /** Only the Chinese GS1 talks the older protocol from the start. */
        val prefersChineseProbe: Boolean
            get() = this == CHINESE

        val usesV116AAlgorithm: Boolean
            get() = this == EU || this == HEMATONIX || this == SIBIONICS2

        /** What the maker promises. Some go on longer, and Glucy uses them longer; here the user is told that the time is over. */
        val lifetimeMs: Long
            get() = if (this == SIBIONICS2) 22L * DAY_MS else 14L * DAY_MS

        companion object {
            fun fromId(raw: String?): Variant {
                val normalized = raw?.trim()?.lowercase(Locale.US).orEmpty()
                return entries.firstOrNull {
                    it.id == normalized || it.name.lowercase(Locale.US) == normalized
                } ?: EU
            }
        }
    }

    fun normalizeBleName(raw: String?): String =
        raw.orEmpty()
            .trim()
            .uppercase(Locale.US)
            .filter { it.isLetterOrDigit() }

    fun isSibionics2TransmitterName(raw: String?): Boolean {
        val name = normalizeBleName(raw)
        return name.length in 8..16 &&
            name.startsWith('P') &&
            name.substring(1, 4).all(Char::isDigit)
    }

    fun normalizeBleAddress(raw: String?): String? {
        val text = raw?.trim()?.uppercase(Locale.US).orEmpty()
        if (text.isBlank()) return null
        val parts = text.split(':')
        if (parts.size == 6 && parts.all { it.length == 2 && it.all(::isHexDigit) }) {
            return parts.joinToString(":")
        }
        val compact = text.filter(::isHexDigit)
        if (compact.length != 12) return null
        return compact.chunked(2).joinToString(":")
    }

    fun macBytes(raw: String?): ByteArray? {
        val address = normalizeBleAddress(raw) ?: return null
        val bytes = ByteArray(6)
        val parts = address.split(':')
        for (i in 0 until 6) {
            bytes[i] = parts[i].toInt(16).toByte()
        }
        return bytes
    }

    private fun isHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'A'..'F' || c in 'a'..'f'
}
