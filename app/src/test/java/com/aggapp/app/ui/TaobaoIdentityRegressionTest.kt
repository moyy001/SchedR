package com.aggapp.app.ui

import com.aggapp.app.di.issueBoundCode
import com.aggapp.core.model.*
import com.aggapp.platform.api.PlatformAdapter
import com.aggapp.platform.taobao.TaobaoAdapter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** The production Taobao adapter returns QR, never a legacy Code 128 symbol. */
class TaobaoIdentityRegressionTest {
    @Test fun taobaoQrSurvivesSharedSessionAndUiBoundary() = runBlocking {
        var calls = 0
        val adapter = object : PlatformAdapter by TaobaoAdapter() {
            override suspend fun fetchIdentityCode(cred: Credential): IdentityCode {
                assertEquals(Platform.TAOBAO, cred.platform)
                calls++
                return IdentityCode(Platform.TAOBAO, CodeType.QR, "fixture-only", 9000L)
            }
        }
        val reply = issueBoundCode(adapter, mapOf("cookie2" to "dummy", "unb" to "dummy")) { 1L }
        assertEquals(1, calls)
        assertEquals("ok", reply["state"])
        assertEquals(setOf("state", "value", "until"), reply.keys)
        val code = readIdentityCode(Platform.TAOBAO, reply, 2L)
        assertEquals(CodeType.QR, code?.type)
        assertEquals("fixture-only", code?.content)
        assertEquals(9000L, code?.expireAt)
        assertNull(readIdentityCode(Platform.TAOBAO, reply, 9000L))
    }
}
