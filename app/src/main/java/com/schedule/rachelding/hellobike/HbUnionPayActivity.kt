package com.schedule.rachelding.hellobike

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.lifecycle.lifecycleScope
import com.unionpay.UPPayAssistEx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 银联云闪付 SDK 的跳板 Activity（哈啰 1201 渠道）。
 *
 * 服务端在 `com.alphapay.paymentOrder.pay` 里返回 `credential.params`（交易流水号 tn），
 * 这里调 `UPPayAssistEx.startPay(context, null, null, tn, "00")` 拉起云闪付/银行 App。
 * SDK 用固定 requestCode=10 的旧式 startActivityForResult 回调，结果放在
 * `data.getStringExtra("pay_result")`：success / cancel / fail。
 * 结果通过 [EXTRA_RESULT] 返回给调用方，最终是否成功仍以服务端查单为准。
 */
class HbUnionPayActivity : ComponentActivity() {

    private var sdkStarted = false
    private var settled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this) { complete("cancel") }
        if (savedInstanceState != null) {
            // Activity 重建后 SDK 的内部回调接不回来了：直接返回空，让上层去查单
            val wasStarted = savedInstanceState.getBoolean(KEY_STARTED)
            complete(if (wasStarted) "" else "launch_failed")
            return
        }
        val tn = intent.getStringExtra(EXTRA_TN)
        if (tn.isNullOrBlank()) {
            complete("launch_failed")
            return
        }
        val rc = try {
            UPPayAssistEx.startPay(this, null, null, tn, "00")
        } catch (_: Throwable) {
            -1
        } catch (_: LinkageError) {
            -1
        }
        if (rc != 0) {
            complete("launch_failed")
            return
        }
        // startPay 返回 0 不代表真的打开了收银台（可能只是 toast「未安装云闪付」）；
        // 8 秒内没有真正拉起任何 Activity 就按失败收口，避免调用方一直等。
        lifecycleScope.launch {
            delay(8_000)
            if (!sdkStarted && !settled) complete("launch_failed")
        }
    }

    @Deprecated("UPPayAssistEx 走旧的 startActivityForResult")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        if (isFinishing || isDestroyed) return
        super.startActivityForResult(intent, requestCode, options)
        if (requestCode == SDK_REQUEST_CODE) sdkStarted = true
    }

    @Deprecated("UPPayWapActivity 的支付结果走旧回调")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SDK_REQUEST_CODE) {
            complete(data?.getStringExtra("pay_result") ?: "")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_STARTED, sdkStarted)
        super.onSaveInstanceState(outState)
    }

    private fun complete(status: String?) {
        if (settled || isFinishing) return
        settled = true
        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, status ?: ""))
        finish()
    }

    companion object {
        const val EXTRA_TN = "hellobike.unionpay.tn"
        const val EXTRA_RESULT = "hellobike.unionpay.result"
        private const val SDK_REQUEST_CODE = 10
        private const val KEY_STARTED = "sdk_started"
    }
}
