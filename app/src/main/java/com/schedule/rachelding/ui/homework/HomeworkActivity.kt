package com.schedule.rachelding.ui.homework

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.schedule.rachelding.ui.theme.TimetableTheme

/**
 * 作业页的原生承载。
 *
 * 用 Activity 而不是塞进 MainScaffold 的页面栈，理由：
 *   · 入口有三处（顶部卡长按、常用应用、通知卡长按），Activity 一处打开、处处可用；
 *   · 不碰主框架的 tab 状态机，出问题的影响面小。
 *
 * 页面内部只有两级：列表 ↔ 作答，用 BackHandler 接管返回，不新增 Activity。
 */
class HomeworkActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val focusKey = intent?.getStringExtra(EXTRA_FOCUS_KEY).orEmpty().ifBlank { null }
        val autoOpen = intent?.getBooleanExtra(EXTRA_AUTO_OPEN, false) == true

        setContent {
            TimetableTheme {
                val vm: HomeworkViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    vm.enter(focusKey, autoOpen)
                }

                // 列表滚动位置在 Activity 层持有：详情返回时保持原位
                val homeworkListState =
                    androidx.compose.foundation.lazy.rememberLazyListState()

                val detail = state.detail
                BackHandler(enabled = detail != null) { vm.closeDetail() }

                if (detail == null && state.detailLoading) {
                    // 打开作答页的加载态：骨架屏（带 shimmer）
                    HomeworkDetailSkeleton(onBack = { vm.closeDetail() })
                } else if (detail != null) {
                    HomeworkDetailScreen(
                        detail = detail,
                        submitting = state.submitting,
                        message = state.message,
                        messageIsError = state.messageIsError,
                        onBack = { vm.closeDetail() },
                        onSaveDraft = vm::saveDraft,
                        onSubmit = vm::submitNow,
                        onConsumeMessage = vm::consumeMessage,
                        onUploadImage = vm::uploadImage,
                        // 附件多半要登录态，交给内置 WebView（它自己带 cookie），
                        // 系统浏览器打开只会看到「请先登录」。
                        onOpenAttachment = { url ->
                            com.schedule.rachelding.ui.xuexitong.XuexitongWebActivity
                                .start(this, url)
                        },
                        attachmentEvent = state.attachmentEvent,
                        onConsumeAttachment = vm::consumeAttachment,
                        onRedo = vm::redo,
                        onUploadFile = vm::uploadFile,
                        imageLoader = { url -> vm.loadImage(url) },
                    )
                } else {
                    HomeworkScreen(
                        state = state,
                        onBack = { finish() },
                        onRefresh = { vm.refresh(force = true) },
                        onOpenItem = vm::openDetail,
                        onConsumeFocus = vm::consumeFocus,
                        listState = homeworkListState,
                        onClearCooling = vm::clearCoolingAndRefresh,
                        onLoadCaptcha = vm::loadCaptcha,
                        onSubmitCaptcha = vm::submitCaptcha,
                        onDismissCaptcha = vm::dismissCaptcha,
                        onDismissBanner = vm::dismissBanner,
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_FOCUS_KEY = "com.schedule.rachelding.EXTRA_HW_KEY"
        const val EXTRA_AUTO_OPEN = "com.schedule.rachelding.EXTRA_HW_AUTO_OPEN"

        /**
         * @param focusKey 要定位的作业 key（workId 或 taskrefId）；不传就停在顶部
         */
        fun start(context: Context, focusKey: String? = null, autoOpen: Boolean = false) {
            val i = Intent(context, HomeworkActivity::class.java).apply {
                if (!focusKey.isNullOrBlank()) putExtra(EXTRA_FOCUS_KEY, focusKey)
                if (autoOpen) putExtra(EXTRA_AUTO_OPEN, true)
                if (context !is ComponentActivity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            runCatching { context.startActivity(i) }
        }
    }
}
