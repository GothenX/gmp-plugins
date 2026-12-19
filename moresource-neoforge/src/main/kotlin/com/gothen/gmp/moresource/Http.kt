package com.gothen.gmp.moresource

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** 插件自己的最小 HTTP：只要 GET 文本 / 字节，控制头和时间就够了，不引第三方库 */
internal object Http {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0 Safari/537.36"

    class Response(val code: Int, val body: ByteArray) {
        val text: String get() = String(body, Charsets.UTF_8)
    }

    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 15000): Response {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Accept", "*/*")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val out = ByteArrayOutputStream()
            stream?.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    // 个别 CDN 会一直流下去：音频再大也不会超过 64 MB，超了就当坏了
                    if (out.size() > 64 * 1024 * 1024) break
                }
            }
            return Response(code, out.toByteArray())
        } finally {
            conn.disconnect()
        }
    }
}