package com.shenanigans.sacc.companion.data

import com.shenanigans.sacc.companion.BuildConfig
import com.shenanigans.sacc.companion.security.SecureTokenStore
import com.shenanigans.sacc.companion.security.TailscaleHostValidator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Security-hardened Retrofit client builder for SACC Mobile Companion:
 * - Validates host strictly through TailscaleHostValidator before creating any client.
 * - Attaches Authorization: Bearer, X-Sacc-Device-Id, and X-Sacc-Csrf headers without logging secrets.
 * - Automatically detects HTTP 403 (gateway.revoked) and invokes SecureTokenStore.triggerKillSwitchStandby().
 */
class SaccNetworkClient(private val tokenStore: SecureTokenStore) {

    fun createService(
        rawBaseUrl: String,
        allowDebugUsbLoopback: Boolean = BuildConfig.ALLOW_DEBUG_USB_LOOPBACK,
        onKillSwitchDetected: () -> Unit = {}
    ): SaccApiService {
        val check = TailscaleHostValidator.validate(rawBaseUrl, allowDebugUsbLoopback)
        require(check.valid && check.normalizedBaseUrl != null) { check.reason }

        val authAndKillSwitchInterceptor = Interceptor { chain ->
            val reqBuilder = chain.request().newBuilder()
            tokenStore.getBearerToken()?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("Authorization", "Bearer $it")
            }
            tokenStore.getDeviceId()?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("X-Sacc-Device-Id", it)
            }
            tokenStore.getCsrfToken()?.takeIf { it.isNotBlank() }?.let {
                reqBuilder.header("X-Sacc-Csrf", it)
            }
            val response = chain.proceed(reqBuilder.build())
            if (response.code == 403 && response.header("X-Sacc-Kill-Switch").equals("revoked", ignoreCase = true)) {
                tokenStore.triggerKillSwitchStandby()
                onKillSwitchDetected()
            }
            response
        }

        val okHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(authAndKillSwitchInterceptor)
            .build()

        return Retrofit.Builder()
            .baseUrl(check.normalizedBaseUrl)
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SaccApiService::class.java)
    }
}
