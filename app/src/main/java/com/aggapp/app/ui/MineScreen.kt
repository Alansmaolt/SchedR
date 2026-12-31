package com.aggapp.app.ui

import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aggapp.app.di.AppGraph
import com.aggapp.core.model.Platform
import com.aggapp.core.model.PlatformLoginState
import com.aggapp.platform.api.AppLog
import com.schedule.rachelding.R
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.SyncGlassBarScrim
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsRefreshSpin
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.IsDark
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsBrand
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsCard
import com.schedule.rachelding.ui.theme.cds.CdsDotMode
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsStatusDot
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsTag
import com.schedule.rachelding.ui.theme.cds.CdsTagTone
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 快递模块「我的」页（重构版）：
 * - 顶部统一「平台账号总览」玻璃卡片（已连计数 + 紧凑刷新胶囊 + 平台态瓷砖）
 * - 中部「平台登录工作区」随平台丝滑切换：已连接态简洁展示 + 折叠重登；未登录/需重登直接展开精致输入表单
 * - 底部统一「通知与短信设置」分组卡片 + 轻量化日志导出入口
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MineScreen(
    vm: MineViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = AppGraph.mineFactory()),
    embedded: Boolean = false,
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val haptics = rememberAppHaptics()

    var phone by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var jdPtKey by remember { mutableStateOf("") }
    var jdPin by remember { mutableStateOf("") }
    var sfToken by remember { mutableStateOf("") }
    var smsCooldown by remember { mutableIntStateOf(0) }

    val enabledPlatforms = remember { Platform.entries.filter { it.enabled } }
    var expanded by remember { mutableStateOf(Platform.TAOBAO) }
    var forceShowForm by remember(expanded) { mutableStateOf(false) }

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1000)
            smsCooldown--
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    val scroll = rememberScrollState()
    SyncGlassBarScrim(scroll)

    AggPage(
        title = "我的",
        subtitle = "平台登录与取件设置",
        embedded = embedded,
    ) { pagePad ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 18.dp)
                .padding(top = if (embedded) 6.dp else 4.dp, bottom = pagePad.calculateBottomPadding() + 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ===== 1. 平台连接总览卡 =====
            val connectedCount = enabledPlatforms.count { state.loginStates[it]?.loggedIn == true }
            var checkingLogin by remember { mutableStateOf(false) }
            LaunchedEffect(checkingLogin) {
                if (checkingLogin) {
                    delay(3500)
                    checkingLogin = false
                }
            }

            CdsCard(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "账号状态",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CdsText.primary,
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(CdsRadius.pill))
                                .background(
                                    if (connectedCount > 0) CdsRole.successSoft else CdsSurface.s1,
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            CdsRollingText(
                                text = "$connectedCount/${enabledPlatforms.size} 已连",
                                style = TextStyle(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (connectedCount > 0) CdsRole.success else CdsText.muted,
                                ),
                            )
                        }
                    }

                    Row(
                        Modifier
                            .clip(RoundedCornerShape(CdsRadius.pill))
                            .background(if (IsDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.045f))
                            .border(0.6.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.pill))
                            .cdsPress(enabled = !checkingLogin) {
                                checkingLogin = true
                                vm.refreshLoginStates(force = true)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "检查登录态",
                            tint = CdsText.secondary,
                            modifier = Modifier
                                .size(13.dp)
                                .cdsRefreshSpin(checkingLogin),
                        )
                        Text(
                            if (checkingLogin) "检查中" else "检查状态",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = CdsText.secondary,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    enabledPlatforms.forEach { p ->
                        val ls = state.loginStates[p]
                        val selected = expanded == p
                        val accent = com.aggapp.app.ui.theme.Brand.PlatformColor[p] ?: CdsBrand.fill
                        val tileBg by animateColorAsState(
                            targetValue = when {
                                selected -> accent.copy(alpha = if (IsDark) 0.16f else 0.10f)
                                IsDark -> Color.White.copy(alpha = 0.04f)
                                else -> Color.Black.copy(alpha = 0.03f)
                            },
                            animationSpec = CdsMotion.base(),
                            label = "plat-bg-${p.name}",
                        )
                        val tileBorder by animateColorAsState(
                            targetValue = if (selected) accent.copy(alpha = 0.72f) else CdsBorder.hairline,
                            animationSpec = CdsMotion.base(),
                            label = "plat-bd-${p.name}",
                        )
                        val statusColor = when {
                            ls?.loggedIn == true -> CdsRole.success
                            ls?.needRelogin == true -> CdsRole.danger
                            else -> CdsText.muted
                        }
                        val statusLabel = when {
                            ls == null -> "待检查"
                            ls.loggedIn -> "已连接"
                            ls.needRelogin -> "需重登"
                            else -> "未登录"
                        }

                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(tileBg)
                                .border(if (selected) 1.2.dp else 0.6.dp, tileBorder, RoundedCornerShape(CdsRadius.lg))
                                .cdsPress {
                                    if (expanded != p) {
                                        expanded = p
                                    }
                                }
                                .padding(vertical = 11.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = if (IsDark) 0.22f else 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    p.label.first().toString(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                            }
                            Text(
                                p.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = CdsText.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                CdsStatusDot(
                                    color = statusColor,
                                    size = 5.dp,
                                    mode = if (ls?.loggedIn == true && selected) CdsDotMode.Breathing else CdsDotMode.Static,
                                )
                                Text(
                                    statusLabel,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = statusColor,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // ===== 2. 平台登录工作区（平滑切换） =====
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    if (!CdsReduceMotion.enabled) {
                        fadeIn() togetherWith fadeOut()
                    } else {
                        fadeIn(CdsMotion.base()) togetherWith fadeOut(CdsMotion.snap())
                    }
                },
                label = "mine-platform-form",
            ) { platform ->
                val ls = state.loginStates[platform]
                val accent = com.aggapp.app.ui.theme.Brand.PlatformColor[platform] ?: CdsBrand.fill
                val isLoggedIn = ls?.loggedIn == true
                val needRelogin = ls?.needRelogin == true
                val showForm = !isLoggedIn || forceShowForm

                CdsCard(
                    modifier = Modifier.fillMaxWidth(),
                    ambientGlow = needRelogin,
                    ambientGlowColor = CdsRole.danger,
                ) {
                    // ── 卡片头：平台图标 + 名称 + 右侧状态/登出
                    PlatformWorkspaceHeader(
                        platform = platform,
                        accent = accent,
                        subtitle = when (platform) {
                            Platform.TAOBAO -> "菜鸟驿站 · 短信直连 / 网页登录"
                            Platform.JD -> "京东快递 · 短信验证码 / Token"
                            Platform.SF -> "顺丰速运 · 短信验证 / 静态身份码"
                            Platform.PDD -> "多多驿站 · 扫码免踢登录"
                            Platform.RYLL -> "圆通驿站 · 图形码 + 短信"
                        },
                        loginState = ls,
                        onLogout = {
                            haptics.tap()
                            vm.logout(platform)
                        },
                    )

                    Spacer(Modifier.height(14.dp))

                    // ── 已连接态：简洁状态横幅 + 折叠重登按钮；需重登态给出温和提示
                    if (isLoggedIn) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(CdsRole.successSoft)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = CdsRole.success,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "登录态有效，可正常拉取包裹与身份码",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = CdsText.primary,
                                )
                            }
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(CdsRadius.pill))
                                    .background(if (IsDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.72f))
                                    .clickable { forceShowForm = !forceShowForm }
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    tint = CdsText.secondary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    if (forceShowForm) "收起" else "换号",
                                    fontSize = 11.5.sp,
                                    color = CdsText.secondary,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    } else if (needRelogin) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CdsRadius.lg))
                                .background(CdsRole.dangerSoft)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = CdsRole.danger,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                "登录态已过期，请重新验证以恢复快递与身份码同步",
                                fontSize = 12.sp,
                                color = CdsRole.danger,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    // ── 登录表单主体
                    AnimatedVisibility(
                        visible = showForm,
                        enter = fadeIn(CdsMotion.base()) + expandVertically(CdsMotion.base()),
                        exit = fadeOut(CdsMotion.snap()) + shrinkVertically(CdsMotion.snap()),
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = if (isLoggedIn || needRelogin) 14.dp else 0.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (platform) {
                                Platform.TAOBAO -> {
                                    MineField(
                                        value = phone,
                                        onValueChange = { phone = it },
                                        placeholder = "输入淘宝绑定手机号",
                                        icon = Icons.Rounded.PhoneAndroid,
                                        keyboardType = KeyboardType.Phone,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        MineField(
                                            value = smsCode,
                                            onValueChange = { smsCode = it },
                                            placeholder = "短信验证码",
                                            icon = Icons.Rounded.Pin,
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f),
                                        )
                                        SmsSendButton(
                                            cooldown = smsCooldown,
                                            enabled = !state.busy && phone.isNotBlank(),
                                            onClick = {
                                                vm.sendTaobaoSms(phone)
                                                smsCooldown = 60
                                            },
                                        )
                                    }
                                    Button(
                                        onClick = { vm.loginTaobao(smsCode) },
                                        enabled = !state.busy && state.smsSent && smsCode.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (state.busy) {
                                            CircularProgressIndicator(
                                                Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = buttonTextOnBrand,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text("确认登录")
                                    }

                                    OrDivider("或使用其他方式")

                                    SecondaryMethodTile(
                                        icon = Icons.Rounded.Language,
                                        title = "网页登录（H5）",
                                        subtitle = "支持手机号密码或免短信登录，完成后自动保存凭证",
                                        enabled = !state.busy,
                                        onClick = { vm.openTbWebLogin() },
                                    )
                                }

                                Platform.JD -> {
                                    MineField(
                                        value = phone,
                                        onValueChange = { phone = it },
                                        placeholder = "输入 11 位京东手机号",
                                        icon = Icons.Rounded.PhoneAndroid,
                                        keyboardType = KeyboardType.Phone,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Button(
                                        onClick = {
                                            vm.jdPrepareSms(phone)
                                            smsCooldown = 60
                                        },
                                        enabled = !state.busy && phone.length == 11 && smsCooldown == 0,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(if (smsCooldown > 0) "重新获取 (${smsCooldown}s)" else "验证并获取短信码")
                                    }
                                    AnimatedVisibility(visible = state.jdSmsSent) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            MineField(
                                                value = smsCode,
                                                onValueChange = { smsCode = it },
                                                placeholder = "输入短信验证码",
                                                icon = Icons.Rounded.Pin,
                                                keyboardType = KeyboardType.Number,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Button(
                                                onClick = { vm.jdVerifySms(smsCode) },
                                                enabled = !state.busy && smsCode.isNotBlank(),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) { Text("确认登录") }
                                        }
                                    }
                                    state.jdCaptchaUrl?.let { url ->
                                        val ctx = LocalContext.current
                                        LaunchedEffect(url) {
                                            CaptchaActivity.onResult = { json ->
                                                if (json == null) vm.jdDismissCaptcha() else vm.jdOnCaptchaResult(json)
                                            }
                                            ctx.startActivity(
                                                android.content.Intent(ctx, CaptchaActivity::class.java)
                                                    .putExtra(CaptchaActivity.EXTRA_URL, url),
                                            )
                                        }
                                    }

                                    var showJdPaste by remember { mutableStateOf(false) }
                                    OrDivider("高级兜底")
                                    SecondaryMethodTile(
                                        icon = Icons.Rounded.Key,
                                        title = if (showJdPaste) "收起 Cookie 粘贴" else "粘贴 pt_key / pin 登录",
                                        subtitle = "已有浏览器凭证时可直接导入，有效期约 1 年",
                                        enabled = !state.busy,
                                        onClick = { showJdPaste = !showJdPaste },
                                    )
                                    AnimatedVisibility(visible = showJdPaste) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MineField(
                                                value = jdPtKey,
                                                onValueChange = { jdPtKey = it },
                                                placeholder = "pt_key",
                                                icon = Icons.Rounded.Key,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                MineField(
                                                    value = jdPin,
                                                    onValueChange = { jdPin = it },
                                                    placeholder = "pin",
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Button(
                                                    onClick = { vm.loginJd(jdPtKey, jdPin) },
                                                    enabled = !state.busy && jdPtKey.isNotBlank(),
                                                    modifier = Modifier.height(48.dp),
                                                ) { Text("保存") }
                                            }
                                        }
                                    }
                                }

                                Platform.SF -> {
                                    MineField(
                                        value = phone,
                                        onValueChange = { phone = it },
                                        placeholder = "输入顺丰绑定手机号",
                                        icon = Icons.Rounded.PhoneAndroid,
                                        keyboardType = KeyboardType.Phone,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        MineField(
                                            value = smsCode,
                                            onValueChange = { smsCode = it },
                                            placeholder = "短信验证码",
                                            icon = Icons.Rounded.Pin,
                                            keyboardType = KeyboardType.Number,
                                            modifier = Modifier.weight(1f),
                                        )
                                        SmsSendButton(
                                            cooldown = smsCooldown,
                                            enabled = !state.busy && phone.isNotBlank(),
                                            onClick = {
                                                vm.sfStartCaptcha(phone)
                                                smsCooldown = 60
                                            },
                                        )
                                    }
                                    Button(
                                        onClick = { vm.loginSfSms(smsCode) },
                                        enabled = !state.busy && state.sfSmsSent && smsCode.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("确认登录") }

                                    var showSfPaste by remember { mutableStateOf(false) }
                                    OrDivider("高级兜底")
                                    SecondaryMethodTile(
                                        icon = Icons.Rounded.Key,
                                        title = if (showSfPaste) "收起凭证粘贴" else "粘贴 YJY-Auth 凭证",
                                        subtitle = "旧驿收发链路兜底；身份码一次获取永久本地生成",
                                        enabled = !state.busy,
                                        onClick = { showSfPaste = !showSfPaste },
                                    )
                                    AnimatedVisibility(visible = showSfPaste) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            MineField(
                                                value = sfToken,
                                                onValueChange = { sfToken = it },
                                                placeholder = "YJY-Auth",
                                                icon = Icons.Rounded.Key,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Button(
                                                onClick = { vm.loginSf(sfToken) },
                                                enabled = !state.busy && sfToken.isNotBlank(),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) { Text("保存凭证") }
                                        }
                                    }

                                    val sfCtx = LocalContext.current
                                    LaunchedEffect(state.sfGeetestOpen) {
                                        if (state.sfGeetestOpen) {
                                            CaptchaActivity.onResult = { json ->
                                                if (json == null) vm.sfDismissCaptcha() else vm.sfOnCaptchaResult(json)
                                            }
                                            sfCtx.startActivity(
                                                android.content.Intent(sfCtx, CaptchaActivity::class.java)
                                                    .putExtra(CaptchaActivity.EXTRA_URL, "")
                                                    .putExtra(CaptchaActivity.EXTRA_ASSET, true),
                                            )
                                        }
                                    }
                                }

                                Platform.PDD -> {
                                    Text(
                                        "生成专属登录二维码保存到相册，使用拼多多 App 扫一扫相册识别即可（不踢手机端下线，凭证有效期约 1 年）。",
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        color = CdsText.secondary,
                                    )
                                    Button(
                                        onClick = { vm.startPddQrLogin() },
                                        enabled = !state.busy,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Icon(
                                            Icons.Rounded.QrCodeScanner,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("生成拼多多登录码")
                                    }
                                }

                                Platform.RYLL -> {
                                    var ryllCaptcha by remember { mutableStateOf("") }
                                    MineField(
                                        value = phone,
                                        onValueChange = { phone = it },
                                        placeholder = "输入 11 位手机号",
                                        icon = Icons.Rounded.PhoneAndroid,
                                        keyboardType = KeyboardType.Phone,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        state.ryllVcodeBase64?.let { dataUrl ->
                                            val bmp = remember(dataUrl) { decodeDataUrlBitmap(dataUrl) }
                                            if (bmp != null) {
                                                Image(
                                                    bitmap = bmp.asImageBitmap(),
                                                    contentDescription = "图形验证码",
                                                    modifier = Modifier
                                                        .width(120.dp)
                                                        .height(48.dp)
                                                        .clip(RoundedCornerShape(CdsRadius.lg))
                                                        .border(0.6.dp, CdsBorder.hairline, RoundedCornerShape(CdsRadius.lg))
                                                        .clickable { vm.ryllFetchVcode() },
                                                )
                                            } else {
                                                OutlinedButton(
                                                    onClick = { vm.ryllFetchVcode() },
                                                    modifier = Modifier.height(48.dp),
                                                ) { Text("刷新图形码") }
                                            }
                                        } ?: run {
                                            OutlinedButton(
                                                onClick = { vm.ryllFetchVcode() },
                                                enabled = !state.busy,
                                                modifier = Modifier.height(48.dp),
                                            ) { Text("获取图形码") }
                                        }
                                        MineField(
                                            value = ryllCaptcha,
                                            onValueChange = { ryllCaptcha = it },
                                            placeholder = "图形验证码",
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Button(
                                        onClick = { vm.ryllSendSms(phone, ryllCaptcha) },
                                        enabled = !state.busy && phone.length == 11 && ryllCaptcha.isNotBlank(),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("发送短信验证码") }
                                    AnimatedVisibility(visible = state.ryllSmsSent) {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            MineField(
                                                value = smsCode,
                                                onValueChange = { smsCode = it },
                                                placeholder = "短信验证码",
                                                icon = Icons.Rounded.Pin,
                                                keyboardType = KeyboardType.Number,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Button(
                                                onClick = { vm.ryllLogin(smsCode) },
                                                enabled = !state.busy && smsCode.isNotBlank(),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) { Text("确认登录") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ===== 3. 快递提醒与短信识别设置卡 =====
            val qctx = LocalContext.current
            var notifyOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.notifyEnabled(qctx)) }
            var smsOn by remember { mutableStateOf(com.aggapp.app.ExpressSettings.smsEnabled(qctx)) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val smsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
            ) { granted ->
                smsOn = granted
                com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, granted)
                if (granted) {
                    scope.launch { com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx) }
                }
            }

            CdsCard(Modifier.fillMaxWidth(), padding = 0.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "取件偏好",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CdsText.primary,
                    )
                    ExpressToggleRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "取件码自动提醒",
                        subtitle = "每 60 分钟静默检查一次，仅发现新码时通知，夜间免打扰",
                        checked = notifyOn,
                        onCheckedChange = {
                            notifyOn = it
                            com.aggapp.app.ExpressSettings.setNotifyEnabled(qctx, it)
                        },
                    )
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(CdsBorder.hairline))
                    ExpressToggleRow(
                        icon = Icons.Rounded.Sms,
                        title = "从短信识别取件码",
                        subtitle = "扫描近 3 天取件短信并自动归入待取列表，数据仅留本机",
                        checked = smsOn,
                        onCheckedChange = { want ->
                            if (want) {
                                val ok = androidx.core.content.ContextCompat.checkSelfPermission(
                                    qctx, android.Manifest.permission.READ_SMS,
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (ok) {
                                    smsOn = true
                                    com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, true)
                                    scope.launch { com.aggapp.app.sms.SmsCodeExtractor.scanAndMerge(qctx) }
                                } else {
                                    smsPermLauncher.launch(android.Manifest.permission.READ_SMS)
                                }
                            } else {
                                smsOn = false
                                com.aggapp.app.ExpressSettings.setSmsEnabled(qctx, false)
                            }
                        },
                    )
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(CdsBorder.hairline))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(CdsRadius.md))
                            .clickable(enabled = !state.busy) { vm.exportDebugLog() }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(CdsRadius.md))
                                .background(if (IsDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.BugReport,
                                contentDescription = null,
                                tint = CdsText.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text("导出诊断日志", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = CdsText.primary)
                            Text("排查登录或同步异常时使用（已自动脱敏）", fontSize = 11.5.sp, color = CdsText.muted)
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = CdsText.muted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // ===== 保留所有登录交互弹窗（淘宝多账号 / 淘宝风控 / 拼多多扫码 / H5登录 / 拼多多二次验证） =====
            if (state.tbAccounts.isNotEmpty()) {
                AppAlertDialog(
                    onDismissRequest = { vm.tbDismissAccountSelect() },
                    confirmButton = {
                        CdsDialogButton("取消", onClick = { vm.tbDismissAccountSelect() })
                    },
                    title = { Text("选择淘宝账号", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "该手机号绑定了多个账号，请选择要登录的账号",
                                fontSize = CdsType.bodySm,
                                color = CdsText.secondary,
                            )
                            state.tbAccounts.forEach { acc ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(CdsRadius.md))
                                        .background(if (IsDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f))
                                        .clickable { vm.tbSelectAccount(acc.uniqId) }
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        acc.nick.ifEmpty { "淘宝账号" },
                                        fontSize = CdsType.body,
                                        fontWeight = FontWeight.Medium,
                                        color = CdsText.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (acc.mostFrequent) {
                                        CdsTag("常用", tone = CdsTagTone.Brand)
                                    } else if (acc.lastActiveTime.isNotEmpty()) {
                                        Text(
                                            acc.lastActiveTime,
                                            fontSize = CdsType.caption,
                                            color = CdsText.secondary,
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }

            val riskViewHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.62f).dp.coerceIn(360.dp, 620.dp)
            if (state.tbRiskUrl != null) {
                AppAlertDialog(
                    onDismissRequest = { vm.tbDismissRiskCheck() },
                    confirmButton = {
                        CdsDialogButton("关闭", onClick = { vm.tbDismissRiskCheck() }, variant = CdsButtonVariant.Primary)
                    },
                    title = { Text("安全验证", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    text = {
                        androidx.compose.ui.viewinterop.AndroidView(
                            modifier = Modifier.fillMaxWidth().height(riskViewHeight),
                            factory = { ctx ->
                                android.webkit.WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.databaseEnabled = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                    settings.userAgentString = "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                                    val cm = android.webkit.CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(this, true)
                                    state.tbWebviewCookies.forEach { (u, c) -> cm.setCookie(u, c) }
                                    cm.flush()
                                    fun unbOf(ck: String): String? = Regex("(?:^|; )unb=([^;]*)").find(ck)?.groupValues?.get(1)
                                    val baseline = cm.getCookie("https://www.taobao.com/") ?: ""
                                    val baselineUnb = unbOf(baseline)
                                    AppLog.d("TB", "riskcheck webview open: riskUrl=${state.tbRiskUrl}")
                                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                                    var checkRuns = 0
                                    var pageLeftRisk = false
                                    fun pass(why: String) {
                                        val ck = cm.getCookie("https://www.taobao.com/") ?: ""
                                        AppLog.d("TB", "riskcheck PASSED ($why) after $checkRuns polls")
                                        vm.tbRiskCheckPassed(ck)
                                    }
                                    val check = object : Runnable {
                                        override fun run() {
                                            checkRuns++
                                            val ck = cm.getCookie("https://www.taobao.com/") ?: ""
                                            val unb = unbOf(ck)
                                            val hasCookie2 = Regex("(?:^|; )cookie2=").containsMatchIn(ck)
                                            if (hasCookie2 && !unb.isNullOrBlank() && unb != baselineUnb) {
                                                pass("unb changed")
                                                return
                                            }
                                            if (pageLeftRisk) {
                                                pass("page left risk domain")
                                                return
                                            }
                                            handler.postDelayed(this, 1500)
                                        }
                                    }
                                    webViewClient = object : android.webkit.WebViewClient() {
                                        override fun onPageFinished(view: android.webkit.WebView, url: String) {
                                            if (url.contains("login.m.taobao.com") || url.contains("/iv/")) {
                                                handler.postDelayed(check, 1500)
                                            } else {
                                                pageLeftRisk = true
                                                handler.postDelayed(check, 500)
                                            }
                                        }
                                    }
                                    loadUrl(state.tbRiskUrl!!)
                                    handler.postDelayed(check, 3000)
                                }
                            },
                        )
                    },
                )
            }

            if (state.pddQrOpen) {
                PddQrLoginDialog(
                    state = state,
                    onVerifySms = vm::pddVerifySms,
                    onAnswerQuiz = vm::pddAnswerQuiz,
                    onDismiss = vm::dismissPddQr,
                )
            }

            if (state.tbH5LoginOpen) {
                WebViewLoginDialog(
                    title = "淘宝 · 网页登录",
                    loginUrl = vm.tbWebLoginUrl(),
                    checkSuccess = vm::tbH5DetectLogin,
                    onCredential = vm::onTbH5Credential,
                    onDismiss = vm::dismissTbH5Login,
                    tip = "在页面中完成淘宝登录（手机号/密码），成功后自动保存登录态",
                    clearCookies = true,
                    cookieProbeUrls = listOf("https://www.taobao.com/", "https://m.taobao.com/"),
                    diag = false,
                )
            }

            state.pddVerifyUrl?.let { url ->
                WebViewLoginDialog(
                    title = "拼多多 · 安全验证",
                    loginUrl = url,
                    checkSuccess = vm::pddDetectLogin,
                    onCredential = vm::onPddWebViewCredential,
                    onDismiss = vm::pddDismissVerifyUrl,
                    tip = null,
                    desktopUa = true,
                    clearCookies = true,
                    actionLabel = "页面已提示通过？点此收尾登录",
                    onAction = vm::pddManualFinishVerify,
                )
            }
        }
    }
}

@Composable
private fun PlatformWorkspaceHeader(
    platform: Platform,
    accent: Color,
    subtitle: String,
    loginState: PlatformLoginState?,
    onLogout: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(CdsRadius.lg))
                .background(accent.copy(alpha = if (IsDark) 0.20f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                platform.label.first().toString(),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                platform.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = CdsText.primary,
            )
            Text(
                subtitle,
                fontSize = 11.5.sp,
                color = CdsText.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (loginState != null && (loginState.loggedIn || loginState.needRelogin)) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(CdsRadius.pill))
                    .background(CdsRole.dangerSoft)
                    .cdsPress(onClick = onLogout)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "退出登录",
                    tint = CdsRole.danger,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    "登出",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CdsRole.danger,
                )
            }
        }
    }
}

