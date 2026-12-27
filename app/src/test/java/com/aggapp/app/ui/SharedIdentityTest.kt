package com.aggapp.app.ui

import com.aggapp.app.di.issueBoundCode
import com.aggapp.core.model.*
import com.aggapp.platform.api.CapturedRequest
import com.aggapp.platform.api.PlatformAdapter
import com.aggapp.platform.jd.JdAdapter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** All adapters here are inert. No network, platform login, or real barcode. */
class SharedIdentityTest {
    private val tb = Platform.TAOBAO
    private val jd = Platform.JD
    private val pdd = Platform.PDD
    private val stamp = mapOf(tb to 3L, jd to 7L, pdd to 9L)
    private val bound = ParcelState(
        ready = true, boundAt = stamp,
        bindings = mapOf(tb to Binding.OK, jd to Binding.FAILED, pdd to Binding.RELOGIN),
    )

    @Test fun onlyActiveParcelBindingsAreEligible() {
        assertEquals(mapOf(tb to 3L, jd to 7L), bound.identityBindings())
        assertTrue(bound.copy(ready = false).identityBindings().isEmpty())
        assertTrue(bound.copy(startupError = true).identityBindings().isEmpty())
        assertTrue(bound.copy(boundAt = emptyMap()).identityBindings().isEmpty())
        assertTrue(bound.copy(bindings = emptyMap()).identityBindings().isEmpty())
        for (p in parcelPlatforms) {
            assertEquals(p, parcelPlatform(p.parclyKey()))
            assertEquals(mapOf(p to 12L), parseParcelState(mapOf("platforms" to listOf(
                mapOf("id" to p.parclyKey(), "state" to "ok", "boundAt" to 12L)
            ))).identityBindings())
        }
    }

    @Test fun noDuplicateFetchNoAnonymousOrUnsupportedFetch() {
        val window = IdentityWindow()
        assertNull(window.begin(tb, emptyMap()))
        assertNull(window.begin(tb, mapOf(tb to 0L)))
        assertNull(window.begin(pdd, bound.identityBindings()))
        assertNull(window.begin(Platform.RYLL, mapOf(Platform.RYLL to 1L)))
        for (p in parcelPlatforms) {
            assertNotNull(window.begin(p, stamp))
            assertNull(window.begin(p, stamp))
        }
        assertEquals(parcelPlatforms.toSet(), window.loading())
    }

    @Test fun logoutAndRebindRejectAnOutstandingResponse() {
        for (p in parcelPlatforms) {
            val window = IdentityWindow()
            val logout = window.begin(p, stamp)!!
            assertFalse(window.finish(logout, stamp - p))
            val replace = window.begin(p, stamp)!!
            assertFalse(window.finish(replace, stamp + (p to 77L)))
            val fresh = window.begin(p, stamp)!!
            assertTrue(window.finish(fresh, stamp))
            assertFalse(window.finish(fresh, stamp))
        }
    }

    @Test fun leavingAndReturningInvalidatesEvenSameBinding() {
        val window = IdentityWindow()
        val old = window.begin(jd, stamp)!!
        window.clear()
        assertTrue(window.loading().isEmpty())
        val current = window.begin(jd, stamp)!!
        assertFalse(window.finish(old, stamp))
        assertEquals(setOf(jd), window.loading())
        assertTrue(window.finish(current, stamp))
        assertTrue(window.loading().isEmpty())
    }

    @Test fun neverRenderAnExpiredEmptyOrErrorReply() {
        val ok = mapOf("state" to "ok", "value" to "fixture", "until" to 5000L)
        assertNull(readIdentityCode(tb, null, 1))
        assertNull(readIdentityCode(tb, ok, 5000))
        assertNull(readIdentityCode(tb, ok - "until", 1))
        assertNull(readIdentityCode(tb, ok + ("value" to " "), 1))
        assertNull(readIdentityCode(tb, ok + ("value" to "x".repeat(129)), 1))
        for (kind in listOf("verify", "changed", "activate", "failure")) {
            assertNull(readIdentityCode(tb, ok + ("state" to kind), 1))
        }
        assertEquals(CodeType.QR, readIdentityCode(tb, ok, 4999)?.type)
    }

