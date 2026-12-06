package com.example.util

import android.content.Context
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.security.MessageDigest
import java.util.Locale

object PhoneNumberHelper {

    fun resolveDefaultCountryIso(context: Context): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val networkIso = tm?.networkCountryIso?.trim()?.uppercase(Locale.US)
        if (!networkIso.isNullOrBlank() && networkIso.length == 2) return networkIso
        val simIso = tm?.simCountryIso?.trim()?.uppercase(Locale.US)
        if (!simIso.isNullOrBlank() && simIso.length == 2) return simIso
        return Locale.getDefault().country.trim().uppercase(Locale.US).ifBlank { "IN" }
    }

    fun normalizeToE164(raw: String, countryIso: String = "IN"): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        val cleaned = buildString {
            trimmed.forEachIndexed { idx, ch ->
                when {
                    ch == '+' && idx == 0 -> append(ch)
                    ch.isDigit() -> append(ch)
                }
            }
        }
        if (cleaned.isBlank()) return null

        val canonicalInput = if (cleaned.startsWith("00")) {
            "+" + cleaned.drop(2)
        } else {
            cleaned
        }

        val androidFormatted = runCatching {
            PhoneNumberUtils.formatNumberToE164(canonicalInput, countryIso.uppercase(Locale.US))
        }.getOrNull()
        if (!androidFormatted.isNullOrBlank() && androidFormatted.length in 8..16) {
            return androidFormatted
        }

        val digitsOnly = canonicalInput.filter { it.isDigit() }
        if (canonicalInput.startsWith("+")) {
            return if (digitsOnly.length in 7..15) "+$digitsOnly" else null
        }

        val iso = countryIso.uppercase(Locale.US)
        val dialPrefix = COUNTRY_CALLING_CODES[iso] ?: "91"
        val strippedZero = if (digitsOnly.startsWith("0") && digitsOnly.length > 10) {
            digitsOnly.trimStart('0')
        } else {
            digitsOnly
        }
        return when {
            strippedZero.length == 10 -> "+$dialPrefix$strippedZero"
            strippedZero.length in 11..15 -> "+$strippedZero"
            strippedZero.length in 7..9 -> "+$dialPrefix$strippedZero"
            else -> null
        }
    }

    fun toWhatsAppDigits(e164OrRaw: String, countryIso: String = "IN"): String? {
        val normalized = normalizeToE164(e164OrRaw, countryIso) ?: return null
        return normalized.filter { it.isDigit() }.takeIf { it.length in 7..15 }
    }

    fun hashPhoneE164(e164: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(e164.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private val COUNTRY_CALLING_CODES = mapOf(
        "IN" to "91",
        "US" to "1",
        "CA" to "1",
        "GB" to "44",
        "AU" to "61",
        "AE" to "971",
        "SA" to "966",
        "SG" to "65",
        "DE" to "49",
        "FR" to "33",
        "BR" to "55",
        "ID" to "62",
        "MY" to "60",
        "PK" to "92",
        "BD" to "880",
        "NP" to "977",
        "LK" to "94"
    )
}
