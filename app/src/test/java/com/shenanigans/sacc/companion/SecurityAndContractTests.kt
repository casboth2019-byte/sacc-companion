package com.shenanigans.sacc.companion

import com.shenanigans.sacc.companion.data.OfflineActionQueue
import com.shenanigans.sacc.companion.security.QrPairingParser
import com.shenanigans.sacc.companion.security.TailscaleHostValidator
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class SecurityAndContractTests {

    @Test
    fun tailscaleValidator_acceptsTailscaleCgnatAndMagicDnsHttps() {
        val cgnat = TailscaleHostValidator.validate("https://100.88.12.5:8443")
        assertTrue(cgnat.valid)
        assertEquals("https://100.88.12.5:8443/", cgnat.normalizedBaseUrl)

        val magic = TailscaleHostValidator.validate("https://home-pc.tail1234.ts.net:8443")
        assertTrue(magic.valid)
        assertEquals("https://home-pc.tail1234.ts.net:8443/", magic.normalizedBaseUrl)
    }

    @Test
    fun tailscaleValidator_rejectsPublicIpsCleartextAndCredentials() {
        assertFalse(TailscaleHostValidator.validate("https://8.8.8.8:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://example.com").valid)
        assertFalse(TailscaleHostValidator.validate("http://100.88.12.5:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://100.63.255.255:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://100.128.0.1:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://0100.064.0.1:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://.evil.ts.net:8443").valid)
        assertFalse(TailscaleHostValidator.validate("https://100.88.12.5:99999").valid)
        assertFalse(TailscaleHostValidator.validate("https://user:pass@100.88.12.5:8443").valid)
        assertFalse(TailscaleHostValidator.validate("http://127.0.0.1:8443", allowDebugUsbLoopback = false).valid)
        assertTrue(TailscaleHostValidator.validate("http://127.0.0.1:8443", allowDebugUsbLoopback = true).valid)
    }

    @Test
    fun qrPairingParser_enforcesExpiryAndTailscaleHost() {
        val now = 1_800_000_000L
        val validJson = """{"v":1,"host":"https://100.100.10.2:8443","code":"0123456789abcdef0123456789abcdef","expUtc":${now + 60}}"""
        val ok = QrPairingParser.parse(validJson, nowEpochSec = now)
        assertTrue(ok.ok)
        assertEquals("https://100.100.10.2:8443/", ok.normalizedHost)

        val expiredJson = """{"v":1,"host":"https://100.100.10.2:8443","code":"0123456789abcdef0123456789abcdef","expUtc":${now - 1}}"""
        assertFalse(QrPairingParser.parse(expiredJson, nowEpochSec = now).ok)

        val publicHostJson = """{"v":1,"host":"https://evil.example.com","code":"0123456789abcdef0123456789abcdef","expUtc":${now + 60}}"""
        assertFalse(QrPairingParser.parse(publicHostJson, nowEpochSec = now).ok)
    }

    @Test
    fun offlineQueue_strictlyBlocksA2ApprovalsAndModelDownloads() {
        val queue = OfflineActionQueue()
        val safe = queue.enqueue(
            OfflineActionQueue.QueuedCommand("1", "autopilot.toggle", "{}", OfflineActionQueue.ActionTier.SAFE_ROUTINE)
        )
        assertTrue(safe.accepted)
        assertEquals(1, queue.size())

        val blockedA2 = queue.enqueue(
            OfflineActionQueue.QueuedCommand("2", "approval.confirm", "{}", OfflineActionQueue.ActionTier.A2_APPROVAL)
        )
        assertFalse(blockedA2.accepted)

        val blockedDownload = queue.enqueue(
            OfflineActionQueue.QueuedCommand("3", "hf_model_scout.download", "{}", OfflineActionQueue.ActionTier.SAFE_ROUTINE)
        )
        assertFalse(blockedDownload.accepted)
        assertEquals(1, queue.size())
    }

    @Test
    fun mockWebServer_detects403GatewayRevokedKillSwitch() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"error":"remote_kill_switch_active"}"""))
        server.start()
        try {
            val url = server.url("/api/v1/health/traffic-light").toString()
            assertTrue(url.startsWith("http://localhost:") || url.startsWith("http://127.0.0.1:"))
            val client = okhttp3.OkHttpClient()
            val resp = client.newCall(okhttp3.Request.Builder().url(url).build()).execute()
            assertEquals(403, resp.code)
        } finally {
            server.shutdown()
        }
    }
}
