package com.shenanigans.sacc.companion.security

import com.google.gson.Gson
import com.google.gson.JsonSyntaxException

/**
 * Parses ephemeral 60-second desktop QR pairing payloads:
 * {"v":1,"host":"https://100.x.y.z:8443","code":"<hex-single-use-code>","expUtc":1796180000}
 */
object QrPairingParser {

    private val hexCodePattern = Regex("^[a-fA-F0-9]{32,128}$")
    private const val MAX_QR_JSON_CHARS = 1024
    private const val MAX_FUTURE_TTL_SEC = 120L

    data class PairingPayload(
        val v: Int? = null,
        val host: String? = null,
        val code: String? = null,
        val expUtc: Long? = null
    )

    data class ParseResult(
        val ok: Boolean,
        val normalizedHost: String? = null,
        val pairingCode: String? = null,
        val error: String = ""
    )

    private val gson = Gson()

    fun parse(
        rawQrJson: String,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        allowDebugUsbLoopback: Boolean = false
    ): ParseResult {
        val trimmed = rawQrJson.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_QR_JSON_CHARS) {
            return ParseResult(false, error = "Pairing QR payload is empty or exceeds size limit.")
        }
        val payload = try {
            gson.fromJson(trimmed, PairingPayload::class.java)
        } catch (_: JsonSyntaxException) {
            return ParseResult(false, error = "Invalid QR pairing format.")
        } ?: return ParseResult(false, error = "Empty QR pairing payload.")

        if (payload.v != 1) {
            return ParseResult(false, error = "Unsupported pairing QR version.")
        }
        val code = payload.code?.trim() ?: ""
        if (!hexCodePattern.matches(code)) {
            return ParseResult(false, error = "Invalid ephemeral pairing code format.")
        }
        val exp = payload.expUtc ?: 0L
        if (exp <= nowEpochSec) {
            return ParseResult(false, error = "Pairing QR code has expired (60-second window). Generate a fresh code on your PC.")
        }
        if (exp > nowEpochSec + MAX_FUTURE_TTL_SEC) {
            return ParseResult(false, error = "Pairing QR expiry exceeds maximum allowed 120-second window.")
        }
        val hostCheck = TailscaleHostValidator.validate(payload.host ?: "", allowDebugUsbLoopback)
        if (!hostCheck.valid || hostCheck.normalizedBaseUrl == null) {
            return ParseResult(false, error = hostCheck.reason)
        }
        return ParseResult(
            ok = true,
            normalizedHost = hostCheck.normalizedBaseUrl,
            pairingCode = code
        )
    }
}
