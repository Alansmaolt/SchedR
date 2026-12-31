package com.schedule.rachelding.ui.homework

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.schedule.rachelding.data.xuexitong.homework.HomeworkDetail
import com.schedule.rachelding.ui.common.SyncSystemBarIcons
import com.schedule.rachelding.ui.theme.TimetableTheme
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsShadow
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.orInstant

/**
 * 作业页的原生承载。
 *
 * 页面内部两级：列表 ↔ 作答。
 *   · 列表**常驻**在组合树里，作答页/骨架以滑动+缩放转场盖在上面 —— 返回不跳位；
 *   · 验证码是独立弹窗，支持暗色模式与系统栏图标联动。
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
                // 学习通账户（与主界面共用同一个 Activity/进程级仓库）：作业页未登录时给出登录入口
                val xm: com.schedule.rachelding.ui.xuexitong.XuexitongViewModel = viewModel()
                val xs by xm.state.collectAsStateWithLifecycle()
                var showXuexitongLogin by remember { mutableStateOf(false) }
                LaunchedEffect(xs.loggedIn, xs.sessionExpired) {
                    if (showXuexitongLogin && xs.loggedIn && !xs.sessionExpired) {
                        showXuexitongLogin = false
                        vm.refresh(force = true)
                    }
                }

                LaunchedEffect(Unit) { vm.enter(focusKey, autoOpen) }

                val homeworkListState = rememberLazyListState()
                val detail = state.detail
                // 缓存最后一份已加载的详情，退出动画期间不会闪回骨架屏
                var lastDetail by remember { mutableStateOf<HomeworkDetail?>(null) }
                if (detail != null) {
                    lastDetail = detail
                } else if (state.detailLoading) {
                    lastDetail = null
                }

                // 从通知中心「长按直达」进来时栈里只有作答页：
                // 返回（按键 / 侧滑）直接退出回通知中心，不再落回作业列表
                BackHandler(enabled = detail != null || state.detailLoading) {
                    vm.closeDetail(); if (autoOpen) finish() else Unit
                }

                Box(Modifier.fillMaxSize().background(appBackground())) {
                    // ① 列表常驻
                    HomeworkScreen(
                        state = state,
                        onBack = { finish() },
                        onRefresh = { vm.refresh(force = true) },
                        onOpenItem = vm::openDetail,
                        onConsumeFocus = vm::consumeFocus,
                        onCancelRefresh = vm::cancelRefresh,
                        onRetryMissing = { vm.refresh(force = true, retryMissing = true) },
                        listState = homeworkListState,
                        onClearCooling = vm::clearCoolingAndRefresh,
                        onLoadCaptcha = vm::loadCaptcha,
                        onSubmitCaptcha = vm::submitCaptcha,
                        onDismissCaptcha = vm::dismissCaptcha,
                        onDismissBanner = vm::dismissBanner,
                        onConsumeToast = vm::consumeToast,
                        needsLogin = !xs.loggedIn || xs.sessionExpired,
                        onLogin = { showXuexitongLogin = true },
                    )

                    // ② 作答页 / 骨架屏覆盖层（平滑滑动 + 缩放转场）
                    val overlayVisible = detail != null || state.detailLoading
                    AnimatedVisibility(
                        visible = overlayVisible,
                        enter = slideInHorizontally(
                            animationSpec = CdsMotion.formSlide<androidx.compose.ui.unit.IntOffset>().orInstant(),
                            initialOffsetX = { (it * 0.16f).toInt() },
                        ) + scaleIn(
                            animationSpec = CdsMotion.formSlide<Float>().orInstant(),
                            initialScale = 0.97f,
                        ) + fadeIn(CdsMotion.base<Float>().orInstant()),
                        exit = slideOutHorizontally(
                            animationSpec = CdsMotion.snap<androidx.compose.ui.unit.IntOffset>().orInstant(),
                            targetOffsetX = { (it * 0.14f).toInt() },
                        ) + scaleOut(
                            animationSpec = CdsMotion.snap<Float>().orInstant(),
                            targetScale = 0.98f,
                        ) + fadeOut(CdsMotion.snap<Float>().orInstant()),
                    ) {
                        val activeDetail = detail ?: if (!state.detailLoading) lastDetail else null
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(appBackground())
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { },
                        ) {
                            Crossfade(
                                targetState = activeDetail,
                                animationSpec = CdsMotion.base<Float>().orInstant(),
                                label = "hw-detail-crossfade",
                            ) { shown ->
                                if (shown == null) {
                                    HomeworkDetailSkeleton(onBack = {
                                        vm.closeDetail(); if (autoOpen) finish() else Unit
                                    })
                                } else {
                                    val thumbnails = remember(shown) { HomeworkThumbnails() }
                                    androidx.compose.runtime.CompositionLocalProvider(LocalHomeworkThumbnails provides thumbnails) {
                                    HomeworkDetailScreen(
                                        detail = shown,
                                        leftText = state.detailLeftText,
                                        submitting = state.submitting,
                                        uploading = state.uploading > 0,
                                        confirmedAnswers = state.confirmedAnswers,
                                        localAnswers = state.localAnswers.takeIf { state.detail === shown },
                                        awaitingCheck = state.awaitingCheck,
                                        verifiedSubmission = state.verifiedSubmission,
                                        localSaveFailed = state.localSaveFailed,
                                        onEdit = { answers -> vm.edited(shown, answers) },
                                        onRecheck = { if (vm.state.value.detail === shown) vm.recheck() },
                                        message = state.message,
                                        messageIsError = state.messageIsError,
                                        onBack = { vm.closeDetail(); if (autoOpen) finish() else Unit },
                                        onSaveDraft = { if (vm.state.value.detail === shown) vm.saveDraft(it) },
                                        onSubmit = { if (vm.state.value.detail === shown) vm.submitNow(it) },
                                        onConsumeMessage = vm::consumeMessage,
                                        onUploadImage = { id, data, name, mime -> if (vm.state.value.detail === shown) vm.uploadImage(id, data, name, mime) },
                                        onOpenAttachment = { url ->
                                            com.schedule.rachelding.ui.xuexitong.XuexitongWebActivity
                                                .start(this@HomeworkActivity, url)
                                        },
                                        attachmentEvent = state.attachmentEvent?.takeIf { state.detail === shown },
                                        onConsumeAttachment = vm::consumeAttachment,
                                        onRedo = vm::redo,
                                        onUploadFile = { id, data, name, mime -> if (vm.state.value.detail === shown) vm.uploadFile(id, data, name, mime) },
                                        imageLoader = { url -> vm.loadImage(url) },
                                    )
                                    }
                                }
                            }
                        }
                    }
                }

                // ②-b 详情打开失败：给一个看得见的出口，别静默退回列表
                val detailError = state.detailError
                if (detailError != null) {
                    val closed = state.detailErrorClosed
                    Dialog(onDismissRequest = { vm.dismissDetailError() }) {
                        SyncSystemBarIcons()
                        val errShape = CdsRadius.shapeXxl
                        Surface(
                            shape = errShape,
                            color = HwColor.card,
                            modifier = Modifier
                                .then(CdsShadow.popover(errShape))
                                .border(0.5.dp, HwColor.hairline, errShape),
                        ) {
                            androidx.compose.foundation.layout.Column(
                                modifier = Modifier.padding(CdsSpace.xl),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement
                                    .spacedBy(CdsSpace.md),
                            ) {
                                // 状态图标：已截止用「日历禁用」，其他错误用警告
                                Surface(
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    color = if (closed) HwColor.fillSubtle else HwColor.warningSoft,
                                ) {
                                    androidx.compose.material3.Icon(
                                        imageVector = if (closed) {
                                            com.schedule.rachelding.ui.theme.cds.CdsIcons.EventBusy
                                        } else {
                                            com.schedule.rachelding.ui.theme.cds.CdsIcons.Warning
                                        },
                                        contentDescription = null,
                                        tint = if (closed) HwColor.muted else HwColor.warning,
                                        modifier = Modifier.padding(CdsSpace.sm),
                                    )
                                }
                                androidx.compose.material3.Text(
                                    if (closed) "这份作业已截止" else "打不开这份作业",
                                    color = HwColor.ink,
                                    fontSize = com.schedule.rachelding.ui.theme.cds.CdsType.titleLg,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                )
                                androidx.compose.material3.Text(
                                    detailError,
                                    color = HwColor.sub,
                                    fontSize = com.schedule.rachelding.ui.theme.cds.CdsType.bodySm,
                                )
                                androidx.compose.foundation.layout.Row(
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement
                                        .spacedBy(CdsSpace.sm),
                                ) {
                                    if (!closed) {
                                        // 重试只对「可能还能好」的错误有意义；已截止的再点一次还是 403
                                        androidx.compose.material3.FilledTonalButton(
                                            onClick = { vm.retryDetail() },
                                            shape = CdsRadius.shapePill,
                                            colors = androidx.compose.material3.ButtonDefaults
                                                .filledTonalButtonColors(
                                                    containerColor = HwColor.brandSoft,
                                                    contentColor = HwColor.brandOnSoft,
                                                ),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            androidx.compose.material3.Text("重试")
                                        }
                                    }
                                    androidx.compose.material3.Button(
                                        onClick = { vm.dismissDetailError() },
                                        shape = CdsRadius.shapePill,
                                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                            containerColor = HwColor.brandFill,
                                            contentColor = com.schedule.rachelding.ui.theme.AccentOnColor,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        androidx.compose.material3.Text("知道了")
                                    }
                                }
                            }
                        }
                    }
                }

                // ③ 验证码弹窗（自适应暗色模式与系统栏图标）
                if (state.captcha != null && !state.captchaDismissed) {
                    var captchaInput by remember { mutableStateOf("") }
                    Dialog(onDismissRequest = { vm.dismissCaptcha() }) {
                        SyncSystemBarIcons()
                        val dialogShape = CdsRadius.shapeXxl
                        Surface(
                            shape = dialogShape,
                            color = HwColor.card,
                            modifier = Modifier
                                .then(CdsShadow.popover(dialogShape))
                                .border(0.5.dp, HwColor.hairline, dialogShape),
                        ) {
                            Box(Modifier.padding(CdsSpace.lg)) {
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

                // ④ 学习通登录弹窗：「还没有登录学习通」错误卡点「登录学习通」进来
                if (showXuexitongLogin) {
                    Dialog(onDismissRequest = { if (!xs.busy) showXuexitongLogin = false }) {
                        SyncSystemBarIcons()
                        val loginShape = CdsRadius.shapeXxl
                        Surface(
                            shape = loginShape,
                            color = HwColor.card,
                            modifier = Modifier
                                .then(CdsShadow.popover(loginShape))
                                .border(0.5.dp, HwColor.hairline, loginShape),
                        ) {
                            androidx.compose.foundation.layout.Column(
                                Modifier.padding(CdsSpace.lg),
                            ) {
                                androidx.compose.foundation.layout.Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                ) {
                                    androidx.compose.material3.Text(
                                        "登录学习通",
                                        color = HwColor.ink,
                                        fontSize = com.schedule.rachelding.ui.theme.cds.CdsType.titleLg,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    androidx.compose.material3.IconButton(
                                        onClick = { if (!xs.busy) showXuexitongLogin = false },
                                    ) {
                                        androidx.compose.material3.Icon(
                                            com.schedule.rachelding.ui.theme.cds.CdsIcons.Close,
                                            contentDescription = "关闭",
                                            tint = HwColor.sub,
                                        )
                                    }
                                }
                                com.schedule.rachelding.ui.xuexitong.XuexitongLogin(
                                    state = xs,
                                    model = xm,
                                    showHeading = false,
                                    submitLabel = "登录学习通",
                                )
                                xs.message?.let { msg ->
                                    androidx.compose.material3.Text(
                                        msg,
                                        color = if (xs.error) HwColor.danger else HwColor.sub,
                                        fontSize = com.schedule.rachelding.ui.theme.cds.CdsType.bodySm,
                                        modifier = Modifier.padding(top = CdsSpace.sm),
                                    )
                                }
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
