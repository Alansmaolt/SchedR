package com.schedule.rachelding.ui.homework

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.schedule.rachelding.ui.theme.TimetableTheme

/**
 * 作业页的原生承载。
 *
 * 页面内部两级：列表 ↔ 作答。
 *   · 列表**常驻**在组合树里，作答页/骨架是盖在上面的不透明层 —— 返回不跳位；
 *   · 验证码是独立弹窗，不占整页，错误直接显示在按钮下面。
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

                LaunchedEffect(Unit) { vm.enter(focusKey, autoOpen) }

                val homeworkListState = rememberLazyListState()
                val detail = state.detail
                // 从通知中心「长按直达」进来时栈里只有作答页：
                // 返回（按键 / 侧滑）应该退出回通知中心，而不是落回作业列表
                BackHandler(enabled = detail != null || state.detailLoading) {
                    if (autoOpen) finish() else vm.closeDetail()
                }

                Box(Modifier.fillMaxSize()) {
                    // ① 列表常驻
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
                        onConsumeToast = vm::consumeToast,
                    )

                    // ② 盖在上面的层级：加载骨架 或 作答页
                    val overlay = detail != null || (detail == null && state.detailLoading)
                    if (overlay) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF7F8FA))
                                // 吞掉点击，避免触摸穿透到下面的列表
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { },
                        ) {
                            if (detail == null) {
                                HomeworkDetailSkeleton(onBack = { vm.closeDetail() })
                            } else {
                                HomeworkDetailScreen(
                                    detail = detail,
                                    leftText = state.detailLeftText,
                                    submitting = state.submitting,
                                    message = state.message,
                                    messageIsError = state.messageIsError,
                                    onBack = { if (autoOpen) finish() else vm.closeDetail() },
                                    onSaveDraft = vm::saveDraft,
                                    onSubmit = vm::submitNow,
                                    onConsumeMessage = vm::consumeMessage,
                                    onUploadImage = vm::uploadImage,
                                    // 附件多半要登录态，交给内置 WebView
                                    onOpenAttachment = { url ->
                                        // 在 Box 作用域里 this 是 BoxScope，要显式指向 Activity
                                        com.schedule.rachelding.ui.xuexitong.XuexitongWebActivity
                                            .start(this@HomeworkActivity, url)
                                    },
                                    attachmentEvent = state.attachmentEvent,
                                    onConsumeAttachment = vm::consumeAttachment,
                                    onRedo = vm::redo,
                                    onUploadFile = vm::uploadFile,
                                    imageLoader = { url -> vm.loadImage(url) },
                                )
                            }
                        }
                    }
                }

                // ③ 验证码弹窗
                if (state.captcha != null && !state.captchaDismissed) {
                    var captchaInput by remember { mutableStateOf("") }
                    Dialog(onDismissRequest = { vm.dismissCaptcha() }) {
                        Surface(shape = RoundedCornerShape(16.dp), color = Color.White) {
                            Box(Modifier.padding(16.dp)) {
                                CaptchaBlock(
                                    image = state.captchaImage,
                                    busy = state.captchaBusy,
                                    code = captchaInput,
                                    onCodeChange = { captchaInput = it },
                                    onReload = vm::loadCaptcha,
                                    onSubmit = { vm.submitCaptcha(captchaInput) },
                                    onDismiss = vm::dismissCaptcha,
                                    hint = state.message.orEmpty(),
                                    hintIsError = state.messageIsError,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_FOCUS_KEY = "com.schedule.rachelding.EXTRA_HW_KEY"
        const val EXTRA_AUTO_OPEN = "com.schedule.rachelding.EXTRA_HW_AUTO_OPEN"

        /**
         * @param focusKey 要定位的作业 key（workId 或 taskrefId）；不传就停在顶部
         * @param autoOpen 定位到之后直接打开它的作答页（通知卡长按用）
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
