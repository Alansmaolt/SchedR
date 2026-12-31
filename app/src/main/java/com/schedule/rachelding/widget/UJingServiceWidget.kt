package com.schedule.rachelding.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.schedule.rachelding.R
import com.schedule.rachelding.data.ujing.UJingApi
import com.schedule.rachelding.data.ujing.UJingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** 喝水 / 洗澡服务组件，动作层走 U净 云端接口（饮水下单、洗浴激活/取消）。 */
enum class UJingWidgetService { WATER, SHOWER }

data class UJingWidgetBinding(
    val service: String,
    val deviceId: String,
    val label: String,
    val subjectId: Int = 0,
)

/** 一次取水的收尾结果（毫升 / 花费 / 余额分） */
data class UJingWaterResult(val ml: Int, val price: Double, val balanceFen: Long, val at: Long)

/** 每个组件实例显式存自己的目标设备，不存 token。 */
class UJingWidgetStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("ujing_service_widgets", Context.MODE_PRIVATE)

    fun binding(id: Int): UJingWidgetBinding? = runCatching {
        val raw = prefs.getString("binding_$id", null) ?: return null
        val o = JSONObject(raw)
        val svc = o.optString("service")
        val dev = o.optString("device")
        if (svc.isBlank() || dev.isBlank()) return null
        UJingWidgetBinding(svc, dev, o.optString("label").ifBlank { dev.takeLast(4) }, o.optInt("subject", 0))
    }.getOrNull()

    fun save(id: Int, b: UJingWidgetBinding) {
        val json = JSONObject()
            .put("service", b.service)
            .put("device", b.deviceId)
            .put("label", b.label)
            .put("subject", b.subjectId)
            .toString()
        prefs.edit().putString("binding_$id", json).apply()
    }

    fun delete(id: Int) {
        prefs.edit()
            .remove("binding_$id").remove("note_$id")
            .remove("order_$id").remove("order_at_$id")
            .remove("res_ml_$id").remove("res_price_$id").remove("res_bal_$id").remove("res_at_$id")
            .remove("active_checks_$id")
            .apply()
    }

    fun note(id: Int): String = prefs.getString("note_$id", "").orEmpty()
    fun setNote(id: Int, v: String) = prefs.edit().putString("note_$id", v.take(70)).apply()

    /** 正在进行的取水订单 */
    fun orderId(id: Int): String = prefs.getString("order_$id", "").orEmpty()
    fun orderAt(id: Int): Long = prefs.getLong("order_at_$id", 0L)
    fun setOrder(id: Int, orderId: String, at: Long) =
        prefs.edit().putString("order_$id", orderId).putLong("order_at_$id", at).apply()

    /** 最近一次取水结果 */
    fun result(id: Int): UJingWaterResult? {
        val ml = prefs.getInt("res_ml_$id", -1)
        val at = prefs.getLong("res_at_$id", 0L)
        if (ml < 0 || at <= 0L) return null
        return UJingWaterResult(
            ml = ml,
            price = prefs.getFloat("res_price_$id", 0f).toDouble(),
            balanceFen = prefs.getLong("res_bal_$id", -1L),
            at = at,
        )
    }

    fun setResult(id: Int, r: UJingWaterResult) {
        prefs.edit()
            .putInt("res_ml_$id", r.ml)
            .putFloat("res_price_$id", r.price.toFloat())
            .putLong("res_bal_$id", r.balanceFen)
            .putLong("res_at_$id", r.at)
            .apply()
    }

    /** 洗浴「active 但 ttl<=0」的复查次数（用于末端自动收尾，避免卡在 RUNNING） */
    fun activeChecks(id: Int): Int = prefs.getInt("active_checks_$id", 0)
    fun setActiveChecks(id: Int, n: Int) = prefs.edit().putInt("active_checks_$id", n).apply()
}

/** 绑定页选设备用：读 U净 ViewModel 写下的本地绑定文件（饮水两格 + 当前浴室信息）。 */
object UJingLocalDevices {
    data class Slot(val cd: String, val label: String)

    fun read(context: Context): JSONObject? = runCatching {
        val f = File(context.applicationContext.filesDir, "ujing_devices.json")
        if (!f.exists()) null else JSONObject(f.readText())
    }.getOrNull()

    fun waterSlots(context: Context): List<Slot> {
        val arr = read(context)?.optJSONArray("water") ?: return emptyList()
        val out = ArrayList<Slot>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val cd = e.optString("cd")
            if (cd.isNotBlank()) out += Slot(cd, e.optString("label").ifBlank { "设备 ${cd.takeLast(4)}" })
        }
        return out
    }

    fun showerStore(context: Context): String = read(context)?.optString("showerStore").orEmpty()
    fun showerSubject(context: Context): Int = read(context)?.optInt("showerSubject", 0) ?: 0
}

