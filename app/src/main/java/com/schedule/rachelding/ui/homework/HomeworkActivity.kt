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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * 页面内部两级：列表 ↔ 作答。
 *   ★ 列表**常驻**在组合树里，作答页是盖在它上面的一层不透明遮罩 ——
 *     这样返回时列表的滚动位置、筛选条件原样保留，不会「跳回首页」。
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

                }

                // 列表滚动位置由 Activity 持有，叠放结构下本来也不会丢，双保险
                val homeworkListState = rememberLazyListState()

                val detail = state.detail
                BackHandler(enabled = detail != null || state.detailLoading) {
                    vm.closeDetail()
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
                    )

                    // ② 盖在上面的层级：加载骨架 或 作答页
                    val overlay = when {
                        detail == null && state.detailLoading -> true
                        detail != null -> true
                        else -> false
                    }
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
                                    submitting = state.submitting,
                                    message = state.message,
                                    messageIsError = state.messageIsError,
                                    onBack = { vm.closeDetail() },
                                    onSaveDraft = vm::saveDraft,
                                    onSubmit = vm::submitNow,
                                    onConsumeMessage = vm::consumeMessage,
                                    onUploadImage = vm::uploadImage,
                                    // 附件多半要登录态，交给内置 WebView（它自己带 cookie）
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

                // 验证码改成弹窗：不占整页，错误直接显示在按钮下面（不用 Toast）
                if (state.captcha != null && !state.captchaDismissed) {
                    var captchaInput by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf("")
                    }
                    androidx.compose.ui.window.Dialog(
                        onDismissRequest = { vm.dismissCaptcha() },
                    ) {
                        androidx.compose.material3.Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            color = Color.White,
                        ) {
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