@Composable
private fun SmsSendButton(
    cooldown: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = enabled && cooldown == 0
    val shape = RoundedCornerShape(CdsRadius.xl)
    Box(
        Modifier
            .height(48.dp)
            .clip(shape)
            .background(if (active) CdsBrand.soft else if (IsDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f))
            .border(
                0.8.dp,
                if (active) CdsBrand.fill.copy(alpha = 0.45f) else CdsBorder.hairline,
                shape,
            )
            .cdsPress(enabled = active, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (cooldown > 0) "${cooldown}s" else "获取验证码",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) CdsBrand.ink else CdsText.disabled,
            maxLines = 1,
        )
    }
}

@Composable
private fun OrDivider(label: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.weight(1f).height(0.5.dp).background(CdsBorder.hairline))
        Text(label, fontSize = 11.sp, color = CdsText.muted)
        Box(Modifier.weight(1f).height(0.5.dp).background(CdsBorder.hairline))
    }
}

@Composable
private fun SecondaryMethodTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(CdsRadius.lg)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (IsDark) Color.White.copy(alpha = 0.045f) else Color.Black.copy(alpha = 0.03f))
            .border(0.6.dp, CdsBorder.hairline, shape)
            .cdsPress(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(CdsRadius.md))
                .background(CdsBrand.soft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = CdsBrand.ink, modifier = Modifier.size(17.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = CdsText.primary)
            Text(
                subtitle,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = CdsText.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = CdsText.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ExpressToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(CdsRadius.md))
                .background(if (checked) CdsBrand.soft else if (IsDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (checked) CdsBrand.ink else CdsText.secondary,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = CdsText.primary)
            Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.sp, color = CdsText.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CdsBrand.onFill,
                checkedTrackColor = CdsBrand.fill,
            ),
        )
    }
}

/** 精致圆角输入框：48dp 高度 + 前置图标 + 聚焦品牌色描边 + 一键清空 */
@Composable
private fun MineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var focused by remember { mutableStateOf(false) }
    val borderCol by animateColorAsState(
        targetValue = if (focused) CdsBrand.fill.copy(alpha = 0.78f) else CdsBorder.normal,
        animationSpec = CdsMotion.fast(),
        label = "mine-field-bd",
    )
    val shape = RoundedCornerShape(CdsRadius.xl)
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (IsDark) Color.White.copy(alpha = 0.055f) else CdsSurface.s1)
            .border(if (focused) 1.2.dp else 0.7.dp, borderCol, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (focused) CdsBrand.ink else CdsText.muted,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 13.5.sp, color = CdsText.disabled, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                textStyle = TextStyle(color = CdsText.primary, fontSize = 14.sp),
                cursorBrush = SolidColor(CdsBrand.fill),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "清除",
                tint = CdsText.muted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

private fun decodeDataUrlBitmap(dataUrl: String): android.graphics.Bitmap? = try {
    val bytes = Base64.decode(dataUrl.substringAfter("base64,", ""), Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
} catch (_: Exception) {
    null
}
