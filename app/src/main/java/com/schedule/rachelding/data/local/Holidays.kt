package com.schedule.rachelding.data.local

import android.content.Context
import android.net.ConnectivityManager
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request

/** Unauthenticated HTTPS client with its own time limit; no school or learning-account cookies. */
internal object HolidayRepo {
    private val years = ConcurrentHashMap<Int, HolidayCalendar>()
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(9, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    fun year(context: Context, year: Int): HolidayCalendar = years.getOrPut(year) {
        val app = context.applicationContext
        // filesDir may perform IO, so resolve it lazily inside HolidayCalendar.load.
        val file by lazy { AtomicFile(File(app.filesDir, "holidays_$year.json")) }
        HolidayCalendar(
            year,
            readCache = {
                val bytes = file.readFully()
                holidayJson.decodeFromString<List<HolidayDay>>(bytes.decodeToString())
            },
            saveCache = { days ->
                val data = holidayJson.encodeToString(days).encodeToByteArray()
                val stream = file.startWrite()
                try {
                    stream.write(data)
                    file.finishWrite(stream)
                } catch (e: Exception) {
                    file.failWrite(stream)
                    throw e
                }
            },
            fetch = {
                val connectivity = app.getSystemService(ConnectivityManager::class.java)
                if (connectivity?.activeNetwork == null) throw IOException("No active network")
                fetch(year, "https://timor.tech/api/holiday/year/$year")
            },
        )
    }

    internal fun fetch(year: Int, url: String): List<HolidayDay> {
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Holiday HTTP ${response.code}")
            val body = response.body ?: throw IOException("Missing holiday calendar")
            if (body.source().request(256 * 1024L + 1)) throw IOException("Oversized holiday calendar")
            parseHolidays(year, body.string())
        }
    }
}
