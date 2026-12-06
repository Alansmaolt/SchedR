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

                // 打开作业失败时给一条 Toast：否则覆盖层一闪而过，
                // 列表顶部的提示在视野外，用户只看到「点了没反应」。
                val toastCtx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.LaunchedEffect(state.message, state.messageIsError) {
                    val msg = state.message
                    if (state.messageIsError && !msg.isNullOrBlank()) {
                        android.widget.Toast.makeText(
                            toastCtx, msg, android.widget.Toast.LENGTH_LONG,
                        ).show()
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
                    val needCaptcha = state.captcha != null && !state.captchaDismissed
                    val overlay = when {
                        needCaptcha -> true
                        detail == null && state.detailLoading -> true
                        detail != null -> true
                        else -> false
                    }
                    var captchaInput by androidx.compose.runtime.remember {
                        androidx.compose.runtime.mutableStateOf("")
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
                            if (needCaptcha) {
                                // 需要过验证码：原地显示，不用退回列表找
                                androidx.compose.foundation.layout.Column(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(androidx.compose.foundation.layout.PaddingValues(16.dp)),
                                ) {
                                    androidx.compose.material3.Text(
                                        "超星要求输入验证码",
                                        color = androidx.compose.ui.graphics.Color(0xFF1A1D24),
                                        fontSize = 16.sp,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 12.dp),
                                    )
                                    CaptchaBlock(
                                        image = state.captchaImage,
                                        busy = state.captchaBusy,
                                        code = captchaInput,
                                        onCodeChange = { captchaInput = it },
                                        onReload = vm::loadCaptcha,
                                        onSubmit = { vm.submitCaptcha(captchaInput) },
                                        onDismiss = vm::dismissCaptcha,
                                    )
                                    androidx.compose.material3.Text(
                                        "过掉这一次，重新点作业就能进了",
                                        color = androidx.compose.ui.graphics.Color(0xFF868F9E),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(top = 12.dp),
                                    )
                                }
                            } else if (detail == null) {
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
