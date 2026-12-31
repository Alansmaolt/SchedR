package com.schedule.rachelding.ui.ujing

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class DryerProbeTest {
    private val data = UUID.randomUUID()
    private val ack = UUID.randomUUID()
    private val channels = listOf(data, ack)

    @Test fun waitsForEachChannelAndIgnoresOtherCallbacks() = runBlocking {
        val session = DryerSubscriptions()
        val submitted = mutableListOf<UUID>()
        val job = launch {
            assertTrue(session.enable(channels, log = {}) { submitted.add(it) })
        }
        yield()
        session.onWrite(ack, 0)
        yield()
        assertEquals(listOf(data), submitted)
        session.onWrite(data, 0)
        while (submitted.size == 1 && job.isActive) yield()
        assertEquals(channels, submitted)
        session.onWrite(data, 0)
        yield()
        assertTrue(job.isActive)
        session.onWrite(ack, 0)
        job.join()
    }

    @Test fun singleConfirmationAndStaleSessionCannotPass() = runBlocking {
        val session = DryerSubscriptions()
        val old = DryerSubscriptions()
        assertFalse(session.enable(channels, 40, {}) {
            if (it == data) session.onWrite(data, 0) else old.onWrite(ack, 0)
            true
        })
    }

    @Test fun rejectedWriteFailureAndDisconnectStopSetup() = runBlocking {
        val failed = DryerSubscriptions()
        assertFalse(failed.enable(channels, log = {}) {
            assertEquals(data, it)
            failed.onWrite(it, 133)
            true
        })
        assertFalse(DryerSubscriptions().enable(channels, log = {}) { false })
        val closed = DryerSubscriptions()
        assertFalse(closed.enable(channels, log = {}) { closed.disconnect(); true })
    }

    @Test fun directAndNestedQueryResponsesUseOneFrameIdPerBatch() {
        val arr = JSONArray()
            .put(JSONObject().put("packageSerialNum", 2).put("packagePayload", "bb"))
            .put(JSONObject().put("packageSerialNum", 1).put("packagePayLength", 2).put("packagePayload", "AAcc"))
        val obj = JSONObject().put("data", arr)
        for (response in listOf(arr, obj, JSONObject().put("data", obj))) {
            var next = 1
            assertEquals(listOf("01020102AACC", "01020201BB"), dryerQueryFrames(response) { next++ })
            assertEquals(2, next)
        }
    }

    @Test fun startWashPayloadsAreWrappedWithOfficialFrameHeader() {
        // 官方 bleTest.js 的 B()：frameNum + total + packageSerialNum + packagePayLength + packagePayload
        val order = JSONObject().put("data", JSONArray()
            .put(JSONObject().put("packageSerialNum", 1).put("packagePayLength", 12)
                .put("packagePayload", "6E6211EAC842B23BE2BC1F7142BCECFF"))
            .put(JSONObject().put("packageSerialNum", 2).put("packagePayLength", 16)
                .put("packagePayload", "8122A83B38CDEBC9A6F1FAAF7BB5F2AB"))
            .put(JSONObject().put("packageSerialNum", 3).put("packagePayLength", 7)
                .put("packagePayload", "910F346663917B51")))
        var next = 7
        val q = decodeDryerQuery(order) { next++ }
        assertEquals(
            listOf(
                "0703010C6E6211EAC842B23BE2BC1F7142BCECFF",
                "070302108122A83B38CDEBC9A6F1FAAF7BB5F2AB",
                "07030307910F346663917B51",
            ),
            q.frames,
        )
        assertEquals(8, next)
        assertTrue(decodeDryerQuery(JSONObject().put("data", JSONObject.NULL)) { error("consumed id") }.frames.isEmpty())
    }

    @Test fun invalidOrPartialBatchIsNotWritten() {
        val good = JSONObject().put("packageSerialNum", 1).put("packagePayload", "aa")
        for (response in listOf(null, JSONObject.NULL, JSONArray(), JSONArray().put(good).put(good),
            JSONArray().put(good).put(JSONObject()), JSONArray().put(JSONObject().put("packagePayload", "xyz")))) {
            assertTrue(dryerQueryFrames(response) { error("consumed id") }.isEmpty())
        }
    }

    @Test fun singletonQueryAndNullDataAreDistinct() {
        val part = JSONObject().put("packagePayload", "aabb").put("packageSerialNum", "1")
        assertEquals(listOf("01010102AABB"), decodeDryerQuery(JSONObject().put("data", part)) { 1 }.frames)
        val missing = decodeDryerQuery(JSONObject().put("data", JSONObject.NULL)) { error("consumed id") }
        assertTrue(missing.emptyData)
        assertTrue(missing.frames.isEmpty())
        val other = decodeDryerQuery(JSONObject().put("other", "private-value")) { error("consumed id") }
        assertFalse(other.emptyData)
        assertFalse(other.problem.contains("private-value"))
        assertTrue(other.frames.isEmpty())
    }

    @Test fun busyMayClearOnlyAfterServerRefresh() = runBlocking {
        val left = DryerUnit("hub.1", 1, "左机", 3, "")
        var calls = 0
        val after = recheckDryer(left, { id ->
            assertEquals("hub.1", id)
            left.copy(status = if (++calls == 2) 1 else 3)
        }, wait = {}, log = {})
        assertEquals(2, calls)
        assertTrue(DryerSync(true, "").readyForOrder(after))
        assertFalse(DryerSync(false, "").readyForOrder(after))
    }

    @Test fun persistentBusyOrFailedLookupStopsBeforeOrdering() = runBlocking {
        for (status in listOf(3, -1)) {
            val right = DryerUnit("hub.2", 2, "右机", 1, "")
            val calls = mutableListOf<String>()
            val after = recheckDryer(right, { calls.add(it); right.copy(status = status) }, wait = {}, log = {})
            assertEquals(listOf("hub.2", "hub.2", "hub.2"), calls)
            assertFalse(DryerSync(true, "").readyForOrder(after))
        }
    }

    @Test fun checkoutRejectionCannotBeClearedByIdlePolling() {
        assertTrue(dryerOrderBusy(1213, ""))
        assertTrue(dryerOrderBusy(1, "当前设备已经在运行中，请选择其他设备！"))
        assertFalse(dryerOrderBusy(1002, "参数错误"))
        val blocked = DryerUnit("hub.1", 1, "左机", 1, "", orderRejected = true)
        assertFalse(DryerSync(true, "").readyForOrder(blocked.copy(status = 1)))
    }

    @Test fun paymentCannotFallBackToOtherSide() {
        val left = DryerUnit("hub.1", 1, "左机", 1, "")
        val right = DryerUnit("hub.2", 2, "右机", 3, "")
        assertEquals(left, listOf(right, left).paymentTarget("hub.1"))
        assertNull(listOf(right).paymentTarget("hub.1"))
        assertNull(listOf(left, left).paymentTarget("hub.1"))
        assertNull(listOf(left).paymentTarget(""))
    }

    @Test fun handshakeLengthByteIsKeptZero() {
        val packet = UJingBleClient.parse(byteArrayOf(0,1,1,0,2,3,4,5,6,7,8,9))!!
        // 官方 H5：包头长度字节原样保留（握手包为 0），dataReport/ACK 都用这个值
        assertEquals(0, packet.len)
        assertEquals(8, packet.payload.size)
        assertEquals("0001020000", UJingBleClient.buildAck(listOf(packet)))
    }

    @Test fun onlyConfirmedIdleCanStart() {
        val right = DryerUnit("hub.2", 2, "右机", 3, "0")
        assertEquals("占用(3)", dryerStatusLabel(right.status))
        for (status in listOf(-1,0,2,3)) assertFalse(right.copy(status = status).canStart)
        assertFalse(right.copy(orderId = "42").canStart)
        assertTrue(right.copy(status = 1).canStart)
    }
}
