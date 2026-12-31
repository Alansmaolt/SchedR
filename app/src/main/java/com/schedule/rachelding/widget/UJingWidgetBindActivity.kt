package com.schedule.rachelding.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.schedule.rachelding.R
import com.schedule.rachelding.data.ujing.UJingApi
import com.schedule.rachelding.data.ujing.UJingStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 喝水 / 洗澡组件绑定页：给这个组件实例选一台设备，保存后立刻刷新各组件。 */
class UJingWidgetBindActivity : ComponentActivity() {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val service = runCatching { UJingWidgetService.valueOf(intent.getStringExtra(EXTRA_SERVICE).orEmpty()) }
            .getOrNull() ?: run { finish(); return }

        val root = ScrollView(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@UJingWidgetBindActivity, R.color.window_background))
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(32))
        }
        root.addView(content)
        setContentView(root)

        val svcName = if (service == UJingWidgetService.WATER) "喝水" else "洗澡"
        content.addView(TextView(this).apply {
            text = "绑定${svcName}组件"
            textSize = 22f
            setTextColor(textColor())
            setPadding(0, 0, 0, dp(6))
        })
        content.addView(TextView(this).apply {
            text = "选择这个桌面组件使用的设备"
            textSize = 14f
            setTextColor(midColor())
            setPadding(0, 0, 0, dp(14))
        })

        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish(); return
        }

        lifecycleScope.launch {
            val store = UJingStore(this@UJingWidgetBindActivity)
            val acc = runCatching { store.current() }.getOrNull()
            if (acc == null || !acc.loggedIn) {
                needLogin(svcName)
                return@launch
            }
            if (service == UJingWidgetService.WATER) {
                val slots = UJingLocalDevices.waterSlots(this@UJingWidgetBindActivity)
                if (slots.isEmpty()) {
                    needLogin(svcName, "还没有绑定饮水机：先到 U净 页面扫码绑定")
                    return@launch
                }
                slots.forEach { s ->
                    option("${s.label}\n${s.cd}") {
                        UJingWidgetStore(this@UJingWidgetBindActivity)
                            .save(widgetId, UJingWidgetBinding(service.name, s.cd, s.label, acc.serviceSubjectId))
                        refreshAndFinish(widgetId, service)
                    }
                }
            } else {
                val places = loadShowerPlaces(acc.token, acc.serviceSubjectId)
                if (places.isEmpty()) {
                    needLogin(svcName, "没有拿到浴室列表：先到 U净 页面确认洗浴服务可用")
                    return@launch
                }
                places.forEach { p ->
                    option("${p.second}\n${p.first}") {
                        UJingWidgetStore(this@UJingWidgetBindActivity)
                            .save(widgetId, UJingWidgetBinding(service.name, p.first, p.second, p.third))
                        refreshAndFinish(widgetId, service)
                    }
                }
            }
        }
    }

    private fun needLogin(svcName: String, msg: String = "请先登录 U净（并确认账号可用）") {
        content.addView(TextView(this).apply {
            text = msg
            textSize = 15f
            setTextColor(midColor())
            setPadding(0, 0, 0, dp(14))
        })
        option("打开 SchedR") {
            runCatching { WidgetClicks.openApp(this@UJingWidgetBindActivity).send() }
            finish()
        }
    }

    private fun option(text: String, onClick: () -> Unit) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(textColor())
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(ContextCompat.getColor(this@UJingWidgetBindActivity, R.color.w_card))
            }
            setOnClickListener { onClick() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(10)
        content.addView(tv, lp)
    }

    /** 浴室列表：[storeId, name, subjectId] */
    private suspend fun loadShowerPlaces(token: String, fallbackSubject: Int): List<Triple<String, String, Int>> {
        val local = UJingLocalDevices.showerSubject(this)
        val candidates = listOf(local, fallbackSubject, UJingApi.DEFAULT_SUBJECT_ID).filter { it > 0 }.distinct()
        return withContext(Dispatchers.IO) {
            val api = UJingApi()
            var result = emptyList<Triple<String, String, Int>>()
            for (sid in candidates) {
                val r = runCatching { api.showerStores(token, sid) }.getOrNull() ?: continue
                val obj = r.obj ?: continue
                val arr = listOf("stores", "storeList", "list", "data")
                    .mapNotNull { k -> obj.optJSONArray(k) }
                    .firstOrNull { it.length() > 0 } ?: continue
                val out = ArrayList<Triple<String, String, Int>>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { o.optString("storeId") }
                    if (id.isBlank()) continue
                    val name = o.optString("name").ifBlank { o.optString("storeName") }.ifBlank { "浴室" }
                    out += Triple(id, name, sid)
                }
                if (out.isNotEmpty()) {
                    result = out
                    break
                }
            }
            result
        }
    }

    private fun refreshAndFinish(widgetId: Int, service: UJingWidgetService) {
        val app = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { UJingWidgetEngine.update(app, service, widgetId) }
        }
        finish()
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics,
    ).toInt()

    private fun textColor(): Int = ContextCompat.getColor(this, R.color.w_text)

    private fun midColor(): Int = ContextCompat.getColor(this, R.color.w_text2)

    companion object {
        const val EXTRA_SERVICE = "ujing_widget_service"
    }
}
