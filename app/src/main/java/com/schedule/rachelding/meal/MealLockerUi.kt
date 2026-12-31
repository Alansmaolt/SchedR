@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.schedule.rachelding.meal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import android.content.Intent
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.MainDockInset
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.glass.GlassElevation
import com.schedule.rachelding.ui.glass.liquidGlassSurface
import com.schedule.rachelding.ui.theme.cds.CdsButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import com.schedule.rachelding.ui.theme.cds.CdsField
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.net.URLEncoder

/** 一次开箱流程（openMark → takeCode → 可能直接 takeOpen）的结果 */
private data class TakeFlow(
    val lockerId: String,
    val take: TakeCodeResult,
    val opened: LockerCard? = null,
    val openError: String? = null,
)

/**
 * 校园外卖柜（cs.guangeiot.com /meal/ 智能存取柜）取件页。
 *
 * UI 结构：标题 → 可左右滑动的设备卡（2.5D 柜体插画 + 分页指示）→ 取件操作卡片
 *          → 快捷入口（取件记录 / 添加柜子）→ 底部常驻自定义数字键盘。
 * 业务（授权 token、取件码开箱、记录、多柜收藏）全部沿用原有接口与存储。
 */
/**
 * 外卖柜取件。
 *
 * @param embedded 嵌在「服务」页里：不画整页背景 / 不吃状态栏 / 底部让出主底栏，
 *                 标题也让给服务页（这里只留右上角「更多」）。
 */
@Composable
fun MealLockerScreen(onClose: () -> Unit, embedded: Boolean = false) {
    MealLockerScreenImpl(onClose, embedded)
}

