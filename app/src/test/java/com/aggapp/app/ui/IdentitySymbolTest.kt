package com.aggapp.app.ui

import com.aggapp.app.di.issueBoundCode
import com.aggapp.core.model.*
import com.aggapp.platform.api.PlatformAdapter
import com.aggapp.platform.taobao.TaobaoAdapter
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.oned.Code128Reader
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

/** Offline response fixtures only. Never contact a provider or persist a credential. */
class IdentitySymbolTest {
    private fun bitmap(matrix: BitMatrix): BinaryBitmap {
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h) { if (matrix[it % w, it / w]) 0x000000 else 0xffffff }
        return BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels)))
    }

    @Test fun realAdapterParsingBridgeAndQrDecodingAgree() = runBlocking {
        val real = TaobaoAdapter()
        val response = Json.parseToJsonElement(
            """{"data":{"data":{"identityCode":"qa-payload-A","accountName":"not-sent","phone":"not-sent"}}}""",
        ).jsonObject
        val adapter = object : PlatformAdapter by real {
            override suspend fun fetchIdentityCode(cred: Credential) = real.parseIdentityResponse(response, 3000L)
        }
        val answer = issueBoundCode(adapter, mapOf("cookie2" to "dummy", "unb" to "dummy")) { 4000L }
        assertEquals(mapOf("state" to "ok", "value" to "qa-payload-A", "until" to 183000L), answer)
        val code = requireNotNull(readIdentityCode(Platform.TAOBAO, answer, 5000L))
        assertEquals(CodeType.QR, code.type)
        val result = QRCodeReader().decode(bitmap(identityMatrix(code.type, code.content, 768, 768)))
        assertEquals(BarcodeFormat.QR_CODE, result.barcodeFormat)
        assertEquals("qa-payload-A", result.text)
        assertNull(readIdentityCode(Platform.TAOBAO, answer, 183000L))
    }

    @Test fun missingJsonNullAndNonStringDoNotBecomeScannableCodes() {
        val real = TaobaoAdapter()
        for (value in listOf("null", "false", "0", "{}", "[]", "\"\"", "\" \"")) {
            val response = Json.parseToJsonElement("""{"data":{"data":{"identityCode":$value}}}""").jsonObject
            try {
                real.parseIdentityResponse(response, 1L)
                fail("Invalid data must not be accepted")
            } catch (_: PlatformError.ParseFailed) { }
        }
    }

    @Test fun taobaoQrPayloadAlsoRendersAsLegacyCode128WithoutChangingSourceCode() {
        val source = IdentityCode(Platform.TAOBAO, CodeType.QR, "qa-payload-legacy-123", 9000L)
        val barcode = requireNotNull(legacyBarcodeFor(source))
        assertEquals(CodeType.BARCODE, barcode.type)
        assertEquals(source.content, barcode.content)
        assertEquals(source.expireAt, barcode.expireAt)

        val matrix = identityMatrix(barcode.type, barcode.content, 1000, 300)
        val result = Code128Reader().decode(bitmap(matrix))
        assertEquals(BarcodeFormat.CODE_128, result.barcodeFormat)
        assertEquals(source.content, result.text)
    }

    @Test fun legacyBarcodeRejectsQrPayloadsThatCode128CannotRepresent() {
        assertNull(legacyBarcodeFor(IdentityCode(Platform.TAOBAO, CodeType.QR, "中文", 9000L)))
        assertNull(legacyBarcodeFor(IdentityCode(Platform.TAOBAO, CodeType.QR, "line\nfeed", 9000L)))
        assertNull(legacyBarcodeFor(IdentityCode(Platform.TAOBAO, CodeType.BARCODE, "already-barcode", 9000L)))
    }

    @Test fun qrStaysSquareAndReadableInTheCardGridAndFullscreen() {
        for ((w, h) in listOf(768 to 768, 720 to 464, 1280 to 1280)) {
            for (value in listOf("qa-payload-B", "校园测试-01", "A".repeat(128))) {
                val matrix = identityMatrix(CodeType.QR, value, w, h)
                assertEquals(minOf(w,h), matrix.width)
                assertEquals(matrix.width, matrix.height)
                val bounds = matrix.enclosingRectangle!!
                assertTrue(bounds[0] >= 4 && bounds[1] >= 4)
                assertEquals(value, QRCodeReader().decode(bitmap(matrix)).text)
            }
        }
    }

    @Test fun jdAndPddContinueUsingReadableCode128WithoutClipping() {
        for (p in listOf(Platform.JD, Platform.PDD)) {
            val payload = "dummy-" + p.name + "-00123"
            val code = readIdentityCode(
                p, mapOf("state" to "ok", "value" to payload, "until" to 5000L), 20L,
            )!!
            assertEquals(CodeType.BARCODE, code.type)
            for ((w, h) in listOf(1000 to 300, 2560 to 896, 90 to 100)) {
                val m = identityMatrix(code.type, code.content, w, h)
                if (w == 90) assertTrue(m.width > w)
                assertEquals(h, m.height)
                for (x in 0 until m.width) assertEquals(m[x, 0], m[x, m.height - 1])
                val result = Code128Reader().decode(bitmap(m))
                assertEquals(BarcodeFormat.CODE_128, result.barcodeFormat)
                assertEquals(payload, result.text)
            }
        }
    }

    @Test fun noAnonymousUnsupportedMalformedOrOversizedData() = runBlocking {
        assertNull(Platform.RYLL.identityFormat())
        val adapter = object : PlatformAdapter by TaobaoAdapter() {
            override suspend fun fetchIdentityCode(cred: Credential): IdentityCode = error("No network allowed")
        }
        assertEquals("verify", issueBoundCode(adapter, emptyMap())["state"])
        assertEquals("verify", issueBoundCode(adapter, mapOf("cookie2" to "dummy"))["state"])
        for (type in listOf(CodeType.QR, CodeType.BARCODE)) {
            for (bad in listOf("", " ", "Z".repeat(129), "test\u0000", "test\n", "\uD800")) {
                assertFalse(type.acceptsIdentity(bad))
            }
        }
        assertFalse(CodeType.IMAGE_URL.acceptsIdentity("dummy"))
        assertFalse(CodeType.BARCODE.acceptsIdentity("测试"))
    }
}
