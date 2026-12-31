package com.schedule.rachelding.meal

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 微信网页授权 code 的本地抓取。
 *
 * 微信只在自家 WebView 里完成公众号网页授权：打开
 * `http://cs.guangeiot.com/meal/?cabCode=…&ut=out` 后页面会带参数跳转到
 * open.weixin.qq.com 的 OAuth 页，用户允许后微信再跳回
 * `http://cs.guangeiot.com/meal/?cabCode=…&code=…&state=…`。
 *
 * 这里开一个只覆盖微信、只路由 cs.guangeiot.com 的 VPN 隧道（不影响微信其他流量）：
 *   - 对微信发往该主机的 TCP 连接做透明中继（userspace TCP 应答 + 真实 Socket 转发），
 *     页面 HTML / JS / CSS / 接口及 OAuth 跳转都能正常加载 —— 这是能走到授权页的前提；
 *   - 只有请求里同时带 `code=` 与 `cabCode=`（或 getUserToken）的回调请求才被截下：
 *     写 MealLockerStore.pending_wx_code、给微信回 RST 并立即停止隧道（页面报连接错误即成功）；
 *   - 回调请求不转发给服务器，避免 OAuth code 被网页 JS 先消费掉。
 *
 * 状态（同进程静态字段，UI 直接轮询；进程死了自动回到 IDLE）：
 *   IDLE → RESOLVING（解析目标 IP）→ READY（隧道已建立，可以拉微信）→ CAPTURED / FAILED
 */
class MealLockerVpnService : VpnService() {

    /** 一条 TCP 中继连接：client 侧是 VPN 里的微信，server 侧是真实 Socket */
    private class RelayConn(
        val clientIp: ByteArray,
        val clientPort: Int,
        val serverIp: ByteArray,
        val serverPort: Int,
        val socket: Socket,
        val ourIsn: Int,
        @Volatile var clientSeqNext: Int,
    ) {
        val input: InputStream = socket.getInputStream()
        val output: OutputStream = socket.getOutputStream()
        val requestBuf = ByteArrayOutputStream()
        var ourSeq: Int = ourIsn + 1   // 下一个要发送给微信的序号
        var sendUna: Int = ourIsn + 1  // 最早未确认序号
        var sndWnd: Int = 65535        // 微信通告的接收窗口（未协商 window scale，16 位）
        @Volatile var dead = false
    }

    @Volatile private var sessionGen = 0
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var tunOut: OutputStream? = null
    private val running = AtomicBoolean(false)
    private val conns = ConcurrentHashMap<Int, RelayConn>()
    private val rnd = Random()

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