@Composable
internal fun MealLockerScreenImpl(onClose: () -> Unit, embedded: Boolean = false) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val store = remember(ctx) { MealLockerStore(ctx) }

    var token by remember { mutableStateOf(store.token()) }
    var cabCode by remember { mutableStateOf(store.cabCode) }
    var cabinets by remember { mutableStateOf(store.cabinets()) }
    var codeInput by remember { mutableStateOf(store.favoriteCode()) }
    var cursor by remember { mutableStateOf(codeInput.length.coerceAtMost(4)) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }
    var successFlag by remember { mutableStateOf(false) }
    var shakeKey by remember { mutableStateOf(0) }
    var chooseCards by remember { mutableStateOf<List<LockerCard>>(emptyList()) }
    var chooseLockerId by remember { mutableStateOf("") }
    var records by remember { mutableStateOf<List<ReceiveRecord>>(emptyList()) }
    var recordsLoaded by remember { mutableStateOf(false) }
    var recordsBusy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showRecords by remember { mutableStateOf(false) }
    var showFavSheet by remember { mutableStateOf(false) }
    var confirmCard by remember { mutableStateOf<LockerCard?>(null) }
    var confirmLockerId by remember { mutableStateOf("") }
    var favInput by remember { mutableStateOf(store.favoriteCode()) }
    var pendingDelete by remember { mutableStateOf<Cabinet?>(null) }
    var showConsent by remember { mutableStateOf(false) }
    var consentLeft by remember { mutableStateOf(5) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showAddCodeDialog by remember { mutableStateOf(false) }
    var addCodeInput by remember { mutableStateOf("") }
    var vpnWaiting by remember { mutableStateOf(false) }
    var vpnCaptureAt by remember { mutableStateOf(0L) }
    var vpnPermitted by remember { mutableStateOf<Boolean?>(null) }

    val openAnim = remember { Animatable(0f) }
    val loadingPhase = rememberLockerPhase(busy)
    val glassBackdrop = rememberLayerBackdrop()

    // VPN 授权弹窗结果：true 才开始抓取并拉起微信
    val vpnPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        vpnPermitted = (res.resultCode == android.app.Activity.RESULT_OK)
    }

    // 开箱请求进行中：控制屏加载光点循环
    fun selectCab(code: String) {
        if (code.isBlank() || busy) return
        if (cabCode == code) return
        cabCode = code
        store.cabCode = code
        errorMsg = ""
        confirmCard = null
        chooseCards = emptyList()
        status = ""
        val nm = cabinets.firstOrNull { it.code == code }?.name.orEmpty()
        val label = nm.ifBlank { code }
        Toast.makeText(ctx.applicationContext, "已切换到 $label", Toast.LENGTH_SHORT).show()
    }

    fun upsertCabinet(code: String, name: String = "") {
        val list = cabinets.toMutableList()
        val idx = list.indexOfFirst { it.code == code }
        if (idx >= 0) {
            if (name.isNotBlank()) list[idx] = list[idx].copy(name = name)
        } else {
            list += Cabinet(code, name)
        }
        val fixed = list.toList()
        cabinets = fixed
        store.saveCabinets(fixed)
    }

    fun deleteCab(code: String) {
        val rest = cabinets.filter { it.code != code }
        cabinets = rest
        store.saveCabinets(rest)
        if (cabCode == code) {
            val next = rest.firstOrNull()
            if (next != null) {
                cabCode = next.code
                store.cabCode = next.code
            }
        }
        errorMsg = ""
        records = emptyList()
        recordsLoaded = false
        status = "已删除收藏 " + code
    }

    fun refreshCabinetNames(t: String) {
        val snapshot = cabinets.filter { it.name.isBlank() }
        if (snapshot.isEmpty()) return
        scope.launch {
            val updated = cabinets.toMutableList()
            for (c in snapshot) {
                val name = withContext(Dispatchers.IO) {
                    runCatching { MealLockerApi.devInfo(t, c.code) }.getOrDefault("")
                }
                if (name.isNotBlank()) {
                    val idx = updated.indexOfFirst { it.code == c.code }
                    if (idx >= 0) updated[idx] = updated[idx].copy(name = name)
                }
            }
            val fixed = updated.toList()
            cabinets = fixed
            store.saveCabinets(fixed)
        }
    }

    fun applyCabinet(code: String) {
        upsertCabinet(code)
        cabCode = code
        store.cabCode = code
        errorMsg = ""
        records = emptyList()
        recordsLoaded = false
        val nm = cabinets.firstOrNull { it.code == code }?.name.orEmpty()
        val label = nm.ifBlank { code }
        Toast.makeText(ctx.applicationContext, "已切换到 $label", Toast.LENGTH_SHORT).show()
        val t = token
        if (!t.isNullOrBlank()) refreshCabinetNames(t)
    }

    // ── 授权 / 记录 / 开箱 ───────────────────────────────────

    fun handleUnauthorized() {
        store.clearToken()
        token = null
        busy = false
        errorMsg = ""
        successFlag = false
        chooseCards = emptyList()
        confirmCard = null
        scope.launch { openAnim.snapTo(0f) }
        status = "登录已失效，请重新绑定微信授权"
    }

    fun bindByCode(wxCode: String, cab: String) {
        if (busy) return
        store.markWxCode(wxCode)
        busy = true
        status = "正在绑定微信授权…"
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { MealLockerApi.getUserToken(cab, wxCode) }
            }
            r.onSuccess { t ->
                store.saveToken(t)
                store.cabCode = cab
                cabCode = cab
                token = t
                upsertCabinet(cab)
                refreshCabinetNames(t)
                status = "已绑定，可以输入取件码了"
            }.onFailure { e -> status = e.message ?: "授权失败" }
            busy = false
        }
    }

    fun authUrl(): String {
        val cab = cabCode.trim().ifBlank { MealLockerStore.DEFAULT_CAB }
        val land = "http://cs.guangeiot.com/meal/?cabCode=$cab&ut=out"
        // 直接给微信 OAuth 授权链接：网页端本地可能缓存着 token，不会再主动跳授权；
        // 直接走 open.weixin.qq.com 授权 → 回调到 cs.guangeiot.com/meal/?…&code=… 由 VPN 截获
        val redirect = runCatching { URLEncoder.encode(land, "UTF-8") }.getOrElse { land }
        return "https://open.weixin.qq.com/connect/oauth2/authorize" +
            "?appid=wx4a520b563f0235f7" +
            "&redirect_uri=$redirect" +
            "&response_type=code&scope=snsapi_base&state=STATE" +
            "&component_appid=wx38ff8774c89deae8#wechat_redirect"
    }

    fun copyAuthUrl() {
        val url = authUrl()
        runCatching {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("外卖柜授权链接", url))
        }
    }

    fun launchWeChat(): Boolean {
        val launch = ctx.packageManager.getLaunchIntentForPackage("com.tencent.mm")
        if (launch == null) {
            status = "没找到微信，请先安装微信"
            return false
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { ctx.startActivity(launch) }.isSuccess
        if (!ok) status = "打不开微信，请手动打开微信"
        return ok
    }

    fun stopCapture() {
        vpnWaiting = false
        store.clearPendingCode()
        runCatching {
            ctx.startService(
                Intent(ctx, MealLockerVpnService::class.java)
                    .setAction(MealLockerVpnService.ACTION_STOP),
            )
        }
    }

    fun startCaptureThenWeChat() {
        val svc = Intent(ctx, MealLockerVpnService::class.java)
            .setAction(MealLockerVpnService.ACTION_START)
        // 同步把状态置「建立中」，随后由 vpnWaiting 的 LaunchedEffect 等 READY 再拉起微信
        MealLockerVpnService.markRequested()
        val ok = runCatching { ctx.startService(svc) }.isSuccess
        if (!ok) {
            status = "启动抓取服务失败"
            return
        }
        store.clearPendingCode()
        vpnCaptureAt = 0L
        vpnWaiting = true
        status = "正在建立抓取通道…"
    }

    fun openWeChat() {
        val cab = cabCode.trim()
        if (cab.isBlank()) {
            status = "柜机码不能为空"
            return
        }
        store.cabCode = cab
        copyAuthUrl()
        val prep = runCatching { android.net.VpnService.prepare(ctx) }.getOrNull()
        if (prep != null) {
            vpnPermLauncher.launch(prep)
        } else {
            startCaptureThenWeChat()
        }
    }

    fun loadRecords() {
        val t = token
        if (t.isNullOrBlank() || recordsBusy) return
        recordsBusy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { MealLockerApi.receiveList(t) } }
            r.onSuccess { list ->
                records = list
                recordsLoaded = true
            }.onFailure { e ->
                if (e is TokenInvalidException) handleUnauthorized()
                else status = e.message ?: "记录加载失败"
            }
            recordsBusy = false
        }
    }

    fun parseLink(text: String): Pair<String, String>? {
        val raw = text.trim()
        if (!raw.contains("code=")) return null
        val wx = Regex("[?&]code=([^&#\\s]+)").find(raw)?.groupValues?.getOrNull(1) ?: return null
        val cab = Regex("[?&]cabCode=([^&#\\s]+)", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.getOrNull(1)
        return try {
            val c = URLDecoder.decode(wx, "UTF-8")
            val b = cab?.let { URLDecoder.decode(it, "UTF-8") }?.takeIf { it.isNotBlank() }
                ?: cabCode.trim().ifBlank { MealLockerStore.DEFAULT_CAB }
            c to b
        } catch (_: Exception) {
            null
        }
    }

    fun failWith(msg: String) {
        busy = false
        errorMsg = msg.ifBlank { "开箱失败，请稍后重试" }.replace("\\n", "\n")
        shakeKey++
        LockerHaptics.error(view)
    }

    fun finishSuccess(boxSn: String) {
        busy = false
        errorMsg = ""
        chooseCards = emptyList()
        successFlag = true
        status = ""
        records = emptyList()
        recordsLoaded = false
        LockerHaptics.success(view)
        scope.launch {
            openAnim.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
            delay(1700)
            openAnim.animateTo(0f, tween(280))
            successFlag = false
            // 取完重填常用取件码（下次打开自动带入）
            codeInput = store.favoriteCode()
            cursor = codeInput.length.coerceAtMost(4)
        }
    }

    fun takeOpenFor(lid: String, card: LockerCard) {
        val t = token ?: return
        if (busy) return
        // 切换柜子后不把旧柜结果算到新柜上
        val cabAtRequest = cabCode
        busy = true
        errorMsg = ""
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { MealLockerApi.takeOpen(t, lid, card.id) }
            }
            if (cabCode != cabAtRequest) {
                busy = false
                return@launch
            }
            r.onSuccess { err ->
                if (err.isBlank()) finishSuccess(card.boxSn.ifBlank { "外卖柜" })
                else failWith(err)
            }.onFailure { e ->
                if (e is TokenInvalidException) handleUnauthorized()
                else failWith(e.message ?: "开箱失败")
            }
        }
    }

    /**
     * 点「开箱取件」先只查取件码（takeCode）：
     *   - 没查到/空列表 → 直接红字提示「未找到取件码为 xxxx 的订单…」，不弹确认、不开箱；
     *   - 查到了（单个柜门）→ 弹「确认取餐」，确认后才 takeOpen；
     *   - 多个柜门 → 走「选择柜门」弹窗，选中即视为确认。
     * 只有真实查到订单才可能触发开箱请求。
     */
    fun doTake() {
        val t = token ?: return
        if (busy || successFlag) return
        val code = codeInput.trim()
        if (code.length != 4) {
            errorMsg = "请输入 4 位取件码"
            shakeKey++
            LockerHaptics.error(view)
            return
        }
        val cab = cabCode.trim().ifBlank { MealLockerStore.DEFAULT_CAB }
        store.cabCode = cab
        busy = true
        errorMsg = ""
        confirmCard = null
        chooseCards = emptyList()
        val cabAtRequest = cab
        val missing = "未找到取件码为$code 的订单\n请联系您的送餐员开箱"
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    val lid = MealLockerApi.lockerId(t, cab)
                    val tc = MealLockerApi.takeCode(t, lid, code)
                    lid to tc
                }
            }
            if (cabCode != cabAtRequest) {
                busy = false
                return@launch
            }
            r.onSuccess { (lid, tc) ->
                when {
                    tc.code == 401 -> handleUnauthorized()
                    tc.code == 200 && tc.cards.isEmpty() -> failWith(missing)
                    tc.code == 200 && tc.cards.size == 1 -> {
                        busy = false
                        confirmLockerId = lid
                        confirmCard = tc.cards[0]
                    }
                    tc.code == 200 -> {
                        busy = false
                        chooseLockerId = lid
                        chooseCards = tc.cards
                    }
                    tc.code == 400 -> failWith(tc.message.ifBlank { missing })
                    else -> failWith(tc.message.ifBlank { missing })
                }
            }.onFailure { e ->
                if (e is TokenInvalidException) handleUnauthorized()
                else failWith(e.message ?: "查询失败")
            }
        }
    }

    fun clearAuth() {
        store.clearToken()
        token = null
        busy = false
        errorMsg = ""
        successFlag = false
        codeInput = ""
        cursor = 0
        chooseCards = emptyList()
        records = emptyList()
        recordsLoaded = false
        scope.launch { openAnim.snapTo(0f) }
        status = "已清除授权，请重新绑定微信授权"
    }

    fun applyInput(next: LockerInput) {
        codeInput = next.text
        cursor = next.position
        errorMsg = ""
    }
    fun inputDigit(d: Char) {
        if (!busy && !successFlag) applyInput(LockerInput(codeInput, cursor).insert(d))
    }
    fun deleteDigit() {
        if (!busy && !successFlag) applyInput(LockerInput(codeInput, cursor).delete())
    }
    fun clearDigits() {
        if (!busy && !successFlag) applyInput(LockerInput("", 0))
    }

    // 从微信返回时自动读剪贴板：授权链接里带 code
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && token.isNullOrBlank()) {
                val text = runCatching {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                }.getOrDefault("")
                val parsed = parseLink(text)
                if (parsed != null && parsed.first != store.lastWxCode()) {
                    bindByCode(parsed.first, parsed.second)
                } else if (vpnWaiting && vpnCaptureAt > 0L &&
                    System.currentTimeMillis() - vpnCaptureAt > 5_000L) {
                    // 回到 App 还没收到 code：说明微信那次请求没被隧道截到，
                    // 此时隧道已就绪，直接在微信里重新点开链接即可（页面报 ERR_CONNECTION_ABORTED 才是抓到了）
                    status = "还没收到授权回调：请在微信里重新点开那条链接（页面出现 ERR_CONNECTION_ABORTED 即抓取成功）；或点「停止抓取」后重试"
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 扫柜机二维码：从链接里取 cabCode，收藏并切换
    val scanLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        com.schedule.rachelding.ui.scan.ScanContract(),
    ) { raw ->
        if (!raw.isNullOrBlank()) {
            val m = Regex("[?&]cabCode=([^&#\\s]+)", RegexOption.IGNORE_CASE).find(raw)
            val cab = m?.groupValues?.getOrNull(1)
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                ?.trim().orEmpty()
            if (cab.isBlank()) status = "这不是外卖柜二维码（没找到 cabCode）"
            else applyCabinet(cab)
        }
    }

    LaunchedEffect(vpnPermitted) {
        val ok = vpnPermitted ?: return@LaunchedEffect
        vpnPermitted = null
        if (ok) startCaptureThenWeChat() else status = "没有 VPN 授权，无法抓取微信授权码"
    }

    // 许可说明硬控 5 秒：倒计时结束才可点确定
    LaunchedEffect(showConsent) {
        if (!showConsent) return@LaunchedEffect
        consentLeft = 5
        while (consentLeft > 0) {
            delay(1000)
            consentLeft -= 1
        }
    }

    // 抓取进行中：等 VPN 隧道真正建立（state==READY）才拉微信，之后每 250ms 看有没有抓到 code；
    // 隧道建立失败/超时立即结束并解除 vpnWaiting，可原地重试（不再卡 180 秒）
    LaunchedEffect(vpnWaiting) {
        if (!vpnWaiting) return@LaunchedEffect
        var launched = false
        var lastState = MealLockerVpnService.state
        val startedAt = SystemClock.elapsedRealtime()
        while (vpnWaiting) {
            val code = store.takePendingCode()
            if (!code.isNullOrBlank()) {
                vpnWaiting = false
                bindByCode(code, cabCode.trim().ifBlank { MealLockerStore.DEFAULT_CAB })
                break
            }
            val st = MealLockerVpnService.state
            if (!launched) {
                when (st) {
                    MealLockerVpnService.STATE_READY -> {
                        launched = true
                        vpnCaptureAt = System.currentTimeMillis()
                        status = "抓取中：把已复制的链接在微信里发送并点开，授权后自动绑定"
                        if (!launchWeChat()) {
                            stopCapture()
                            break
                        }
                    }
                    MealLockerVpnService.STATE_FAILED -> {
                        vpnWaiting = false
                        status = MealLockerVpnService.error.ifBlank { "建立抓取通道失败，请重试" }
                        break
                    }
                    MealLockerVpnService.STATE_CAPTURED -> {
                        // code 已写入 pending，下一轮 takePendingCode 会收走
                    }
                    else -> if (SystemClock.elapsedRealtime() - startedAt > 10_000L) {
                        vpnWaiting = false
                        runCatching {
                            ctx.startService(
                                Intent(ctx, MealLockerVpnService::class.java)
                                    .setAction(MealLockerVpnService.ACTION_STOP),
                            )
                        }
                        status = "建立抓取通道超时，请重试"
                        break
                    }
                }
            } else {
                when {
                    st == MealLockerVpnService.STATE_FAILED -> {
                        vpnWaiting = false
                        status = MealLockerVpnService.error.ifBlank { "抓取已中断，请重试" }
                        break
                    }
                    st == MealLockerVpnService.STATE_IDLE &&
                        lastState != MealLockerVpnService.STATE_IDLE -> {
                        vpnWaiting = false
                        status = "抓取已中断，请点「去微信授权」重试"
                        break
                    }
                    System.currentTimeMillis() - vpnCaptureAt > 180_000L -> {
                        vpnWaiting = false
                        runCatching {
                            ctx.startService(
                                Intent(ctx, MealLockerVpnService::class.java)
                                    .setAction(MealLockerVpnService.ACTION_STOP),
                            )
                        }
                        status = "没抓到授权码：请在微信里点开链接后再试"
                        break
                    }
                }
            }
            lastState = st
            delay(250)
        }
    }

    LaunchedEffect(token) {
        val t = token
        if (!t.isNullOrBlank()) refreshCabinetNames(t)
    }

    // 嵌入服务页时没有「关掉整页」这回事：菜单开着就只收菜单，其余交回主界面（回首页）
    BackHandler(enabled = !embedded || menuOpen) {
        if (menuOpen) menuOpen = false else onClose()
    }

    // ── 页面骨架 ─────────────────────────────────────────────

    Box(
        Modifier
            .fillMaxSize()
            .background(if (embedded) appBackground() else SolidColor(LockerColors.pageBg))
            .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
    ) {
        Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
            Column(
                Modifier
                    .fillMaxSize()
                    // 导航栏内边距照旧。嵌入服务页时不再额外让出主底栏：
                    // 底栏是浮层，整页固定布局的键盘贴在导航栏 padding 之上 = 紧挨底栏上沿，
                    // 中间那段空白正好是底栏本体，不会浪费也不会被挡住点击。
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                // 顶部标题 + 更多菜单。
                // 嵌入服务页时大标题由服务页承担，「更多」挪进柜名卡片右上角（见 DevicePagerSection），
                // 这一行整行不占高度 —— 2.1.101 真机上它独占一行，把柜名卡和「输入取件码」顶到屏幕外。
                if (!embedded) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "外卖柜",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = LockerColors.textPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        MoreMenuButton(onClick = { menuOpen = !menuOpen })
                    }
                }

                // 固定布局：这一块不再滚动，高度固定按内容撑开（放进 Column 里让键盘永远完整可见）
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(if (embedded) 10.dp else 14.dp),
                ) {
                    if (cabinets.isEmpty()) {
                        Box(Modifier.fillMaxWidth()) {
                            EmptyLockerCard(onAdd = { showAddMenu = true }, compact = embedded)
                            // 嵌入服务页时没有顶部那一行，「更多」叠在空态卡右上角
                            if (embedded) {
                                MoreMenuButton(
                                    onClick = { menuOpen = !menuOpen },
                                    buttonSize = 32.dp,
                                    iconSize = 18.dp,
                                    translucent = true,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
                                )
                            }
                        }
                    } else {
                        // 嵌入服务页时「更多」叠在柜名卡右上角；整页打开时顶部那一行已经有按钮，这里不传
                        val moreAction: (() -> Unit)? = if (embedded) {
                            { menuOpen = !menuOpen }
                        } else {
                            null
                        }
                        DevicePagerSection(
                            cabinets = cabinets,
                            currentCode = cabCode,
                            openProgress = { openAnim.value },
                            loading = busy,
                            loadingPhase = { loadingPhase.value },
                            view = view,
                            onSelect = { code -> selectCab(code) },
                            onOpenPicker = { showPicker = true },
                            onLongPress = { c -> pendingDelete = c },
                            compact = embedded,
                            onMore = moreAction,
                        )
                    }

                    if (token.isNullOrBlank()) {
                        // ── 未绑定：微信授权（VPN 抓 code，只授权一次）
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(LockerColors.card)
                                    .border(0.5.dp, LockerColors.border, RoundedCornerShape(24.dp))
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    "先绑定微信授权",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LockerColors.textPrimary,
                                )
                                StepLine(
                                    "1. 点「去微信授权」，看许可说明并确定；随后允许 VPN（仅抓 cs.guangeiot.com 的授权回调）",
                                    "允许 VPN",
                                )
                                StepLine(
                                    "2. 链接会自动复制并打开微信：在任意聊天里粘贴发送并点开那条链接",
                                    "在任意聊天里粘贴发送并点开",
                                )
                                StepLine(
                                    "3. 微信里页面打开后自动完成绑定，回来就能取件",
                                    "",
                                )
                            }
                            CdsButton(
                                text = "去微信授权",
                                onClick = {
                                    consentLeft = 5
                                    showConsent = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                loading = busy,
                                enabled = !busy && !vpnWaiting,
                            )
                            if (vpnWaiting) {
                                CdsButton(
                                    text = "停止抓取",
                                    onClick = {
                                        stopCapture()
                                        status = "已停止抓取"
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    variant = CdsButtonVariant.Secondary,
                                )
                            }
                            if (status.isNotBlank()) {
                                Text(status, fontSize = 13.sp, color = LockerColors.textSecondary)
                            }

                            // 登录完成提示（单独居中）
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(LockerColors.card)
                                    .border(0.5.dp, LockerColors.border, RoundedCornerShape(24.dp))
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    "登录完成提示",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LockerColors.textPrimary,
                                )
                                Text(
                                    "微信里如果提示下面这段话：",
                                    fontSize = 13.sp,
                                    color = LockerColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    "无法打开页面\n错误信息(-6,net::ERR_CONNECTION_ABORTED)\n轻触屏幕重新加载",
                                    fontSize = 13.sp,
                                    color = LockerColors.error,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    "说明登录完毕，可返回 SchedR 愉快使用；\n短时间内无需再次登录（具体时效未测试）。",
                                    fontSize = 13.sp,
                                    color = LockerColors.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        // ── 已绑定：取件操作卡片 + 快捷入口
                        PickupCard(
                            code = codeInput,
                            cursor = cursor,
                            errorMsg = errorMsg,
                            success = successFlag,
                            busy = busy,
                            shakeKey = shakeKey,
                            onBoxClick = { i ->
                                cursor = i.coerceIn(0, codeInput.length)
                                errorMsg = ""
                            },
                            onFavoriteClick = {
                                favInput = store.favoriteCode()
                                showFavSheet = true
                            },
                            onUnlock = {
                                if (!busy && codeInput.length == 4) {
                                    LockerHaptics.tap(view)
                                    doTake()
                                }
                            },
                        )
                        if (status.isNotBlank()) {
                            Text(status, fontSize = 13.sp, color = LockerColors.textSecondary)
                        }
                    }
                }

                // 底部常驻：快捷入口固定一行 + 数字键盘（仅已登录时显示）
                // 整页固定布局：上面的内容块 + 这一块加起来正好铺满（不滚动、不留多余空白），
                // 键盘最下面一行贴着底栏上沿，RHD（空键区）不会被底栏压住。
                if (!token.isNullOrBlank()) {
                    Spacer(Modifier.height(if (embedded) 10.dp else 12.dp))
                    NumericKeypad(
                        enabled = !busy && !successFlag,
                        onDigit = { d -> inputDigit(d) },
                        onDelete = { deleteDigit() },
                        onClear = { clearDigits() },
                        modifier = Modifier.padding(bottom = if (embedded) 2.dp else 6.dp),
                    )
                }
            }
        }

        // 右上角「更多」局部展开菜单：和底栏同一套液态玻璃
        if (menuOpen) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false },
            )
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    // 嵌入时「更多」在柜名卡右上角（卡片右缘 = 20dp 列内边距 + 6dp 卡内缩进），菜单贴着它下面展开
                    .padding(top = if (embedded) 42.dp else 52.dp, end = if (embedded) 26.dp else 18.dp)
                    .width(148.dp)
                    .liquidGlassSurface(
                        backdrop = glassBackdrop,
                        elevation = GlassElevation.Elevated,
                        lensDp = 12.dp,
                        corner = 20.dp,
                        shadowAlpha = 0.16f,
                        highlightAlpha = 0.7f,
                    )
                    .padding(vertical = 6.dp),
            ) {
                MenuItem("添加柜子", LockerColors.textPrimary) {
                    menuOpen = false
                    showAddMenu = true
                }
                MenuItem("取件记录", LockerColors.textPrimary) {
                    menuOpen = false
                    showRecords = true
                    if (!recordsLoaded) loadRecords()
                }
                MenuItem("清除授权", LockerColors.error) {
                    menuOpen = false
                    clearAuth()
                }
            }
        }
    }

    // ── Bottom Sheets ────────────────────────────────────────

    if (showPicker) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPicker = false },
            sheetState = sheet,
            containerColor = LockerColors.card,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            com.schedule.rachelding.ui.common.SyncSystemBarIcons()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "选择外卖柜",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LockerColors.textPrimary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                for (c in cabinets) {
                    val active = c.code == cabCode
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                showPicker = false
                                if (!active) {
                                    LockerHaptics.switchCabinet(view)
                                    selectCab(c.code)
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                c.name.ifBlank { c.code },
                                fontSize = 16.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = LockerColors.textPrimary,
                            )
                            Text(
                                c.code,
                                fontSize = 12.sp,
                                color = LockerColors.textTertiary,
                            )
                        }
                        if (active) {
                            Icon(
                                imageVector = CdsIcons.CheckCircle,
                                contentDescription = "当前",
                                tint = LockerColors.brandAccent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            showPicker = false
                            showAddMenu = true
                        }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = CdsIcons.Add,
                        contentDescription = null,
                        tint = LockerColors.brandAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("添加外卖柜", fontSize = 15.sp, color = LockerColors.brandAccent)
                }
                Text(
                    "长按设备卡片可删除收藏",
                    fontSize = 12.sp,
                    color = LockerColors.textTertiary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }

    if (showRecords) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showRecords = false },
            sheetState = sheet,
            containerColor = LockerColors.card,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            com.schedule.rachelding.ui.common.SyncSystemBarIcons()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "取件记录",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LockerColors.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { if (!recordsBusy) loadRecords() }) {
                        Text(
                            if (recordsBusy) "加载中…" else "刷新",
                            fontSize = 14.sp,
                            color = LockerColors.brandAccent,
                        )
                    }
                }
                if (records.isEmpty()) {
                    Text(
                        if (recordsBusy) "正在加载…" else "还没有取件记录",
                        fontSize = 14.sp,
                        color = LockerColors.textSecondary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    )
                } else {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 430.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                    ) {
                        for (r in records) RecordRow(r)
                    }
                }
            }
        }
    }

    if (showFavSheet) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFavSheet = false },
            sheetState = sheet,
            containerColor = LockerColors.card,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            com.schedule.rachelding.ui.common.SyncSystemBarIcons()
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "常用取件码",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LockerColors.textPrimary,
                )
                Text(
                    "保存后每次打开自动填入；清空再保存即取消。",
                    fontSize = 12.sp,
                    color = LockerColors.textTertiary,
                )
                CdsField(
                    value = favInput,
                    onValueChange = { favInput = it.filter { ch -> ch.isDigit() }.take(4) },
                    placeholder = "4 位取件码",
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CdsButton(
                        text = "清除",
                        onClick = {
                            store.saveFavoriteCode("")
                            favInput = ""
                            codeInput = ""
                            cursor = 0
                            showFavSheet = false
                        },
                        modifier = Modifier.weight(1f),
                        variant = CdsButtonVariant.Secondary,
                    )
                    CdsButton(
                        text = "保存",
                        onClick = {
                            val code = favInput.filter { it.isDigit() }.take(4)
                            store.saveFavoriteCode(code)
                            if (code.isNotEmpty()) {
                                codeInput = code
                                cursor = code.length.coerceAtMost(4)
                                errorMsg = ""
                            }
                            showFavSheet = false
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    // ── 弹窗 ────────────────────────────────────────────────

    confirmCard?.let { card ->
        val curName = cabinets.firstOrNull { it.code == cabCode }?.name
            ?.ifBlank { null } ?: cabCode
        AppAlertDialog(
            onDismissRequest = { confirmCard = null },
            confirmButton = {
                CdsDialogButton(
                    "确认取餐",
                    onClick = {
                        val lid = confirmLockerId
                        confirmCard = null
                        LockerHaptics.confirm(view)
                        takeOpenFor(lid, card)
                    },
                    variant = CdsButtonVariant.Primary,
                )
            },
            dismissButton = { CdsDialogButton("取消", onClick = { confirmCard = null }) },
            title = { Text("确认取餐") },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("已找到这笔订单，确认现在取餐吗？", fontSize = 14.sp, color = LockerColors.textSecondary)
                    Text("取件码：$codeInput", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = LockerColors.textPrimary)
                    Text("外卖柜：$curName", fontSize = 14.sp, color = LockerColors.textSecondary)
                    if (card.boxSn.isNotBlank()) {
                        Text("柜门：${card.boxSn}", fontSize = 14.sp, color = LockerColors.textSecondary)
                    }
                }
            },
        )
    }

    if (chooseCards.isNotEmpty()) {
        AppAlertDialog(
            onDismissRequest = { chooseCards = emptyList() },
            confirmButton = { CdsDialogButton("取消", onClick = { chooseCards = emptyList() }) },
            title = { Text("选择柜门") },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("取件码对应多个柜门，请选择要开的那一个：", fontSize = 13.sp, color = LockerColors.textSecondary)
                    for (card in chooseCards) {
                        CdsButton(
                            text = "箱门 " + card.boxSn.ifBlank { card.id },
                            onClick = {
                                val lid = chooseLockerId
                                chooseCards = emptyList()
                                takeOpenFor(lid, card)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            variant = CdsButtonVariant.Secondary,
                        )
                    }
                }
            },
        )
    }

    if (pendingDelete != null) {
        val c = pendingDelete!!
        AppAlertDialog(
            onDismissRequest = { pendingDelete = null },
            confirmButton = {
                CdsDialogButton(
                    "删除",
                    onClick = {
                        pendingDelete = null
                        deleteCab(c.code)
                    },
                    variant = CdsButtonVariant.Danger,
                )
            },
            dismissButton = { CdsDialogButton("取消", onClick = { pendingDelete = null }) },
            title = { Text("删除收藏") },
            text = { Text("从收藏里删除「" + c.name.ifBlank { c.code } + "」？") },
        )
    }

    if (showAddMenu) {
        AppAlertDialog(
            onDismissRequest = { showAddMenu = false },
            confirmButton = { CdsDialogButton("取消", onClick = { showAddMenu = false }) },
            title = { Text("添加外卖柜") },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CdsButton(
                        text = "扫码添加",
                        onClick = {
                            showAddMenu = false
                            scanLauncher.launch(
                                com.schedule.rachelding.ui.scan.ScanContract.Request(
                                    title = "扫外卖柜二维码",
                                    hint = "对准柜机上的二维码",
                                    subHint = "自动识别设备码",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CdsButton(
                        text = "输入设备码添加",
                        onClick = {
                            showAddMenu = false
                            addCodeInput = ""
                            showAddCodeDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        variant = CdsButtonVariant.Secondary,
                    )
                }
            },
        )
    }

    if (showAddCodeDialog) {
        AppAlertDialog(
            onDismissRequest = { showAddCodeDialog = false },
            confirmButton = {
                CdsDialogButton(
                    text = "添加",
                    onClick = {
                        val code = addCodeInput.trim().uppercase()
                        if (code.length < 4) {
                            status = "请输入正确的设备码"
                        } else {
                            showAddCodeDialog = false
                            addCodeInput = ""
                            applyCabinet(code)
                        }
                    },
                    variant = CdsButtonVariant.Primary,
                    enabled = addCodeInput.trim().length >= 4,
                )
            },
            dismissButton = { CdsDialogButton("取消", onClick = { showAddCodeDialog = false }) },
            title = { Text("输入设备码") },
            text = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CdsField(
                        value = addCodeInput,
                        onValueChange = { addCodeInput = it.trim().uppercase() },
                        placeholder = "设备码，如 SYA535E2VJ",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DeviceCodeHint()
                    Text(
                        "在微信打开的柜机页面顶部，柜名后面【】里的就是设备码（上方橙色划线处）。",
                        fontSize = CdsType.caption,
                        color = LockerColors.textTertiary,
                    )
                }
            },
        )
    }

    if (showConsent) {
        AppAlertDialog(
            onDismissRequest = { showConsent = false },
            confirmButton = {
                CdsDialogButton(
                    text = if (consentLeft > 0) "确定（${consentLeft}s）" else "确定",
                    onClick = {
                        showConsent = false
                        openWeChat()
                    },
                    variant = CdsButtonVariant.Primary,
                    enabled = consentLeft <= 0 && !busy,
                )
            },
            dismissButton = { CdsDialogButton("取消", onClick = { showConsent = false }) },
            title = { Text("授权与隐私说明") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "· 点「确定」后会把当前外卖柜链接复制到剪贴板并打开微信，由你在微信里自行打开该链接完成授权。",
                        fontSize = 13.sp, color = LockerColors.textSecondary,
                    )
                    Text(
                        "· 为取得微信授权回调，本应用会临时开启本地 VPN：仅对微信生效、仅路由 cs.guangeiot.com，只读取回调里的授权 code；不代理、不转发其他流量，不收集聊天内容或其他个人数据。",
                        fontSize = 13.sp, color = LockerColors.textSecondary,
                    )
                    Text(
                        "· 授权得到的登录令牌仅保存在本机（Android Keystore 加密），不上传服务器，不写入日志与备份导出。",
                        fontSize = 13.sp, color = LockerColors.textSecondary,
                    )
                    Text(
                        "· 本功能为非官方接入，与柜机运营方无关；请使用本人微信账号操作，因账号、操作或平台风控产生的后果由使用者自行承担。",
                        fontSize = 13.sp, color = LockerColors.textSecondary,
                    )
                    Text(
                        "· 点击「确定」即表示你已阅读并同意以上说明；确定按钮 5 秒后才可点击。",
                        fontSize = 13.sp, color = LockerColors.textSecondary,
                    )
                }
            },
        )
    }
}

