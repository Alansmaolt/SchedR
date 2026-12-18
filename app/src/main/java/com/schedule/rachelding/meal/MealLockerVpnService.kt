package com.schedule.rachelding.meal

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 微信网页授权 code 的本地抓取。
 *
 * 微信只在自家 WebView 里完成公众号网页授权；授权完成后它会向
 * `http://cs.guangeiot.com/meal/?cabCode=…&code=…&state=…` 发一条明文 HTTP GET。
 *
 * 这里开一个只覆盖微信、只路由 cs.guangeiot.com 的 VPN 隧道（不影响微信其他流量）：
 *   - 看到微信发往该 IP:80 的 SYN，就手工回一个 SYN-ACK（伪造源）；
 *   - 微信完成握手后发出 HTTP 请求，从载荷里匹配 `&code=xxx`；
 *   - 拿到就写 MealLockerStore.pending_wx_code 并立即停止隧道。
 * 不代理、不转发任何业务流量（只把握手做到能读到请求行那一步）。
 *
 * 状态（同进程静态字段，UI 直接轮询；进程死了自动回到 IDLE）：
 *   IDLE → RESOLVING（解析目标 IP）→ READY（隧道已建立，可以拉微信）→ CAPTURED / FAILED
 *
 * 竞态修复（2026-12 线上「网页正常显示、抓不到 code」的根因）：
 *   旧实现 startService 后立刻 launchWeChat，VPN 还没 establish（worker 里还要做 DNS 解析）
 *   微信就已经把授权回调请求走了普通网络 → 页面正常显示、抓不到 code，同时占住 vpnWaiting
 *   180 秒导致再点没反应。现在 UI 必须等到 state==READY 才拉起微信；establish 失败/超时
 *   立即把错误透出并解除 vpnWaiting，可以原地重试。
 */
class MealLockerVpnService : VpnService() {

