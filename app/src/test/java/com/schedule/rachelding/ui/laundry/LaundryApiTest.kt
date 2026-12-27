package com.schedule.rachelding.ui.laundry

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LaundryApiTest {
    private fun body(total: Int, items: String) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"code":0,"data":{"total":$total,"items":[$items]}}""")

    private fun local(block: suspend (MockWebServer, LaundryApi) -> Unit) {
        MockWebServer().use { server ->
            server.start()
            val service = LaundryApi(server.url("/position/deviceDetailPage"))
            runBlocking { block(server, service) }
        }
    }

    @Test fun handlesPaginationDedupAndOnlySendsPublicSchoolStatusFields() = local { server, service ->
        server.enqueue(body(3, """{"id":4,"name":"2号楼02","state":2},{"id":1,"name":"2号楼01","state":1}"""))
        server.enqueue(body(3, """{"id":4,"name":"2号楼02","state":2},{"deviceId":9,"name":"10c-1F2","state":3}"""))
        val list = service.load(Appliance.WASH)
        assertEquals(3, list.size)
        assertEquals(3, list.map { it.id }.toSet().size)
        assertEquals("10C号楼", list.last().building)
        for (page in 1..2) {
            val req = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertEquals("POST", req.method)
            assertEquals("/position/deviceDetailPage", req.path)
            assertNull(req.getHeader("Authorization"))
            assertNull(req.getHeader("Cookie"))
            val json = JSONObject(req.body.readUtf8())
            assertEquals(setOf("positionId", "categoryCode", "floorCode", "page", "pageSize"), json.keys().asSequence().toSet())
            assertEquals(512, json.getInt("positionId"))
            assertTrue(json.isNull("floorCode"))
            assertEquals("00", json.getString("categoryCode"))
            assertEquals(page, json.getInt("page"))
            assertEquals(100, json.getInt("pageSize"))
        }
    }

    @Test fun dryerNotReclassifiedWhenCategoryMissing() = local { server, service ->
        server.enqueue(body(1, """{"deviceId":8,"name":"11号楼20","state":2,"imei":"private_sample","finishTime":"2026-01-02 09:30:00"}"""))
        val dryer = service.load(Appliance.DRY).single()
        val payload = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("02", payload.getString("categoryCode"))
        assertEquals("11号楼", dryer.building)
        assertEquals("09:30", CampusLaundry.clock(dryer.finishAt!!, false))
        assertFalse(dryer.toString().contains("private_sample"))
    }

    @Test fun oneFailedCategoryKeepsPreviousAndOtherOneUpdates() = local { server, service ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val category = JSONObject(request.body.readUtf8()).getString("categoryCode")
                return if (category == "00") MockResponse().setResponseCode(503)
                else body(1, """{"id":7,"name":"7号楼2右烘","state":1}""")
            }
        }
        val old = Stock(listOf(Machine(2, "2号楼01", "2号楼", 2)), 101)
        val update = service.refresh(mapOf(Appliance.WASH to old))
        assertEquals(101L, update.getValue(Appliance.WASH).updatedAt)
        assertEquals(old.machines, update.getValue(Appliance.WASH).machines)
        assertNotNull(update.getValue(Appliance.WASH).error)
        assertTrue(update.getValue(Appliance.DRY).ready)
        assertEquals("7号楼2右烘", update.getValue(Appliance.DRY).machines.single().name)
        assertEquals(2, server.requestCount)
    }

    @Test fun invalidDataAndBusinessErrorsNeverBecomeEmptySuccess() = local { server, service ->
        listOf(
            MockResponse().setBody("""{"code":403,"data":{"total":0,"items":[]}}"""),
            MockResponse().setBody("not JSON"),
            body(1, """{"state":1}"""),
            body(1, """{"id":1,"name":"洗衣液","categoryCode":"03","state":1}"""),
            body(3000, ""),
            body(2, ""),
        ).forEach { reply ->
            server.enqueue(reply)
            assertTrue(runCatching { service.load(Appliance.WASH) }.isFailure)
        }
        server.enqueue(body(0, ""))
        assertTrue(service.load(Appliance.WASH).isEmpty())
    }

    @Test fun incompleteRepeatedPageStopsEarlyWithoutReportingPartialCount() = local { server, service ->
        repeat(2) { server.enqueue(body(4, """{"id":2,"name":"2号楼01","state":1}""")) }
        assertTrue(runCatching { service.load(Appliance.WASH) }.isFailure)
        assertEquals(2, server.requestCount)
    }

    @Test fun cannotFollowAnUnexpectedRedirect() = local { server, service ->
        server.enqueue(MockResponse().setResponseCode(307).setHeader("Location", server.url("/other")))
        assertTrue(runCatching { service.load(Appliance.WASH) }.isFailure)
        assertEquals(1, server.requestCount)
    }
}