    private class LocalOnly(
        override val platform: Platform,
        val accepts: Boolean = true,
        val answer: (Platform) -> IdentityCode,
    ) : PlatformAdapter by JdAdapter() {
        var conversions = 0
        var requests = 0
        override fun detectLoginSuccess(req: CapturedRequest, cookies: Map<String, String>): Credential? {
            conversions++
            if (!accepts || cookies["example"] != platform.name) return null
            return Credential(platform, "not-an-account", capturedAt = 1L)
        }
        override suspend fun fetchIdentityCode(cred: Credential): IdentityCode {
            assertEquals(platform, cred.platform)
            requests++
            return answer(platform)
        }
        override suspend fun checkAlive(cred: Credential): Boolean = error("must not reauthenticate")
        override suspend fun remoteLogin(): Credential? = error("must not open a login")
        override suspend fun sendSmsCode(phone: String): Unit = error("must not send SMS")
        override suspend fun loginWithSmsCode(phone: String, smsCode: String): Credential = error("must not ask for SMS")
    }

    @Test fun oneBoundSessionCallsOnlyTheCodeEndpoint() = runBlocking {
        for (p in parcelPlatforms) {
            val type = if (p == tb) CodeType.QR else CodeType.BARCODE
            val data = LocalOnly(p) { IdentityCode(it, type, "fixture", 9000L) }
            val reply = issueBoundCode(data, mapOf("example" to p.name)) { 1L }
            assertEquals("ok", reply["state"])
            assertEquals(setOf("state", "value", "until"), reply.keys)
            assertEquals(p, readIdentityCode(p, reply, 2L)?.platform)
            assertEquals(type, readIdentityCode(p, reply, 2L)?.type)
            assertEquals(1, data.conversions)
            assertEquals(1, data.requests)
            assertFalse(reply.toString().contains("not-an-account"))
        }
    }

    @Test fun noSecondLoginOnPlatformVerificationOrDenial() = runBlocking {
        val missing = LocalOnly(tb, false) { error("unexpected fetch") }
        val fields = mapOf("example" to tb.name)
        assertEquals("verify", issueBoundCode(missing, fields)["state"])
        assertEquals(0, missing.requests)
        val cases = listOf(
            "verify" to PlatformError.NeedRelogin(tb),
            "activate" to PlatformError.NeedActivate(tb, "local-only"),
            "failure" to IllegalStateException("local-only"),
        )
        for ((reason, error) in cases) {
            val denied = LocalOnly(tb) { throw error }
            assertEquals(mapOf("state" to reason), issueBoundCode(denied, fields))
            assertEquals(1, denied.requests)
        }
    }

    @Test fun wrongPlatformAndStaleCodesAreRejected() = runBlocking {
        for (p in listOf(jd, pdd)) {
            val wrong = LocalOnly(p) { IdentityCode(it, CodeType.QR, "fixture", 9000L) }
            assertEquals(mapOf("state" to "failure"), issueBoundCode(wrong, mapOf("example" to p.name)))
        }
        for (bad in listOf(
            IdentityCode(jd, CodeType.QR, "fixture", 9000L),
            IdentityCode(tb, CodeType.BARCODE, "fixture", 9000L),
            IdentityCode(tb, CodeType.IMAGE_URL, "fixture", 9000L),
            IdentityCode(tb, CodeType.QR, "fixture", 5L),
            IdentityCode(tb, CodeType.QR, "", 9000L),
            IdentityCode(tb, CodeType.QR, "x".repeat(129), 9000L),
        )) {
            val adapter = LocalOnly(tb) { bad }
            val reply = issueBoundCode(adapter, mapOf("example" to tb.name)) { 10L }
            assertEquals(mapOf("state" to "failure"), reply)
        }
    }
}