    @Volatile private var sessionGen = 0
    @Volatile private var tun: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
                START_NOT_STICKY
            }
            else -> {
                startCapture()
                // 进程被杀后不要让系统静默重启成「无界面抓取」
                START_NOT_STICKY
            }
        }
    }

    private fun startCapture() {
        val myGen = ++sessionGen
        closeTun()
        running.set(true)
        error = ""
        state = STATE_RESOLVING
        Thread {
            try {
                runSession(myGen)
            } catch (t: Throwable) {
                fail(myGen, "抓取服务异常：" + (t.message ?: t.javaClass.simpleName))
            }
            if (sessionGen == myGen) {
                running.set(false)
                closeTun()
                val st = state
                if (st == STATE_RESOLVING || st == STATE_READY) state = STATE_IDLE
                stopSelf()
            }
        }.apply {
            isDaemon = true
            name = "meal-locker-vpn"
            start()
        }
    }

    /** 一次抓取会话（单线程跑）：解析 → 建隧道 → 读包 → 抓 code */
    private fun runSession(myGen: Int) {
        val ips = resolveHostWithRetry(myGen)
        if (sessionGen != myGen || !running.get()) return
        if (ips.isEmpty()) {
            fail(myGen, "解析 cs.guangeiot.com 失败，请检查网络后重试")
            return
        }
        val builder = Builder()
            .setSession("外卖柜授权抓取")
            .addAddress("10.241.0.1", 32)
            .setBlocking(true)
        try {
            builder.addAllowedApplication("com.tencent.mm")
        } catch (t: Throwable) {
            fail(myGen, "未找到微信（com.tencent.mm），无法抓取授权")
            return
        }
        var hasV6 = false
        for (ip in ips) {
            when (ip.address.size) {
                4 -> runCatching { builder.addRoute(ip, 32) }
                16 -> {
                    if (!hasV6) {
                        hasV6 = true
                        runCatching { builder.addAddress("fd00:241::1", 64) }
                    }
                    runCatching { builder.addRoute(ip, 128) }
                }
            }
        }
        val pfd = try {
            builder.establish()
        } catch (t: Throwable) {
            fail(myGen, "VPN 建立失败：" + (t.message ?: t.javaClass.simpleName))
            return
        }
        if (pfd == null) {
            fail(myGen, "VPN 未建立（可能未授权或被其他 VPN 占用），请重试")
            return
        }
        if (sessionGen != myGen || !running.get()) {
            runCatching { pfd.close() }
            return
        }
        tun = pfd
        if (sessionGen == myGen) state = STATE_READY

        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buf = ByteArray(32768)
        try {
            while (running.get() && sessionGen == myGen) {
                val n = try {
                    input.read(buf)
                } catch (_: Exception) {
                    break
                }
                if (n < 0) break
                if (n == 0) continue
                val code = handlePacket(buf, n, output)
                if (code != null) {
                    runCatching { MealLockerStore(applicationContext).writePendingCode(code) }
                    state = STATE_CAPTURED
                    break
                }
            }
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
            closeTunIf(pfd)
        }
    }

    /** DNS 解析（最多 3 次重试）：空列表视为失败，由调用方报错，不再静默建一条没有路由的 VPN */
    private fun resolveHostWithRetry(myGen: Int): List<InetAddress> {
        repeat(3) { attempt ->
            if (sessionGen != myGen || !running.get()) return emptyList()
            val ips = runCatching { InetAddress.getAllByName(HOST).toList() }.getOrDefault(emptyList())
            if (ips.isNotEmpty()) return ips
            if (attempt < 2) runCatching { Thread.sleep(350L) }
        }
        return emptyList()
    }

    private fun fail(myGen: Int, msg: String) {
        if (sessionGen != myGen) return
        error = msg
        state = STATE_FAILED
        running.set(false)
    }

    @Synchronized
    private fun closeTun() {
        runCatching { tun?.close() }
        tun = null
    }

    @Synchronized
    private fun closeTunIf(pfd: ParcelFileDescriptor) {
        if (tun === pfd) tun = null
        runCatching { pfd.close() }
    }

    private fun stopCapture() {
        sessionGen++ // 使旧 worker 的收尾失效
        running.set(false)
        closeTun()
        error = ""
        state = STATE_IDLE
    }

    /** 处理一个原始 IP 包；返回抓到的 code（没抓到则 null） */
    private fun handlePacket(b: ByteArray, n: Int, out: OutputStream): String? {
        if (n < 20) return null
        if (((b[0].toInt() ushr 4) and 0xF) != 4) return null
        val ihl = (b[0].toInt() and 0xF) * 4
        if (ihl < 20 || n < ihl + 20) return null
        if ((b[9].toInt() and 0xFF) != 6) return null
        val totalLen = ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
        if (totalLen < ihl + 20) return null
        val tcp = ihl
        val dstPort = ((b[tcp + 2].toInt() and 0xFF) shl 8) or (b[tcp + 3].toInt() and 0xFF)
        if (dstPort != 80) return null
        val dataOff = ((b[tcp + 12].toInt() ushr 4) and 0xF) * 4
        if (dataOff < 20) return null
        val flags = b[tcp + 13].toInt() and 0xFF
        val payloadLen = totalLen - ihl - dataOff
        if (payloadLen > 0) {
            val end = minOf(n, totalLen).coerceAtMost(tcp + dataOff + payloadLen)
            val start = tcp + dataOff
            if (end > start) {
                val text = String(b, start, end - start, Charsets.ISO_8859_1)
                return extractCode(text)
            }
            return null
        }
        // SYN（不带 ACK）→ 回 SYN-ACK，让微信把 HTTP 请求发出来
        if ((flags and 0x02) != 0 && (flags and 0x10) == 0) {
            sendSynAck(b, ihl, tcp, out)
        }
        return null
    }

    private fun sendSynAck(b: ByteArray, ihl: Int, tcp: Int, out: OutputStream) {
        val clientIp = b.copyOfRange(12, 16)
        val serverIp = b.copyOfRange(16, 20)
        val clientPort = ((b[tcp].toInt() and 0xFF) shl 8) or (b[tcp + 1].toInt() and 0xFF)
        val clientSeq = readInt(b, tcp + 4)
        val serverSeq = clientSeq xor 0x13572468

        val p = ByteArray(40)
        // IPv4
        p[0] = 0x45
        p[1] = 0
        writeShort(p, 2, 40)
        writeShort(p, 4, ipId++ and 0xFFFF)
        writeShort(p, 6, 0x4000)
        p[8] = 64
        p[9] = 6
        System.arraycopy(serverIp, 0, p, 12, 4)
        System.arraycopy(clientIp, 0, p, 16, 4)
        writeShort(p, 10, checksum(p, 0, 20))
        // TCP
        writeShort(p, 20, 80)
        writeShort(p, 22, clientPort)
        writeInt(p, 24, serverSeq)
        writeInt(p, 28, clientSeq + 1)
        p[32] = 0x50
        p[33] = 0x12 // SYN | ACK
        writeShort(p, 34, 0xFFFF)
        writeShort(p, 36, 0)
        writeShort(p, 36, tcpChecksum(serverIp, clientIp, p))
        runCatching {
            out.write(p)
            out.flush()
        }
    }

    /** 从 HTTP 请求载荷里找 `&code=xxx`（要求同时出现 cabCode= 或 getUserToken） */
    private fun extractCode(text: String): String? {
        if (!text.contains("code=")) return null
        if (!text.contains("cabCode=") && !text.contains("getUserToken")) return null
        val m = Regex("(?:^|[?&])code=([A-Za-z0-9_\\-]{8,128})").find(text) ?: return null
        return m.groupValues[1]
    }

    override fun onRevoke() {
        stopCapture()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    // ── 原始包读写小工具（网络字节序） ─────────────────────────────

    private fun readInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun writeShort(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 8) and 0xFF).toByte()
        b[off + 1] = (v and 0xFF).toByte()
    }

    private fun writeInt(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    /** 16 位反码校验和（结果已取反） */
    private fun checksum(b: ByteArray, off: Int, len: Int): Int {
        var sum = 0
        var i = off
        val end = off + len
        while (i + 1 < end) {
            sum += ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (b[i].toInt() and 0xFF) shl 8
        while ((sum shr 16) != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    /** TCP 校验和：伪首部（src + dst + 0 + proto=6 + tcpLen）+ TCP 首部（20 字节，无载荷） */
    private fun tcpChecksum(src: ByteArray, dst: ByteArray, tcpPacket: ByteArray): Int {
        var sum = 0
        var i = 0
        while (i < 4) {
            sum += ((src[i].toInt() and 0xFF) shl 8) or (src[i + 1].toInt() and 0xFF)
            sum += ((dst[i].toInt() and 0xFF) shl 8) or (dst[i + 1].toInt() and 0xFF)
            i += 2
        }
        sum += 6
        sum += 20
        i = 20
        while (i + 1 < 40) {
            sum += ((tcpPacket[i].toInt() and 0xFF) shl 8) or (tcpPacket[i + 1].toInt() and 0xFF)
            i += 2
        }
        while ((sum shr 16) != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }

    companion object {
        const val ACTION_START = "com.schedule.rachelding.meal.action.START_CAPTURE"
        const val ACTION_STOP = "com.schedule.rachelding.meal.action.STOP_CAPTURE"

        /** 抓取隧道状态：UI 轮询用（同进程） */
        const val STATE_IDLE = 0
        const val STATE_RESOLVING = 1
        const val STATE_READY = 2
        const val STATE_CAPTURED = 3
        const val STATE_FAILED = 4

        @Volatile
        var state: Int = STATE_IDLE

        @Volatile
        var error: String = ""

        /** UI 发起新抓取前同步调用：立刻置「建立中」，避免读到上一次残留的 READY / FAILED */
        fun markRequested() {
            error = ""
            state = STATE_RESOLVING
        }

        private const val HOST = "cs.guangeiot.com"
        private var ipId = 1
    }
}
