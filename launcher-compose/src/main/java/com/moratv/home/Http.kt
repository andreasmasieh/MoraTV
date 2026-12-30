package com.moratv.home

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

object Http {
    @Volatile
    private var TRUST_ALL_SF: SSLSocketFactory? = null

    @Volatile
    private var TRUST_ALL_HV: HostnameVerifier? = null

    private fun trustAll(con: HttpsURLConnection) {
        try {
            if (TRUST_ALL_SF == null) {
                val ctx = SSLContext.getInstance("TLS")
                ctx.init(null, arrayOf<TrustManager>(object : X509TrustManager {
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                    override fun checkClientTrusted(c: Array<X509Certificate>?, a: String?) {}
                    override fun checkServerTrusted(c: Array<X509Certificate>?, a: String?) {}
                }), SecureRandom())
                TRUST_ALL_SF = ctx.socketFactory
                TRUST_ALL_HV = HostnameVerifier { _, _ -> true }
            }
            con.sslSocketFactory = TRUST_ALL_SF
            con.hostnameVerifier = TRUST_ALL_HV
        } catch (_: Throwable) {
        }
    }

    @Throws(Exception::class)
    @JvmStatic fun get(url: String): String {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            if (con is HttpsURLConnection) trustAll(con)
            con.connectTimeout = 8000
            con.readTimeout = 12000
            con.setRequestProperty("User-Agent", "MoraTV/2.0 (Android TV)")
            if (con.responseCode != 200) throw Exception("HTTP ${con.responseCode}")
            con.inputStream.use { input ->
                val bo = ByteArrayOutputStream()
                val b = ByteArray(8192)
                var n: Int
                while (input.read(b).also { n = it } > 0) bo.write(b, 0, n)
                return bo.toString("UTF-8")
            }
        } finally {
            con.disconnect()
        }
    }
}