// ── 设备展示卡片（可左右滑动） ───────────────────────────────

/**
 * 右上角「更多」圆钮。
 *
 * 默认形态（40dp 圆 + 22dp 图标）就是整页打开时标题行右侧那一颗；
 * 嵌进服务页时按钮挪进柜名卡片右上角，用小一号 + 半透明底（[translucent]）叠在渐变卡上。
 */
@Composable
private fun MoreMenuButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    translucent: Boolean = false,
) {
    Box(
        modifier
            .size(buttonSize)
            .clip(CircleShape)
            .then(if (translucent) Modifier.background(LockerColors.card.copy(alpha = 0.62f)) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CdsIcons.MoreVert,
            contentDescription = "更多",
            tint = LockerColors.textPrimary,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun DevicePagerSection(
    cabinets: List<Cabinet>,
    currentCode: String,
    openProgress: () -> Float,
    loading: Boolean,
    loadingPhase: () -> Float,
    view: View,
    onSelect: (String) -> Unit,
    onOpenPicker: () -> Unit,
    onLongPress: (Cabinet) -> Unit,
    /**
     * 嵌在服务页里：卡片整体缩小（高度 152 → 108dp，字号与插画按比例收），
     * 给下面的「输入取件码」和数字键盘让出高度。
     */
    compact: Boolean = false,
    /** 传入时在卡片右上角内侧画「更多」圆钮（嵌入服务页时用，顶部那一行已不占高度） */
    onMore: (() -> Unit)? = null,
) {
    val initialIndex = remember {
        cabinets.indexOfFirst { it.code == currentCode }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex) { cabinets.size }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { idx ->
            val c = cabinets.getOrNull(idx) ?: return@collect
            if (c.code != currentCode) {
                LockerHaptics.switchCabinet(view)
                onSelect(c.code)
            }
        }
    }
    LaunchedEffect(currentCode, cabinets.size) {
        val idx = cabinets.indexOfFirst { it.code == currentCode }
        if (idx >= 0 && idx != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(idx)
        }
    }

    Column(Modifier.fillMaxWidth()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
            pageSpacing = 12.dp,
        ) { page ->
            val c = cabinets.getOrNull(page) ?: return@HorizontalPager
            val isCurrent = page == pagerState.currentPage
            val offset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                .coerceIn(-1f, 1f)
            if (compact) {
                // 嵌在服务页里：柜名只剩一条 56dp 的横向条，把高度让给下面的取件卡与数字键盘
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .graphicsLayer { translationX = -offset * 10.dp.toPx() }
                        .shadow(8.dp, RoundedCornerShape(20.dp), ambientColor = Color(0x12000000), spotColor = Color(0x12000000))
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(LockerColors.deviceGradStart, LockerColors.deviceGradEnd)))
                        .pointerInput(c.code) {
                            detectTapGestures(
                                onTap = { onOpenPicker() },
                                onLongPress = { onLongPress(c) },
                            )
                        }
                        .padding(start = 14.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = CdsIcons.LocationOn,
                        contentDescription = null,
                        tint = LockerColors.brandAccent,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        c.name.ifBlank { c.code } + " · 当前外卖柜",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LockerColors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = CdsIcons.ExpandMore,
                        contentDescription = "切换外卖柜",
                        tint = LockerColors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    if (onMore != null) {
                        Spacer(Modifier.width(2.dp))
                        MoreMenuButton(
                            onClick = onMore,
                            buttonSize = 30.dp,
                            iconSize = 17.dp,
                            translucent = true,
                        )
                    }
                }
            } else {
            val shape = RoundedCornerShape(26.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (compact) 96.dp else 152.dp)
                    .graphicsLayer { translationX = -offset * 14.dp.toPx() }
                    .shadow(12.dp, shape, ambientColor = Color(0x14000000), spotColor = Color(0x14000000))
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            listOf(LockerColors.deviceGradStart, LockerColors.deviceGradEnd),
                        ),
                    )
                    .pointerInput(c.code) {
                        detectTapGestures(onLongPress = { onLongPress(c) })
                    },
            ) {
                Row(
                    Modifier.fillMaxSize().padding(
                        horizontal = if (compact) 14.dp else 18.dp,
                        vertical = if (compact) 10.dp else 14.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 左侧文字（轻微视差）
                    Column(
                        Modifier
                            .weight(0.54f)
                            .graphicsLayer { translationX = -offset * 22.dp.toPx() },
                        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 3.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = CdsIcons.LocationOn,
                                contentDescription = null,
                                tint = LockerColors.brandAccent,
                                modifier = Modifier.size(if (compact) 13.dp else 15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "当前外卖柜",
                                fontSize = if (compact) 11.sp else 12.sp,
                                color = LockerColors.textSecondary,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { onOpenPicker() },
                        ) {
                            Text(
                                c.name.ifBlank { c.code },
                                fontSize = if (compact) 18.sp else 21.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LockerColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = CdsIcons.ExpandMore,
                                contentDescription = "切换外卖柜",
                                tint = LockerColors.textSecondary,
                                modifier = Modifier.size(if (compact) 18.dp else 22.dp),
                            )
                        }
                        Text(
                            "点击切换 · 长按管理",
                            fontSize = if (compact) 10.sp else 11.sp,
                            color = LockerColors.textTertiary,
                        )
                    }
                    // 右侧 2.5D 插画（反向视差）
                    Box(
                        Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            // compact：右上角让出「更多」圆钮的位置，插画整体往左下收
                            .then(if (compact) Modifier.padding(top = 10.dp, end = 34.dp) else Modifier)
                            .graphicsLayer { translationX = offset * 30.dp.toPx() },
                    ) {
                        LockerIllustration(
                            openProgress = { if (isCurrent) openProgress() else 0f },
                            loading = isCurrent && loading,
                            loadingPhase = { if (isCurrent) loadingPhase() else 0f },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                // 「更多」圆钮：叠在卡片右上角内侧（柜名在左半边，不会被挡）
                if (onMore != null) {
                    MoreMenuButton(
                        onClick = onMore,
                        buttonSize = 32.dp,
                        iconSize = 18.dp,
                        translucent = true,
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp),
                    )
                }
            }
            }
        }

        if (cabinets.size > 1) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = if (compact) 8.dp else 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in cabinets.indices) {
                    val active = i == pagerState.currentPage
                    val w by animateDpAsState(if (active) 18.dp else 6.dp, tween(200), label = "dotW")
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .width(w)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                if (active) LockerColors.brandAccent
                                else LockerColors.textTertiary.copy(alpha = 0.35f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyLockerCard(
    onAdd: () -> Unit,
    /** 嵌在服务页里：卡片缩小（152 → 112dp、图标 28 → 24dp），给下面的授权/取件区让出高度 */
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(if (compact) 112.dp else 152.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(LockerColors.deviceGradStart, LockerColors.deviceGradEnd)))
            .border(0.5.dp, LockerColors.border, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onAdd() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = CdsIcons.Add,
            contentDescription = null,
            tint = LockerColors.brandAccent,
            modifier = Modifier.size(if (compact) 24.dp else 28.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text("添加外卖柜", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = LockerColors.textPrimary)
        Text("扫码或输入设备码", fontSize = 12.sp, color = LockerColors.textSecondary)
    }
}

// ── 取件操作卡片 ────────────────────────────────────────────

@Composable
private fun PickupCard(
    code: String,
    cursor: Int,
    errorMsg: String,
    success: Boolean,
    busy: Boolean,
    shakeKey: Int,
    onBoxClick: (Int) -> Unit,
    onFavoriteClick: () -> Unit,
    onUnlock: () -> Unit,
    /** 嵌在服务页里：标题、数字格、开箱按钮全部收紧，保证不滚也能看见「开箱取件」 */
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(24.dp)
    val shake = remember { Animatable(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(shakeKey) {
        if (shakeKey == 0) return@LaunchedEffect
        val amp = with(density) { 8.dp.toPx() }
        val seq = listOf(-1f, 1f, -0.7f, 0.7f, -0.3f, 0f)
        for (v in seq) {
            shake.snapTo(v * amp)
            delay(36)
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = shake.value }
            .shadow(10.dp, shape, ambientColor = Color(0x0F000000), spotColor = Color(0x0F000000))
            .clip(shape)
            .background(LockerColors.card)
            .padding(horizontal = if (compact) 14.dp else 16.dp, vertical = if (compact) 10.dp else 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "输入取件码",
                fontSize = if (compact) 15.sp else 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = LockerColors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onFavoriteClick() }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CdsIcons.StarBorder,
                    contentDescription = null,
                    tint = LockerColors.brandAccent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(3.dp))
                Text("常用取件码", fontSize = 13.sp, color = LockerColors.brandAccent)
                Icon(
                    imageVector = CdsIcons.AutoMirroredKeyboardArrowRight,
                    contentDescription = null,
                    tint = LockerColors.brandAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(if (compact) 6.dp else 10.dp))

        // 四个数字输入格
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (i in 0 until 4) {
                val ch = code.getOrNull(i)
                val active = !success && !busy && i == cursor.coerceIn(0, 4) && code.length < 4 ||
                    (!success && !busy && cursor == i && code.length == 4)
                val state = when {
                    success -> DigitBoxState.Success
                    errorMsg.isNotBlank() -> DigitBoxState.Error
                    ch != null -> DigitBoxState.Filled
                    active -> DigitBoxState.Active
                    else -> DigitBoxState.Empty
                }
                CodeDigitBox(
                    char = ch,
                    state = state,
                    showCursor = active && ch == null && !busy,
                    onClick = { onBoxClick(i) },
                    modifier = Modifier.weight(1f),
                    compact = compact,
                )
            }
        }
        Spacer(Modifier.height(if (compact) 8.dp else 12.dp))

        val btnState = when {
            success -> UnlockButtonState.Success
            busy -> UnlockButtonState.Loading
            code.length == 4 -> UnlockButtonState.Ready
            else -> UnlockButtonState.Disabled
        }
        UnlockButton(state = btnState, onClick = onUnlock, compact = compact, modifier = Modifier.fillMaxWidth())

        if (success) {
            Spacer(Modifier.height(10.dp))
            Text(
                "开箱成功，请及时取餐",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = LockerColors.success,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        } else if (errorMsg.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                errorMsg,
                fontSize = 13.sp,
                color = LockerColors.error,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private enum class DigitBoxState { Empty, Active, Filled, Error, Success }

@Composable
private fun CodeDigitBox(
    char: Char?,
    state: DigitBoxState,
    showCursor: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(16.dp)
    val bg by animateColorAsState(
        targetValue = when (state) {
            DigitBoxState.Active -> LockerColors.fieldBgActive
            DigitBoxState.Error -> LockerColors.error.copy(alpha = 0.07f).compositeOver(LockerColors.fieldBg)
            DigitBoxState.Success -> LockerColors.success.copy(alpha = 0.12f).compositeOver(LockerColors.fieldBg)
            else -> LockerColors.fieldBg
        },
        animationSpec = tween(160),
        label = "digitBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when (state) {
            DigitBoxState.Active -> LockerColors.brandAccent
            DigitBoxState.Error -> LockerColors.error
            DigitBoxState.Success -> LockerColors.success
            else -> LockerColors.border
        },
        animationSpec = tween(160),
        label = "digitBorder",
    )

    // 数字出现：0.85 → 1.0 放大，透明度低 → 高
    val scale = remember { Animatable(1f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(char) {
        if (char != null) {
            scale.snapTo(0.85f)
            alpha.snapTo(0.35f)
            scale.animateTo(1f, tween(140))
            alpha.animateTo(1f, tween(140))
        }
    }

    Box(
        modifier
            .height(if (compact) 50.dp else 62.dp)
            .clip(shape)
            .background(bg)
            .border(
                width = if (state == DigitBoxState.Active) 1.8.dp else 1.4.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (char == null) {
            if (showCursor) {
                BlinkingCursor()
            } else {
                Box(
                    Modifier
                        .width(14.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(LockerColors.textTertiary.copy(alpha = 0.35f)),
                )
            }
        } else {
            Text(
                text = char.toString(),
                fontSize = if (compact) 26.sp else 32.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (state == DigitBoxState.Success) LockerColors.success else LockerColors.textPrimary,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                },
            )
        }
    }
}

@Composable
private fun BlinkingCursor() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "cursor")
    val a by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(520, easing = FastOutSlowInEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "cursorAlpha",
    )
    Box(
        Modifier
            .width(2.dp)
            .height(26.dp)
            .graphicsLayer { alpha = a }
            .background(LockerColors.brandAccent),
    )
}

private enum class UnlockButtonState { Disabled, Ready, Loading, Success }

@Composable
private fun UnlockButton(
    state: UnlockButtonState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(18.dp)
    val bg by animateColorAsState(
        targetValue = when (state) {
            UnlockButtonState.Disabled -> LockerColors.disabledBtn
            UnlockButtonState.Ready -> LockerColors.brand
            UnlockButtonState.Loading -> LockerColors.brand.copy(alpha = 0.86f)
            UnlockButtonState.Success -> LockerColors.success
        },
        animationSpec = tween(220),
        label = "unlockBg",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && state != UnlockButtonState.Disabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 800f),
        label = "unlockScale",
    )
    // 前景按底色亮度自动取黑/白：深色主题下强调色是近白，再写死白字就白底白字了
    val fg = when (state) {
        UnlockButtonState.Disabled -> LockerColors.textTertiary
        UnlockButtonState.Success -> onColor(LockerColors.success)
        else -> onColor(LockerColors.brand)
    }

    Box(
        modifier
            .height(if (compact) 46.dp else 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = state == UnlockButtonState.Ready,
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state) {
                UnlockButtonState.Loading -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = fg,
                    strokeWidth = 2.dp,
                )
                UnlockButtonState.Success -> Icon(
                    imageVector = CdsIcons.CheckCircle,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(22.dp),
                )
                else -> Icon(
                    imageVector = CdsIcons.LockOpen,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = when (state) {
                    UnlockButtonState.Loading -> "正在开箱"
                    UnlockButtonState.Success -> "开箱成功"
                    else -> "开箱取件"
                },
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
            )
        }
    }
}

/** 取底色上的前景色：底色偏亮给深色字，偏暗给白字（与 AccentOnColor 同口径） */
private fun onColor(bg: Color): Color {
    val luma = 0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue
    return if (luma >= 0.48f) Color(0xFF111317) else Color.White
}

// ── 快捷入口 ────────────────────────────────────────────────

@Composable
private fun MenuItem(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.sp, color = color)
    }
}

@Composable
private fun QuickActionRow(onRecords: () -> Unit, onAdd: () -> Unit, compact: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().height(if (compact) 38.dp else 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuickAction(
            icon = CdsIcons.History,
            label = "取件记录",
            modifier = Modifier.weight(1f),
            onClick = onRecords,
        )
        Box(
            Modifier
                .width(1.dp)
                .height(18.dp)
                .background(LockerColors.divider),
        )
        QuickAction(
            icon = CdsIcons.Add,
            label = "添加柜子",
            modifier = Modifier.weight(1f),
            onClick = onAdd,
        )
    }
}

@Composable
private fun QuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = LockerColors.brandAccent,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = LockerColors.textSecondary,
        )
    }
}

