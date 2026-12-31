package com.schedule.rachelding.notify

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.schedule.rachelding.data.ujing.UJingApi
import com.schedule.rachelding.data.ujing.UJingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 洗衣监控前台服务。
 *
 * ORDER 模式：15 秒拉一次 home/order/lastRunning，洗完（remainTime 归零 / 订单消失）发通知；
 * IDLE  模式：75 秒拉一次 devices/reserve，空出机器就通知；最长 2 小时后自停。
 */
class WasherWatchService : Service() {

    companion object {
        private const val FG_ID = 7301
        private const val ORDER_INTERVAL = 15_000L
        private const val IDLE_INTERVAL = 75_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val api = UJingApi()

    private var mode = ""
    private var storeId = ""
    private var deviceTypeId = 1
    /** 是否见到过「正在跑」的状态：没见到过就不算「洗完了」 */
    private var runningOrderId = 0L
    private var generation = 0L
    private var errors = 0
    private var lastSuccess = 0L

    private fun available() {
        lastSuccess = System.currentTimeMillis()
        errors = 0
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        WasherWatch.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val run = ++generation
        job?.cancel()
        runningOrderId = 0L
        errors = 0
        lastSuccess = 0L
        when (intent?.action) {
            WasherWatch.ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            WasherWatch.ACTION_START_ORDER -> {
                mode = "order"
            }
            WasherWatch.ACTION_START_IDLE -> {
                mode = "idle"
                storeId = intent.getStringExtra(WasherWatch.EXTRA_STORE_ID).orEmpty()
                deviceTypeId = intent.getIntExtra(WasherWatch.EXTRA_DEVICE_TYPE, 1)
            }
            else -> {
                // 服务被系统重建：回到上次的模式
                mode = WasherWatch.mode(this)
                storeId = WasherWatch.idleStoreId(this)
                deviceTypeId = WasherWatch.deviceTypeId(this)
            }
        }
        if (mode.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val first = if (mode == "idle") "盯 ${WasherWatch.storeName(this)} 的空位" else "盯当前订单"
        startForegroundCompat(WasherWatch.foreground(this, "$first · 正在检查…"))

        job = scope.launch { loop(run, startId) }
        return START_STICKY
    }

    private fun startForegroundCompat(n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(FG_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(FG_ID, n)
        }
    }

    private suspend fun loop(run: Long, startId: Int) {
        val store = UJingStore(applicationContext)
        val deadline = WasherWatch.until(this).takeIf { it > 0L }
            ?: (System.currentTimeMillis() + 4 * 60 * 60 * 1000L)
        fun active() = run == generation && WasherWatch.mode(this) == mode &&
            (mode != "idle" || (storeId == WasherWatch.idleStoreId(this) && deviceTypeId == WasherWatch.deviceTypeId(this)))
        while (active() && System.currentTimeMillis() < deadline) {
            val token = runCatching { withContext(Dispatchers.IO) { store.current().token } }.getOrNull()
            if (!active()) return
            if (token == null) {
                unavailable()
            } else if (token.isBlank()) {
                WasherWatch.alert(this, "洗衣监控停用", "U净未登录，请先登录再开启监控")
                break
            } else if (if (mode == "order") checkOrder(token, ::active) else checkIdle(token, ::active)) break
            val remaining = deadline - System.currentTimeMillis()
            val base = if (mode == "order") ORDER_INTERVAL else IDLE_INTERVAL
            delay(minOf(remaining.coerceAtLeast(0), washerCheckDelay(base, errors)))
        }
        if (active()) {
            WasherWatch.clearMode(this)
            stopSelf(startId)
        }
    }

    private fun unavailable(): Boolean {
        errors = (errors + 1).coerceAtMost(5)
        val last = if (lastSuccess > 0L) " · 上次成功 " + android.text.format.DateFormat.format("HH:mm", lastSuccess) else ""
        startForegroundCompat(WasherWatch.foreground(this, "状态未知 · 将自动重试$last"))
        return false
    }

    private suspend fun checkOrder(token: String, active: () -> Boolean): Boolean {
        val d = runCatching {
            withContext(Dispatchers.IO) { api.washerLastRunning(token) }
        }.getOrNull()?.takeIf { it.ok }?.obj
        if (!active()) return true
        if (d == null) return unavailable()

        if (!d.has("orderId")) return unavailable()
        val oid = d.optLong("orderId", -1L)
        if (oid < 0L || (runningOrderId != 0L && oid != 0L && oid != runningOrderId)) return unavailable()
        val remain = d?.optInt("remainTime", 0) ?: 0
        val payFlag = d?.optInt("payFlag", 0) ?: 0
        val status = d?.optString("status").orEmpty()
        val remark = d?.optString("statusRemark").orEmpty()
        val model = d?.optString("workModel").orEmpty()
        val deviceNo = d?.optString("deviceNo").orEmpty()

        // 状态码可能是两位且被中文 remark 掩盖；运行中优先看 remain，其次 remark / status
        val runningNow = remain > 0 || remark.contains("运行") || status == "1"
        if (oid > 0 && runningNow) {
            available()
            runningOrderId = oid
            val text = if (remain > 0) {
                "${model.ifBlank { "洗衣" }} · 剩余 %d:%02d".format(remain / 60, remain % 60)
            } else {
                "${model.ifBlank { "洗衣" }} · 进行中"
            }
            startForegroundCompat(WasherWatch.foreground(this, text))
            return false
        }

        // 之前确实在跑，现在没了 / 归零 → 洗完
        if (runningOrderId > 0L && ((oid == 0L && payFlag == 1) ||
                (oid == runningOrderId && (remark.contains("完成") || remark.contains("结束"))))) {
            WasherWatch.alert(
                this,
                "洗衣完成",
                (listOfNotNull(model.ifBlank { null }, deviceNo.ifBlank { null }).joinToString(" · ")
                    .ifBlank { "洗衣机" }) + " 洗完了，记得取衣服",
            )
            return true
        }
        if (runningOrderId > 0L || (oid > 0L && status.isBlank() && remark.isBlank())) return unavailable()
        available()
        startForegroundCompat(WasherWatch.foreground(this, "等待订单开始…"))
        return false
    }

    /** @return true 表示该收工了 */
    private suspend fun checkIdle(token: String, active: () -> Boolean): Boolean {
        if (storeId.isBlank()) return true
        val d = runCatching {
            withContext(Dispatchers.IO) { api.washerReserve(token, storeId, deviceTypeId) }
        }.getOrNull()?.takeIf { it.ok }?.obj
        if (!active()) return true
        if (d == null) return unavailable()

        val devices = d.optJSONArray("devices") ?: return unavailable()
        val selected = (0 until devices.length()).mapNotNull { devices.optJSONObject(it) }.firstOrNull {
            it.optInt("deviceTypeId", if (devices.length() == 1) deviceTypeId else -1) == deviceTypeId
        }
        val device = selected?.optJSONObject("device") ?: return unavailable()
        val free = device.optInt("free", -1)
        val total = device.optInt("total", -1)
        val wait = device.optInt("waitTime", 0)
        if (total <= 0 || free !in 0..total) return unavailable()
        available()

        if (free > 0) {
            WasherWatch.alert(
                this,
                "空出机器了",
                "${WasherWatch.storeName(this)} 空出 $free 台（共 $total），可以下单了",
            )
            return true
        }
        startForegroundCompat(
            WasherWatch.foreground(
                this,
                if (wait > 0) "暂无空机 · 约 $wait 分钟" else "暂无空机 · 监控中",
            ),
        )
        return false
    }

    override fun onDestroy() {
        generation++
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}

internal fun washerCheckDelay(interval: Long, errors: Int): Long =
    (interval * (1L shl errors.coerceIn(0, 5))).coerceAtMost(300_000L)