/**
 * 组件配色：RemoteViews 的 `@color/xxx` / `@drawable/xxx` 由**宿主（桌面）**解析，只跟系统夜间模式走；
 * 而代码里的 `ContextCompat.getColor(context, ...)` 走的是**本 App** 的配置（跟 App 外观设置）。
 * 两边混用就会出现「App 深色 + 系统浅色 → 白底白字」。
 * 现在全部走 [WidgetColors] 显式取色（跟随 App 外观 / 强制浅色 / 强制深色），并显式 set 进 RemoteViews。
 */

abstract class ServiceControlWidgetProvider : AppWidgetProvider() {
    abstract val service: UJingWidgetService

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        launchAsync(context) {
            appWidgetIds.forEach { UJingWidgetEngine.update(context.applicationContext, service, it) }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        launchAsync(context) { UJingWidgetEngine.update(context.applicationContext, service, id) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { UJingWidgetStore(context).delete(it) }
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        oldIds.forEach { UJingWidgetStore(context).delete(it) }
        newIds.forEach { UJingWidgetStore(context).delete(it) }
        onUpdate(context, AppWidgetManager.getInstance(context), newIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_RUN -> {
                val id = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    launchAsync(context) {
                        val app = context.applicationContext
                        UJingWidgetEngine.runAction(app, service, id)
                        UJingWidgetEngine.update(app, service, id)
                        UJingWidgetEngine.recheckSoon(app, service, id)
                    }
                }
            }
            ACTION_REFRESH -> {
                val id = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                launchAsync(context) {
                    val app = context.applicationContext
                    if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                        UJingWidgetEngine.update(app, service, id)
                    } else {
                        UJingWidgetEngine.updateAll(app, service)
                    }
                }
            }
            else -> super.onReceive(context, intent)
        }
    }

    private fun launchAsync(context: Context, block: suspend () -> Unit) {
        val res = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                block()
            } catch (_: Throwable) {
            } finally {
                runCatching { res.finish() }
            }
        }
    }

    companion object {
        const val ACTION_RUN = "com.schedule.rachelding.widget.SERVICE_RUN"
        const val ACTION_REFRESH = "com.schedule.rachelding.widget.SERVICE_REFRESH"
        const val EXTRA_WIDGET_ID = "com.schedule.rachelding.widget.SERVICE_WIDGET_ID"
    }
}

class WaterControlWidgetProvider : ServiceControlWidgetProvider() {
    override val service = UJingWidgetService.WATER
}

class ShowerControlWidgetProvider : ServiceControlWidgetProvider() {
    override val service = UJingWidgetService.SHOWER
}

