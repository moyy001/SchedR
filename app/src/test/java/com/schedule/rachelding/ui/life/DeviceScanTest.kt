package com.schedule.rachelding.ui.life

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.schedule.rachelding.data.local.QuickAppId
import com.schedule.rachelding.data.local.QuickAppsConfig
import com.schedule.rachelding.data.local.SheetToolsConfig
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

/** Synthetic, offline-only: no client session, request, merchant ID or charge. */
class DeviceScanTest {
    private val station = "https://h5.qiekj.com"
    private val sn = "000000000000042"
    private val uuid = "00000000-0000-0000-0000-00000000abcd"
    private val sample = "$station/skip?SN=$sn"
    private fun accepted(value: String): DeviceResult.Link {
        val r = DeviceCodes.identify(value)
        assertTrue(r is DeviceResult.Link)
        return r as DeviceResult.Link
    }

    @Test fun upgradingOnlyScanDoesNotLeaveAnEmptyHomeOrAnEditorTile() {
        assertEquals(QuickAppsConfig.DEFAULT_IDS, QuickAppsConfig.sanitize(listOf("scan", "scan")))
        assertEquals(listOf("timetable", "campus_calendar", "express", "learning", "laundry", "identity", "profile"),
            QuickAppsConfig.AVAILABLE_IDS)
        assertFalse(QuickAppId.SCAN in QuickAppsConfig.AVAILABLE_IDS)
        assertEquals(listOf("scan"), SheetToolsConfig.sanitize(listOf("scan")))
    }

    @Test fun existingHomePreservesCustomOrderAndIsIdempotentAfterUpgrade() {
        val old = listOf("identity", "scan", "profile", "scan", "gone", "express", "identity")
        val migrated = QuickAppsConfig.sanitize(old)
        assertEquals(listOf("identity", "profile", "express"), migrated)
        assertEquals(migrated, QuickAppsConfig.sanitize(migrated))
        assertEquals(listOf("identity", "scan", "profile", "express"), SheetToolsConfig.sanitize(old))
    }

    @Test fun scannerIsOptionalOnlyInToolsNotOnHome() {
        assertEquals(listOf("timetable", "campus_calendar", "express", "learning"), QuickAppsConfig.DEFAULT_IDS)
        assertEquals(listOf("timetable", "campus_calendar", "express", "laundry"), SheetToolsConfig.DEFAULT_IDS)
        assertEquals("扫一扫", QuickAppId.label(QuickAppId.SCAN))
        val ids = listOf("express", "scan", "scan", "unknown")
        assertEquals(listOf("express"), QuickAppsConfig.sanitize(ids))
        assertEquals(listOf("express", "scan"), SheetToolsConfig.sanitize(ids))
        assertTrue(SheetToolsConfig.sanitize(emptyList()).isEmpty())
        assertEquals(1, QuickAppId.ALL.count { QuickAppId.label(it) == "扫一扫" })
    }

    @Test fun serialAndTicketDoNotSelectAServiceOrStartAnOrder() {
        assertEquals(sample, accepted("  $sample\n").https)
        assertEquals("0042", accepted(sample).tail)
        assertEquals("abcd", accepted("$station/skip?NQT=$uuid").tail)
        assertEquals("$station/skip?NQT=$uuid", accepted("http://H5.QIEKJ.COM/skip?NQT=$uuid").https)
        assertEquals("$station/skip?NQT=abcdefgh_123", accepted("h5.qiekj.com/skip?NQT=abcdefgh%5F123").https)
        assertEquals("$station/skip?sn=$sn&type=1", accepted("$station/skip?sn=$sn&type=1").https)
        assertEquals("h5.qiekj.com", accepted(sample).host)
        assertFalse(accepted(sample).toString().contains(sn))
        assertFalse(accepted(sample).toString().contains("qiekj"))
    }

    @Test fun commonGoodsAndSkuLinksAndNestedPages() {
        for (key in listOf("skuId", "sku_id", "goodsId", "goods_id", "id", "deviceId")) {
            val link = "$station/scan?$key=demo_0099"
            assertEquals(link, accepted(link).https)
        }
        for (link in listOf("$station/#/pages/scan/index?SN=$sn", "$station/nqt/$uuid",
            "$station/q/DEMO_54321", "https://qiekj.com/?SN=$sn")) {
            assertEquals(link, accepted(link).https)
        }
    }

    @Test fun pairedOutletKeepsTheMachineIdWithoutOpeningAnAmbiguousTarget() {
        val front = "$station/index.html#/scan?goodsId=M_0111&sku_id=S_0222"
        val back = "$station/skip.html?skuId=S_0222&goods_id=M_0111"
        for (link in listOf(front, back)) {
            assertEquals(link, accepted(link).https)
            assertEquals("0111", accepted(link).tail)
            assertSame(DeviceResult.Unsupported, DeviceCodes.identify("$link&goodsId=G_0333"))
            assertSame(DeviceResult.Unsupported, DeviceCodes.identify("$link&SN=$sn"))
        }
        assertEquals("abcd", accepted("$station/skip?code=$uuid").tail)
        assertSame(DeviceResult.Unsupported, DeviceCodes.identify("$station/skip?code=payment"))
        assertSame(DeviceResult.Unsupported, DeviceCodes.identify("$station/pay.html?SN=$sn"))
    }

