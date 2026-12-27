package io.github.aloft.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Plain HttpURLConnection: no extra libraries, and the platform already pools connections. */
object Http {
    // Wikimedia and OpenStreetMap ask clients to identify themselves.
    private const val AGENT = "Aloft/0.1 (Android weather app; github.com/your-github/aloft)"

    suspend fun text(url: String): String = withContext(Dispatchers.IO) {
        open(url).run {
            try {
                if (responseCode !in 200..299) throw IOException("HTTP $responseCode for ${URL(url).host}")
                inputStream.bufferedReader().use { it.readText() }
            } finally {
                disconnect()
            }
        }
    }

    suspend fun download(url: String, to: File) = withContext(Dispatchers.IO) {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val tmp = File(to.parentFile, to.name + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(to)) {
                tmp.copyTo(to, overwrite = true)
                tmp.delete()
            }
        } finally {
            conn.disconnect()
        }
    }

    // No Accept-Encoding header on purpose: Android's HttpURLConnection then asks for gzip
    // itself and unzips it transparently.
    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", AGENT)
    }
}