object UJingWidgetEngine {
    /** 饮水订单最长跟踪时长：超过它还没终态就放弃，不再轮询 */
    private const val WATER_TRACK_MAX_MS = 180_000L
    /** 洗浴 active 但 ttl<=0 时的复查间隔 / 最多次数（之后判定已自动结束） */
    private const val ACTIVE_RECHECK_MS = 10_000L
    private const val MAX_ACTIVE_RECHECKS = 12
    private const val RC_REFRESH_BASE = 6100

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun requestUpdateAll(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { updateAll(app, UJingWidgetService.WATER) }
            runCatching { updateAll(app, UJingWidgetService.SHOWER) }
        }
    }

    private fun providerClass(service: UJingWidgetService) =
        if (service == UJingWidgetService.WATER) WaterControlWidgetProvider::class.java
        else ShowerControlWidgetProvider::class.java

    private fun ids(context: Context, service: UJingWidgetService): IntArray =
        AppWidgetManager.getInstance(context)
            ?.getAppWidgetIds(ComponentName(context, providerClass(service))) ?: IntArray(0)

    suspend fun updateAll(context: Context, service: UJingWidgetService) {
        ids(context, service).forEach { update(context, service, it) }
    }

    /** 用户刚在组件上做过操作：几秒后再拉一次，避免服务端状态翻转慢导致界面停旧值 */
    fun recheckSoon(context: Context, service: UJingWidgetService, id: Int, delayMs: Long = 3_000L) {
        scheduleRefresh(context.applicationContext, service, id, delayMs)
    }

    /** App 内改了洗浴/饮水状态后：先整体刷一遍组件，落地后再排一次短复查 */
    fun refreshAfterAction(context: Context, service: UJingWidgetService, delayMs: Long = 5_000L) {
        val app = context.applicationContext
        scope.launch {
            runCatching { updateAll(app, service) }
            runCatching { ids(app, service).forEach { scheduleRefresh(app, service, it, delayMs) } }
        }
    }

    suspend fun update(context: Context, service: UJingWidgetService, id: Int) {
        val app = context.applicationContext
        val store = UJingWidgetStore(app)
        val binding = store.binding(id)?.takeIf { it.service == service.name }
        val acc = runCatching { UJingStore(app).current() }.getOrNull()
        val loggedIn = acc?.loggedIn == true
        val api = UJingApi()

        val svcName = if (service == UJingWidgetService.WATER) "喝水" else "洗澡"

        var tag = "READY"
        var action = if (service == UJingWidgetService.WATER) "启动饮水" else "开启热水"
        var hint = ""
        var ghost = false
        var live = false
        var dim = false
        var target = binding?.label ?: "尚未绑定设备"

        if (!loggedIn) {
            tag = "UNBOUND"
            action = "打开 U净"
            hint = "先登录 U净"
            dim = true
        } else if (binding == null) {
            tag = "UNBOUND"
            action = "绑定设备"
            hint = "点击选择${svcName}设备"
            dim = true
        } else if (service == UJingWidgetService.WATER) {
            val sid = binding.subjectId.takeIf { it > 0 } ?: acc!!.serviceSubjectId
            val orderId = store.orderId(id)
            val orderAt = store.orderAt(id)
            val now = System.currentTimeMillis()
            var ended = false
            if (orderId.isNotBlank() && now - orderAt in 0 until WATER_TRACK_MAX_MS) {
                // 正在接水：查一次订单详情
                val d = runCatching { api.waterOrderDetail(acc!!.token, orderId) }.getOrNull()?.obj
                val st = d?.optInt("orderStatus", 0) ?: 0
                val ml = (d?.optInt("warmWaterML", 0) ?: 0) + (d?.optInt("hotWaterML", 0) ?: 0)
                if (st == 50 || st == 51 || st == 53) {
                    store.setOrder(id, "", 0L)
                    if (st == 50) {
                        val price = d?.optDouble("payPrice", 0.0) ?: 0.0
                        val fen = fetchBalanceFen(api, acc!!.token, sid)
                        store.setResult(id, UJingWaterResult(ml, price, fen, now))
                    } else {
                        store.setNote(id, if (st == 51) "取水超时" else "取水已取消")
                    }
                    ended = true
                } else {
                    val elapsed = ((now - orderAt) / 1000L).coerceAtLeast(0L)
                    tag = "FLOWING"; live = true; ghost = true
                    hint = buildString {
                        append("正在接水 · 已 ")
                        append(elapsed)
                        append(" 秒")
                        if (ml > 0) {
                            append(" · ")
                            append(mlText(ml))
                        }
                    }
                    scheduleRefresh(app, service, id, 2_000L)
                }
            } else if (orderId.isNotBlank()) {
                // 超时没查到终态：清掉进行中的单子
                store.setOrder(id, "", 0L)
                store.setNote(id, "取水状态未更新，请到 U净 查看")
                ended = true
            }
            if (!live) {
                val r = store.result(id)
                if (r != null && r.ml >= 0) {
                    tag = "READY"
                    hint = buildString {
                        append("上次 ")
                        append(mlText(r.ml))
                        append(" · ￥%.2f".format(r.price))
                        if (r.balanceFen >= 0) append(" · 余额 ￥%.2f".format(r.balanceFen / 100.0))
                    }
                } else if (store.note(id).isNotBlank()) {
                    hint = store.note(id)
                }
            }
        } else {
            // 洗澡：查 U净 用户洗浴状态
            val sid = binding.subjectId.takeIf { it > 0 } ?: acc!!.serviceSubjectId
            val token = acc!!.token
            val res = runCatching { api.showerUserStatus(token, sid) }.getOrNull()
            val usObj = res?.obj
            if (res == null || !res.ok || usObj == null) {
                tag = "UNKNOWN"
                hint = store.note(id).ifBlank { "状态查询失败" }
                ghost = true
            } else {
                val status = usObj.optInt("status", 0)
                val ttl = usObj.optInt("ttl", 0)
                val active = status != 0 && status != 3
                if (active) {
                    if (ttl > 0) {
                        store.setActiveChecks(id, 0)
                        tag = "RUNNING"; live = true; ghost = true
                        action = "关闭热水"
                        hint = "剩余 ${(ttl + 59) / 60} 分钟"
                        scheduleRefresh(app, service, id, ttl * 1000L + 1500L)
                    } else {
                        // 服务端还报 active 但已经没有剩余时长（刚过期 / 状态未翻）：
                        // 必须自己排复查，否则组件会永远停在 RUNNING。
                        val n = store.activeChecks(id) + 1
                        if (n <= MAX_ACTIVE_RECHECKS) {
                            store.setActiveChecks(id, n)
                            tag = "RUNNING"; live = true; ghost = true
                            action = "关闭热水"
                            hint = "已开启 · 正在确认状态"
                            scheduleRefresh(app, service, id, ACTIVE_RECHECK_MS)
                        } else {
                            store.setActiveChecks(id, 0)
                            store.setNote(id, "热水已自动关闭")
                            tag = "READY"
                            hint = store.note(id)
                        }
                    }
                } else {
                    store.setActiveChecks(id, 0)
                    tag = "READY"
                    val note = store.note(id)
                    hint = when {
                        note.startsWith("已激活") -> "热水已结束"
                        note == "已开启" || note.startsWith("剩余") -> "热水已结束"
                        else -> note
                    }
                }
            }
        }

        val colors = WidgetColors(WidgetAppearanceStore.effectiveDark(app))
        val views = RemoteViews(app.packageName, R.layout.widget_service_control).apply {
            setInt(R.id.service_widget_root, "setBackgroundResource", colors.cardBgRes)
            setImageViewResource(
                R.id.service_widget_icon,
                if (colors.dark) {
                    if (service == UJingWidgetService.WATER) R.drawable.ic_widget_water_dk else R.drawable.ic_widget_shower_dk
                } else {
                    if (service == UJingWidgetService.WATER) R.drawable.ic_widget_water_lt else R.drawable.ic_widget_shower_lt
                },
            )
            setImageViewResource(
                R.id.service_widget_settings,
                if (colors.dark) R.drawable.ic_widget_settings_dk else R.drawable.ic_widget_settings_lt,
            )
            setImageViewResource(
                R.id.service_widget_state_dot,
                if (live) R.drawable.w_dot_live else colors.dotIdleRes,
            )
            setTextViewText(R.id.service_widget_status_tag, tag)
            setTextColor(R.id.service_widget_status_tag, colors.text3)
            setTextViewText(R.id.service_widget_target, target)
            setTextColor(R.id.service_widget_target, if (dim) colors.text3 else colors.text)
            setTextViewText(R.id.service_widget_status, hint)
            setViewVisibility(R.id.service_widget_status, if (hint.isBlank()) View.GONE else View.VISIBLE)
            setTextColor(R.id.service_widget_status, colors.text2)
            setInt(
                R.id.service_widget_action,
                "setBackgroundResource",
                if (ghost) colors.btnGhostRes else colors.btnSolidRes,
            )
            setTextColor(R.id.service_widget_action, if (ghost) colors.text else colors.btnFg)
            setTextViewText(R.id.service_widget_action, action)
            setContentDescription(R.id.service_widget_target, target)

            val needsBind = !loggedIn || binding == null
            setOnClickPendingIntent(
                R.id.service_widget_action,
                if (needsBind) bindIntent(app, service, id) else runIntent(app, service, id),
            )
            // 齿轮：始终进绑定页（换设备）；组件本体：已绑定 → 打开 App 对应页面，未绑定才进绑定页
            setOnClickPendingIntent(R.id.service_widget_settings, bindIntent(app, service, id))
            setOnClickPendingIntent(
                R.id.service_widget_target,
                if (needsBind) bindIntent(app, service, id) else openUJingIntent(app, service),
            )
        }
        runCatching { AppWidgetManager.getInstance(app)?.updateAppWidget(id, views) }
    }

    /** 组件按钮动作：饮水下单 / 洗浴开停。 */
    suspend fun runAction(context: Context, service: UJingWidgetService, id: Int) {
        val app = context.applicationContext
        val store = UJingWidgetStore(app)
        val binding = store.binding(id)?.takeIf { it.service == service.name } ?: return
        val acc = runCatching { UJingStore(app).current() }.getOrNull() ?: return
        if (!acc.loggedIn) return
        val api = UJingApi()
        val token = acc.token

        if (service == UJingWidgetService.WATER) {
            // 正在接水时再点一下不重复下单
            if (store.orderId(id).isNotBlank()) return
            runCatching {
                val chg = api.waterChangeSubject(token, binding.deviceId, "7")
                if (!chg.ok) throw IllegalStateException(chg.message.ifBlank { "设备校验失败（${chg.code}）" })
                val sid = chg.obj?.optString("newServiceSubjectId").orEmpty()
                    .ifBlank { acc.serviceSubjectId.toString() }
                val order = api.waterCreateOrder(token, binding.deviceId, "7", sid)
                if (!order.ok) throw IllegalStateException(order.message.ifBlank { "下单失败（${order.code}）" })
                val oid = order.obj?.optString("orderId").orEmpty()
                if (oid.isBlank()) throw IllegalStateException("服务未返回订单号")
                store.setOrder(id, oid, System.currentTimeMillis())
                store.setNote(id, "已启动 · 请接水")
                scheduleRefresh(app, service, id, 1_200L)
            }.onFailure { e ->
                store.setNote(id, e.message?.take(40) ?: "启动失败")
            }
            return
        }

        // 洗澡：活跃则取消，不活跃则按默认时长激活
        val sid = binding.subjectId.takeIf { it > 0 } ?: acc.serviceSubjectId
        store.setActiveChecks(id, 0)
        runCatching {
            val us = api.showerUserStatus(token, sid)
            val obj = us.obj
            val status = obj?.optInt("status", 0) ?: 0
            val active = obj != null && us.ok && status != 0 && status != 3
            val code8 = api.showerCodeGet(token, sid).obj?.optString("code").orEmpty()
            if (code8.isBlank()) throw IllegalStateException("先在 U净 里设置用水码")

            if (active) {
                val r = api.showerCancel(token, sid.toString(), binding.deviceId, code8)
                if (!r.ok) throw IllegalStateException(r.message.ifBlank { "取消失败（${r.code}）" })
                store.setNote(id, "已关闭热水")
            } else {
                val hours = obj?.optInt("codeDefaultHours", 2)?.let { if (it in 1..6) it else 2 } ?: 2
                val r = api.showerActivate(token, sid.toString(), binding.deviceId, code8, hours)
                if (!r.ok && r.code != 2030223) {
                    throw IllegalStateException(r.message.ifBlank { "激活失败（${r.code}）" })
                }
                store.setNote(id, if (r.code == 2030223) "该用水码已处于激活状态" else "已激活 $hours 小时")
            }
        }.onFailure { e ->
            store.setNote(id, e.message?.take(40) ?: "操作失败")
        }
    }

    private fun mlText(ml: Int): String =
        if (ml >= 1000) "%.2f L".format(ml / 1000.0) else "$ml ml"

    /** 余额（分）；拿不到返回 -1 */
    private suspend fun fetchBalanceFen(api: UJingApi, token: String, subjectId: Int): Long {
        val r = runCatching { api.balance(token, subjectId) }.getOrNull() ?: return -1L
        val o = r.obj ?: return -1L
        return when {
            o.has("rechargeBalance") || o.has("giftBalance") ->
                o.optLong("rechargeBalance", 0L) + o.optLong("giftBalance", 0L)
            o.has("channelBalance") -> o.optLong("channelBalance", -1L)
            o.has("balance") -> o.optLong("balance", -1L)
            o.has("availableBalance") -> o.optLong("availableBalance", -1L)
            o.has("totalBalance") -> o.optLong("totalBalance", -1L)
            else -> -1L
        }
    }

    private fun runIntent(context: Context, service: UJingWidgetService, id: Int): PendingIntent {
        val intent = Intent(context, providerClass(service)).apply {
            action = ServiceControlWidgetProvider.ACTION_RUN
            putExtra(ServiceControlWidgetProvider.EXTRA_WIDGET_ID, id)
        }
        return PendingIntent.getBroadcast(
            context, 5200 + id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun bindIntent(context: Context, service: UJingWidgetService, id: Int): PendingIntent {
        val intent = Intent(context, UJingWidgetBindActivity::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            putExtra(UJingWidgetBindActivity.EXTRA_SERVICE, service.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context, 5300 + id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 已绑定后点组件 → 打开 App 的 U净 对应页面 */
    private fun openUJingIntent(context: Context, service: UJingWidgetService): PendingIntent =
        WidgetClicks.openUJing(context, if (service == UJingWidgetService.SHOWER) "shower" else "water")

    private fun scheduleRefresh(context: Context, service: UJingWidgetService, id: Int, delayMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, providerClass(service)).apply {
            action = ServiceControlWidgetProvider.ACTION_REFRESH
            putExtra(ServiceControlWidgetProvider.EXTRA_WIDGET_ID, id)
        }
        val pi = PendingIntent.getBroadcast(
            context, RC_REFRESH_BASE + id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pi)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC, System.currentTimeMillis() + delayMs, pi)
        }
    }
}