    @Test fun noLinkIsInventedFromBareIdentifiers() {
        for (x in listOf(uuid, sn, "000042")) {
            assertSame(DeviceResult.IdentifierOnly, DeviceCodes.identify(x))
        }
    }

    @Test fun nonDeviceAndAmbiguousLinksNeverBecomeIntents() {
        val bad = listOf(null, "", "qiekj.com", "tel:0000000", "content://h5.qiekj.com/q/$uuid",
            "https://evil-qiekj.com/skip?SN=$sn", "https://h5.qiekj.com.example.com/skip?SN=$sn",
            "https://h5.qiekj.com@example.org/skip?SN=$sn", "https://user@h5.qiekj.com/skip?SN=$sn",
            "https://h5.qiekj.com:5789/skip?SN=$sn", "https://h5.qiekj.com./skip?SN=$sn",
            "file://h5.qiekj.com/skip?SN=$sn", "javascript:$sample", "intent://h5.qiekj.com/skip?SN=$sn",
            "$sample&SN=$sn", "$sample&nqt=$uuid", "$sample&sn=$sn", "$sample&token=abc",
            "$station/skip?NQT=abc", "$station/skip?SN=abcdef123456789", "$station/skip?SN=123",
            "$sample&url=https%3A%2F%2Fexample.org", "$sample#https://other.invalid/",
            "$station/../skip?SN=$sn", "$station/%2e%2e/scan?SN=$sn", "$station/login?id=000042",
            "$station/pay?id=000042", "$station/skip?NQT=abcdefgh%0A", "$station/skip?NQT=ab%ZZ",
            "$station/skip?SN=$sn&source=%26", "$sample#/scan?id=000042", "$sample&v=" + "1".repeat(1500),
            "$station/skip?SN=$sn\\@example.net", "https://qiekj.com/qr?SN=$sn%2F")
        bad.forEachIndexed { index, x ->
            assertSame("case $index", DeviceResult.Unsupported, DeviceCodes.identify(x))
        }
    }

    private fun pixels(value: String, side: Int = 384): IntArray {
        val qr = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, side, side)
        return IntArray(side * side) { if (qr[it % side, it / side]) 0xff000000.toInt() else -1 }
    }

    @Test fun galleryReadsNormalAndInvertedQrAndRejectsTwoAtOnce() {
        val normal = pixels(sample)
        for (photo in listOf(normal, IntArray(normal.size) { normal[it] xor 0xffffff })) {
            assertEquals(sample, (ScanPixels.fromPhoto(384,384,photo) as DeviceResult.Link).https)
        }
        val other = pixels("$station/scan?NQT=$uuid")
        val combined = IntArray(768 * 384) { i ->
            val row = i / 768
            val col = i % 768
            (if (col >= 384) other else normal)[row * 384 + col % 384]
        }
        assertSame(DeviceResult.Multiple, ScanPixels.fromPhoto(768, 384, combined))
    }

    @Test fun oneLightAndOneDarkQrInTheSamePhotoNeverPicksOneForTheUser() {
        val normal = pixels(sample)
        val inverted = pixels("$station/skip?NQT=$uuid")
        val dual = IntArray(768 * 384) { i ->
            val index = i / 768 * 384 + i % 384
            if (i % 768 < 384) normal[index] else inverted[index] xor 0xffffff
        }
        assertSame(DeviceResult.Multiple, ScanPixels.fromPhoto(768, 384, dual))
    }

    @Test fun cameraPreviewHandlesPaddingOffsetRotationAndCrop() {
        val qr = pixels(sample)
        val w = 640
        val h = 384
        val stride = w + 32
        val data = ByteBuffer.allocate(stride * h + 13).apply { position(13) }
        for (y in 0 until h) for (x in 0 until h) {
            data.put(13 + y * stride + (w - h) / 2 + x, qr[(h - x - 1) * h + y].toByte())
        }
        val result = ScanPixels.fromCamera(w, h, stride, data)
        assertEquals(sample, (result as DeviceResult.Link).https)
        assertEquals(13, data.position())
    }

    @Test fun textureViewIsNotRotatedTwice() {
        val portrait = PreviewMapping.fit(1280, 960, 600, 600, 90, 0)!!
        assertEquals(1f, portrait.scaleX, 0.001f)
        assertEquals(4f / 3, portrait.scaleY, 0.001f)
        assertEquals(0f, portrait.turn, 0.001f)
        val landscape = PreviewMapping.fit(1280, 720, 640, 640, 270, 90)!!
        assertEquals(-90f, landscape.turn, 0.001f)
        assertEquals(16f / 9, landscape.scaleY, 0.001f)
        assertEquals(1f, landscape.scaleX, 0.001f)
        assertNull(PreviewMapping.fit(1280, 720, 0, 0, 90, 0))
    }

    @Test fun damagedBuffersAndEmptyFramesAreHarmless() {
        assertNull(ScanPixels.fromPhoto(-1, 100, intArrayOf()))
        assertNull(ScanPixels.fromPhoto(300, 300, IntArray(90000)))
        assertNull(ScanPixels.fromCamera(640, 380, 700, ByteBuffer.allocate(38)))
        assertNull(ScanPixels.fromCamera(640, 380, 420, ByteBuffer.allocate(300000)))
        assertNull(ScanPixels.fromCamera(4096, 4096, 4096, ByteBuffer.allocate(0)))
    }
}