    /** 一次抓取会话（单线程跑）：解析 → 建隧道 → 读包中继 → 抓 code */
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
        // 只路由 IPv4：中继只处理 IPv4 包；该域名没有 AAAA，避免把 v6 流量吞进隧道
        var hasV4 = false
        for (ip in ips) {
            if (ip.address.size == 4) {
                runCatching { builder.addRoute(ip, 32) }
                hasV4 = true
            }
        }
        if (!hasV4) {
            fail(myGen, "cs.guangeiot.com 没有 IPv4 地址，无法抓取")
            return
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
        Log.i(TAG, "READY routes=" + ips.joinToString(",") { it.hostAddress ?: "?" })

        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        tunOut = output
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
                val code = handlePacket(buf, n)
                if (code != null) {
                    runCatching { MealLockerStore(applicationContext).writePendingCode(code) }
                    state = STATE_CAPTURED
                    break
                }
            }
        } finally {
            tunOut = null
            closeAllConns()
            runCatching { input.close() }
            runCatching { output.close() }
            closeTunIf(pfd)
        }
    }

    /**
     * 反复解析目标主机，多次采样取 IPv4 并集。
     *
     * cs.guangeiot.com 是 EdgeOne CDN，每次 DNS 查询返回的 A 记录会在轮转池（实测约 5 个 IP）
     * 里变化；只路由一次解析到的 2~3 个 IP 时，微信后面的请求很容易落到没被路由的 IP 上，
     * 直接绕过隧道（页面能正常显示，但抓不到 code）。
     */
    private fun resolveHostWithRetry(myGen: Int): List<InetAddress> {
        val byKey = LinkedHashMap<String, InetAddress>()
        repeat(12) { attempt ->
            if (sessionGen != myGen || !running.get()) return emptyList()
            val ips = runCatching { InetAddress.getAllByName(HOST).toList() }.getOrDefault(emptyList())
            for (ip in ips) {
                if (ip.address.size == 4) {
                    val key = ip.hostAddress ?: continue
                    byKey[key] = ip
                }
            }
            if (attempt < 11) {
                runCatching { Thread.sleep(if (byKey.isEmpty()) 350L else 60L) }
            }
        }
        return byKey.values.toList()
    }

    private fun fail(myGen: Int, msg: String) {
        if (sessionGen != myGen) return
        Log.w(TAG, "FAIL $msg")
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
        closeAllConns()
        error = ""
        state = STATE_IDLE
    }

    private fun closeConn(c: RelayConn) {
        c.dead = true
        runCatching { c.socket.close() }
    }

    private fun closeAllConns() {
        for (c in conns.values) closeConn(c)
        conns.clear()
    }

    /** 处理一个原始 IP 包（IPv4 + TCP）；返回抓到的 code（没抓到则 null） */
    private fun handlePacket(b: ByteArray, n: Int): String? {
        if (n < 20) return null
        if (((b[0].toInt() ushr 4) and 0xF) != 4) return null
        val ihl = (b[0].toInt() and 0xF) * 4
        if (ihl < 20 || n < ihl + 20) return null
        if ((b[9].toInt() and 0xFF) != 6) return null
        val totalLen = ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
        if (totalLen < ihl + 20) return null
        val tcp = ihl
        val clientPort = u16(b, tcp)
        val serverPort = u16(b, tcp + 2)
        val dataOff = ((b[tcp + 12].toInt() ushr 4) and 0xF) * 4
        if (dataOff < 20) return null
        val flags = b[tcp + 13].toInt() and 0xFF
        val payloadLen = totalLen - ihl - dataOff
        val end = minOf(n, totalLen)
        val payloadStart = tcp + dataOff
        val clientIp = b.copyOfRange(12, 16)
        val serverIp = b.copyOfRange(16, 20)
        val seq = readInt(b, tcp + 4)

        // SYN（不带 ACK）：连真实服务器，回 SYN-ACK 建中继
        if ((flags and 0x02) != 0 && (flags and 0x10) == 0) {
            Log.d(TAG, "SYN :$clientPort -> ${InetAddress.getByAddress(serverIp).hostAddress}:$serverPort")
            conns.remove(clientPort)?.let { closeConn(it) }
            val sock = try {
                Socket().apply {
                    tcpNoDelay = true
                    connect(InetSocketAddress(InetAddress.getByAddress(serverIp), serverPort), CONNECT_TIMEOUT_MS)
                }
            } catch (_: Throwable) {
                sendTcp(serverIp, clientIp, serverPort, clientPort, 0, seq + 1, 0x14, null, 0, 0) // RST|ACK
                return null
            }
            val conn = RelayConn(clientIp, clientPort, serverIp, serverPort, sock, rnd.nextInt(), seq + 1)
            conns[clientPort] = conn
            synchronized(conn) {
                sendTcp(serverIp, clientIp, serverPort, clientPort, conn.ourIsn, seq + 1, 0x12, null, 0, 0)
            }
            startServerReader(conn)
            return null
        }

        val conn = conns[clientPort] ?: return null

        // 微信的 ACK / 窗口通告：推进发送侧未确认序号并更新对端接收窗口
        val ackNum = readInt(b, tcp + 8)
        val win = u16(b, tcp + 14)
        synchronized(conn) {
            val adv = ackNum - conn.sendUna
            if (adv > 0 && ackNum - conn.ourSeq <= 0) conn.sendUna = ackNum
            conn.sndWnd = win
        }

        if ((flags and 0x04) != 0) { // RST
            conns.remove(clientPort)
            closeConn(conn)
            return null
        }

        if (payloadLen > 0 && end > payloadStart) {
            val len = end - payloadStart
            // 只有明文 HTTP（80）才看请求内容：命中带 code 的授权回调就截下（不转发给服务器）
            if (serverPort == 80) {
                conn.requestBuf.write(b, payloadStart, len)
                if (conn.requestBuf.size() > 32 * 1024) conn.requestBuf.reset()
                val text = String(conn.requestBuf.toByteArray(), Charsets.ISO_8859_1)
                val code = extractCode(text)
                if (code != null) {
                    Log.i(TAG, "captured code from request, len=${code.length}")
                    conns.remove(clientPort)
                    synchronized(conn) {
                        sendTcp(
                            conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                            conn.ourSeq, seq + len, 0x14, null, 0, 0, // RST|ACK
                        )
                    }
                    closeConn(conn)
                    return code
                }
                if (text.contains("\r\n\r\n")) conn.requestBuf.reset()
            }
            val diff = seq - conn.clientSeqNext
            if (diff == 0) {
                try {
                    synchronized(conn) {
                        conn.clientSeqNext = seq + len
                        conn.output.write(b, payloadStart, len)
                        conn.output.flush()
                        sendTcp(
                            conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                            conn.ourSeq, conn.clientSeqNext, 0x10, null, 0, 0, // ACK
                        )
                    }
                } catch (_: Throwable) {
                    conns.remove(clientPort)
                    closeConn(conn)
                }
            } else {
                // 重复/乱序：只回当前 ACK
                synchronized(conn) {
                    sendTcp(
                        conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                        conn.ourSeq, conn.clientSeqNext, 0x10, null, 0, 0,
                    )
                }
            }
            return null
        }

        if ((flags and 0x01) != 0) { // FIN
            conns.remove(clientPort)
            synchronized(conn) {
                sendTcp(
                    conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                    conn.ourSeq, seq + 1, 0x11, null, 0, 0, // FIN|ACK
                )
            }
            closeConn(conn)
            return null
        }
        return null
    }

    /** 服务器 → 微信：把真实 Socket 读到的数据按 TCP 包写回 VPN */
    private fun startServerReader(conn: RelayConn) {
        Thread {
            val buf = ByteArray(1300)
            try {
                while (!conn.dead) {
                    val n = conn.input.read(buf)
                    if (n < 0) {
                        synchronized(conn) {
                            if (!conn.dead) {
                                val s = conn.ourSeq
                                conn.ourSeq = s + 1
                                sendTcp(
                                    conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                                    s, conn.clientSeqNext, 0x11, null, 0, 0, // FIN|ACK
                                )
                            }
                        }
                        conns.remove(conn.clientPort, conn)
                        closeConn(conn)
                        break
                    }
                    if (n > 0) {
                        var sent = 0
                        while (sent < n && !conn.dead) {
                            var chunk = 0
                            var s = 0
                            synchronized(conn) {
                                // 等微信把接收窗口放出来（未协商 window scale，窗口为 16 位）
                                if (conn.sndWnd > 0) {
                                    val inFlight = conn.ourSeq - conn.sendUna
                                    val avail = conn.sndWnd - inFlight
                                    if (avail > 0) {
                                        chunk = minOf(n - sent, 1300, avail)
                                        s = conn.ourSeq
                                        conn.ourSeq = s + chunk
                                        sendTcp(
                                            conn.serverIp, conn.clientIp, conn.serverPort, conn.clientPort,
                                            s, conn.clientSeqNext, 0x18, buf, sent, chunk, // PSH|ACK
                                        )
                                        sent += chunk
                                    }
                                }
                            }
                            if (chunk == 0) Thread.sleep(20)
                        }
                    }
                }
            } catch (_: Throwable) {
                // socket 关闭 / VPN 已停
            }
        }.apply {
            isDaemon = true
            name = "meal-vpn-relay"
            start()
        }
    }

    /** 从 HTTP 请求载荷里找 `&code=xxx`（要求同时出现 cabCode= 或 getUserToken） */
    private fun extractCode(text: String): String? {
        if (!text.contains("code=")) return null
        if (!text.contains("cabCode=") && !text.contains("getUserToken")) return null
        val m = Regex("(?:^|[?&])code=([A-Za-z0-9_\\-]{8,128})").find(text) ?: return null
        return m.groupValues[1]
    }

    /** 构造一个 IPv4+TCP 包写回 tun（无载荷时传 len=0） */
    private fun sendTcp(
        srcIp: ByteArray, dstIp: ByteArray,
        srcPort: Int, dstPort: Int,
        seq: Int, ack: Int, flags: Int,
        payload: ByteArray?, off: Int, len: Int,
    ) {
        val out = tunOut ?: return
        val total = 40 + len
        val p = ByteArray(total)
        p[0] = 0x45
        p[1] = 0
        writeShort(p, 2, total)
        writeShort(p, 4, ipId++ and 0xFFFF)
        writeShort(p, 6, 0x4000)
        p[8] = 64
        p[9] = 6
        System.arraycopy(srcIp, 0, p, 12, 4)
        System.arraycopy(dstIp, 0, p, 16, 4)
        writeShort(p, 10, checksum(p, 0, 20))
        writeShort(p, 20, srcPort)
        writeShort(p, 22, dstPort)
        writeInt(p, 24, seq)
        writeInt(p, 28, ack)
        p[32] = 0x50
        p[33] = flags.toByte()
        writeShort(p, 34, 0xFFFF)
        writeShort(p, 36, 0)
        writeShort(p, 38, 0)
        if (payload != null && len > 0) System.arraycopy(payload, off, p, 40, len)
        writeShort(p, 36, tcpChecksum(srcIp, dstIp, p, 20, 20 + len))
        synchronized(this) {
            runCatching {
                out.write(p)
                out.flush()
            }
        }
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

    private fun u16(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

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

    /** TCP 校验和：伪首部（src + dst + 0 + proto=6 + tcpLen）+ TCP 段（头 20 字节 + 载荷） */
    private fun tcpChecksum(src: ByteArray, dst: ByteArray, pkt: ByteArray, off: Int, tcpLen: Int): Int {
        var sum = 0
        var i = 0
        while (i < 4) {
            sum += ((src[i].toInt() and 0xFF) shl 8) or (src[i + 1].toInt() and 0xFF)
            sum += ((dst[i].toInt() and 0xFF) shl 8) or (dst[i + 1].toInt() and 0xFF)
            i += 2
        }
        sum += 6
        sum += tcpLen
        var j = 0
        while (j + 1 < tcpLen) {
            sum += ((pkt[off + j].toInt() and 0xFF) shl 8) or (pkt[off + j + 1].toInt() and 0xFF)
            j += 2
        }
        if (j < tcpLen) sum += (pkt[off + j].toInt() and 0xFF) shl 8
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

        private const val TAG = "MealVpn"
        private const val HOST = "cs.guangeiot.com"
        private const val CONNECT_TIMEOUT_MS = 6000
        private var ipId = 1
    }
}