// ── 记录行 / 设备码示意 / 授权步骤 ──────────────────────────

@Composable
private fun RecordRow(r: ReceiveRecord) {
    val statusText = when (r.status) {
        0 -> "未取出"
        1 -> "已取出"
        2 -> "已锁定"
        else -> "状态 ${r.status}"
    }
    val statusColor = when (r.status) {
        0 -> LockerColors.textTertiary
        1 -> LockerColors.textSecondary
        else -> LockerColors.error
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "外卖柜格口 ${r.boxSn.ifBlank { "—" }}",
                    fontSize = 13.sp,
                    color = LockerColors.textPrimary,
                )
                if (r.labelSn.isNotBlank()) {
                    Text(
                        "柜子编号 ${r.labelSn}",
                        fontSize = 11.sp,
                        color = LockerColors.textTertiary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (r.time.isNotBlank()) {
                    Text(
                        r.time,
                        fontSize = 11.sp,
                        color = LockerColors.textTertiary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Text(statusText, fontSize = 13.sp, color = statusColor)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(LockerColors.divider),
        )
    }
}

@Composable
private fun StepLine(text: String, redPart: String) {
    val hi = LockerColors.error
    val annotated = buildAnnotatedString {
        val i = if (redPart.isEmpty()) -1 else text.indexOf(redPart)
        if (i >= 0) {
            append(text.substring(0, i))
            withStyle(SpanStyle(color = hi)) { append(redPart) }
            append(text.substring(i + redPart.length))
        } else {
            append(text)
        }
    }
    Text(annotated, fontSize = 13.sp, color = LockerColors.textSecondary)
}

/** 输入设备码时的示意图：柜名后面【】里的就是设备码（橙色划线） */
@Composable
private fun DeviceCodeHint() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(LockerColors.fieldBg)
            .border(0.5.dp, LockerColors.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF2F6BFF)),
            )
            Spacer(Modifier.width(5.dp))
            Text("天津工业大学东大门1号柜", fontSize = 11.sp, color = LockerColors.textPrimary)
            Text("【SYA535E2VJ】", fontSize = 11.sp, color = LockerColors.textPrimary)
            Spacer(Modifier.weight(1f))
            Text("在线", fontSize = 11.sp, color = Color(0xFF46B45A))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                Modifier
                    .padding(end = 26.dp)
                    .width(86.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFF08A4B)),
            )
        }
    }
}
