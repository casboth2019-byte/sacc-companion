package com.shenanigans.sacc.companion.security

import java.net.URI

/**
 * Enforces SACC's Zero Public Internet Exposure invariant:
 * - Release builds ONLY allow HTTPS hosts inside Tailscale CGNAT (100.64.0.0/10) or *.ts.net MagicDNS.
 * - Debug builds additionally allow 127.0.0.1 ONLY for local USB `adb reverse` testing on the S24+.
 * - Strictly canonicalizes IPv4 octets (rejects leading zeros / octal tricks / + signs),
 *   validates port bounds (1..65535), and enforces RFC 1123 MagicDNS labels.
 */
object TailscaleHostValidator {

    private val strictDecimalOctet = Regex("^(0|[1-9]\\d{0,2})$")
    private val strictMagicDns = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*\\.ts\\.net$")

    data class ValidationResult(
        val valid: Boolean,
        val normalizedBaseUrl: String? = null,
        val reason: String = ""
    )

    fun validate(rawUrl: String, allowDebugUsbLoopback: Boolean = false): ValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty() || trimmed.length > 256) {
            return ValidationResult(false, reason = "Host URL is required and must be <= 256 characters.")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return ValidationResult(false, reason = "Malformed URL.")
        }

        if (!uri.userInfo.isNullOrEmpty()) {
            return ValidationResult(false, reason = "Embedded credentials in URL are forbidden.")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return ValidationResult(false, reason = "Port must be between 1 and 65535.")
        }

        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host?.lowercase() ?: ""
        if (host.isEmpty()) {
            return ValidationResult(false, reason = "Host is missing.")
        }

        val portPart = if (uri.port in 1..65535) ":${uri.port}" else ""

        // Debug-only USB adb reverse loopback exception (strictly disabled in release builds)
        if (allowDebugUsbLoopback && host == "127.0.0.1" && (scheme == "http" || scheme == "https")) {
            return ValidationResult(true, "$scheme://127.0.0.1$portPart/", "Allowed debug USB loopback.")
        }

        if (scheme != "https") {
            return ValidationResult(false, reason = "Only HTTPS is allowed for Tailscale connections.")
        }

        val canonicalTailscaleIp = parseCanonicalTailscaleCgnatIpv4(host)
        if (canonicalTailscaleIp != null) {
            return ValidationResult(true, "https://$canonicalTailscaleIp$portPart/", "Verified Tailscale CGNAT HTTPS host.")
        }

        if (strictMagicDns.matches(host)) {
            return ValidationResult(true, "https://$host$portPart/", "Verified Tailscale MagicDNS HTTPS host.")
        }

        return ValidationResult(
            false,
            reason = "Host '$host' is outside Tailscale (100.64.0.0/10 or *.ts.net). Public internet hosts are blocked."
        )
    }

    fun parseCanonicalTailscaleCgnatIpv4(host: String): String? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        if (parts.any { !strictDecimalOctet.matches(it) }) return null
        val octets = parts.map { it.toIntOrNull() ?: return null }
        if (octets.any { it !in 0..255 }) return null
        // Tailscale CGNAT range: 100.64.0.0/10 -> first octet 100, second octet 64..127
        if (octets[0] != 100 || octets[1] !in 64..127) return null
        return "${octets[0]}.${octets[1]}.${octets[2]}.${octets[3]}"
    }
}
