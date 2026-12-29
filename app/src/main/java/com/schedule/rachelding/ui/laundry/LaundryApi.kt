package com.schedule.rachelding.ui.laundry

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

/**
 * One school, two read-only queries. No cookies, location, device codes, accounts or shared
 * interceptors. The URL parameter is internal for MockWebServer tests, never taken from an intent.
 */
internal class LaundryApi(
    private val endpoint: HttpUrl =
        "https://yshz-user.haier-ioc.com/position/deviceDetailPage".toHttpUrl(),
    private val calls: Call.Factory = client,
) {
    private companion object {
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 25
        const val MAX_BYTES = 1_048_576L
        val json = "application/json; charset=utf-8".toMediaType()
        val client by lazy {
            OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(9, TimeUnit.SECONDS).callTimeout(12, TimeUnit.SECONDS)
                .followRedirects(false).followSslRedirects(false).build()
        }
    }

    private data class Page(val total: Int, val items: List<Machine>)

    private fun parse(text: String, kind: Appliance): Page {
        val root = JSONObject(text)
        require(root.optInt("code", -1) == 0)
        val body = root.getJSONObject("data")
        val rows = body.getJSONArray("items")
        val total = body.getInt("total")
        require(total in 0..(MAX_PAGES * PAGE_SIZE) && rows.length() <= PAGE_SIZE)
        val machines = List(rows.length()) { i ->
            val item = rows.getJSONObject(i)
            val id = item.optLong("id", 0L).takeIf { it > 0 } ?: item.optLong("deviceId", 0L)
            require(id > 0L)
            val raw = if (item.isNull("name")) "" else item.optString("name", "").trim()
            // Some responses have no categoryCode at all, including dryers whose name is just a number.
            val category = if (item.isNull("categoryCode")) "" else item.optString("categoryCode")
            require(category.isBlank() || category == kind.code)
            require(!raw.contains("洗鞋") && !raw.contains("售液") && !raw.contains("洗衣液"))
            val name = raw.take(64).ifBlank { "未命名${kind.label}" }
            val state = item.optInt("state", -1)
            Machine(
                id, name, CampusLaundry.building(raw), state,
                if (state == 2) CampusLaundry.finish(item.optString("finishTime", "")) else null,
                if (item.optBoolean("enableReserve", false)) item.optInt("reserveState", -1) else null,
            )
        }
        return Page(total, machines)
    }

    private suspend fun page(kind: Appliance, number: Int): Page = suspendCancellableCoroutine { cont ->
        val payload = JSONObject().put("positionId", CampusLaundry.POSITION)
            .put("categoryCode", kind.code).put("floorCode", JSONObject.NULL)
            .put("page", number).put("pageSize", PAGE_SIZE)
        val call = calls.newCall(Request.Builder().url(endpoint).header("Accept", "application/json")
            .post(payload.toString().toRequestBody(json)).build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val page = try {
                    response.use {
                        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                        val stream = requireNotNull(it.body).source()
                        require(!stream.request(MAX_BYTES + 1))
                        parse(stream.readUtf8(), kind)
                    }
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                    return
                }
                if (cont.isActive) cont.resume(page)
            }
        })
    }

    suspend fun load(kind: Appliance): List<Machine> {
        val found = linkedMapOf<Long, Machine>()
        var expected: Int? = null
        for (n in 1..MAX_PAGES) {
            val result = page(kind, n)
            val total = expected ?: result.total
            require(total == result.total)
            expected = total
            val before = found.size
            result.items.forEach { found[it.id] = it }
            if (found.size == total) return found.values.toList()
            // Incomplete pages, shifting totals and repeated pages must never replace a good snapshot.
            require(found.size in (before + 1)..total)
        }
        throw IOException("Incomplete response")
    }

    internal suspend fun update(kind: Appliance, previous: Stock): Stock {
        val requestedAt = System.currentTimeMillis()
        fun failed(message: String) = previous.update(null, 0, message).copy(requestedAt = requestedAt)
        return try {
            val data = withTimeoutOrNull(22_000L) { load(kind) }
            if (data == null) failed("连接超时")
            else previous.update(data, System.currentTimeMillis(), "").copy(requestedAt = requestedAt)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            failed("连接超时")
        } catch (_: IOException) {
            failed("暂时无法连接海乐生活")
        } catch (_: Exception) {
            failed("设备数据不完整")
        }
    }

    suspend fun refresh(old: Map<Appliance, Stock>): Map<Appliance, Stock> = coroutineScope {
        Appliance.entries.associateWith { kind -> async { update(kind, old[kind] ?: Stock()) } }
            .mapValues { it.value.await() }
    }
}
