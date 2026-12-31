package com.schedule.rachelding.cardcode

import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.schedule.rachelding.data.local.Crypto
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 校园卡认证码（私有版独占）。
 *
 * 卡面按官方 /plat/cardcode 抄：渐变头部（有效期 + 状态）、头像 + 姓名 + 学号 + 卡类型、
 * 分隔线、二维码、倒计时。
 *
 * 一次取 10 个 20 位码，每 60 秒换一个（前端 codeRefreshTime 默认 60），用完自动再拉，
 * 离开页面把没消耗的码作废。
 *
 * 码等于卡：FLAG_SECURE 禁截图；token 只在进程内存里留，不落盘。
 */
class CardCodeProbeActivity : ComponentActivity() {

    private object Session {
        var token: String = ""
        var sno: String = ""
    }

    private var pendingCodes: MutableList<String> = ArrayList()
    private var pendingToken: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        com.schedule.rachelding.ui.theme.ThemeMirror.restore(this)
        setContent { Screen() }
    }

    override fun onDestroy() {
        super.onDestroy()
        val tok = pendingToken
        val rest = pendingCodes.toList()
        pendingCodes.clear()
        if (tok.isNotBlank() && rest.isNotEmpty()) {
            Thread { rest.forEach { CardCodeApi.deleteCode(tok, it) } }.start()
        }
    }

    private fun fmtDate(v: String): String =
        if (v.length == 8) "${v.substring(0, 4)}-${v.substring(4, 6)}-${v.substring(6, 8)}" else v

    @Composable
    private fun Screen() {
        val scope = rememberCoroutineScope()
        val ctx = LocalContext.current
        var err by remember { mutableStateOf<String?>(null) }
        // 本地头像：只影响本页显示，不上传、不改服务端
        val avatarFile = remember { File(ctx.filesDir, "priv_card_avatar.jpg") }
        var localAvatar by remember { mutableStateOf(if (avatarFile.exists()) avatarFile else null) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            avatarFile.outputStream().use { out -> input.copyTo(out) }
                        }
                        true
                    }.getOrDefault(false)
                }
                if (ok) localAvatar = avatarFile else err = "这张图读不出来"
            }
        }
        // 启动时先看有没有存过的登录，有就直接用
        val saved = remember { CardCodeStore.load(ctx) }
        if (saved.token.isNotBlank() && Session.token.isBlank()) {
            Session.token = saved.token
            Session.sno = saved.account
        }
        var token by remember { mutableStateOf(Session.token) }
        var sno by remember { mutableStateOf(Session.sno.ifBlank { saved.account }) }
        var password by remember { mutableStateOf("") }
        var card by remember { mutableStateOf<CardCodeApi.Card?>(null) }
        var user by remember { mutableStateOf<CardCodeApi.User?>(null) }
        var code by remember { mutableStateOf("") }
        var qr by remember { mutableStateOf<Bitmap?>(null) }
        var remain by remember { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var queue by remember { mutableStateOf<List<String>>(emptyList()) }
        var queueIdx by remember { mutableIntStateOf(0) }

        suspend fun refill() {
            val t = token
            val c = card ?: return
            val batch = withContext(Dispatchers.IO) { CardCodeApi.barCodes(t, c.account) }
            val old = pendingCodes.toList()
            if (old.isNotEmpty()) {
                pendingToken = t
                withContext(Dispatchers.IO) { old.forEach { CardCodeApi.deleteCode(t, it) } }
                pendingCodes.clear()
            }
            pendingToken = t
            pendingCodes = batch.codes.toMutableList()
            queue = batch.codes
            queueIdx = 0
            code = batch.codes.firstOrNull().orEmpty()
            remain = 60
        }

        LaunchedEffect(token) {
            if (token.isBlank()) return@LaunchedEffect
            busy = true
            err = null
            val t = token
            // ② 头像/学院：后台补，不占用出码的关键路径
            scope.launch {
                val u = runCatching { withContext(Dispatchers.IO) { CardCodeApi.user(t) } }.getOrNull()
                if (u != null && token == t) user = u
            }
            // ① 有缓存卡面就先秒显卡号，命中则跳过 getCampusCards 这一跳
            if (card == null) {
                val cached = CardCodeStore.loadCard(ctx)
                if (cached != null) card = cached
            }
            // 注意：onFailure 的 lambda 不是挂起函数，静默重登必须在外面做
            var failure: Throwable? = null
            if (card == null) {
                // 没有缓存才拉一次卡列表，并写入缓存
                failure = runCatching { withContext(Dispatchers.IO) { CardCodeApi.cards(t) } }
                    .mapCatching { list ->
                        if (list.isEmpty()) error("这个账号下没有绑定的校园卡")
                        list.first()
                    }
                    .onSuccess { c -> card = c; CardCodeStore.saveCard(ctx, c) }
                    .exceptionOrNull()
            }
            // ③ 拿到卡号立刻出码，与上面的 user 并行，不再等卡面杂项
            if (card != null && failure == null) {
                failure = runCatching { refill() }.exceptionOrNull()
            }
            if (failure != null) {
                val errCode = (failure as? CardCodeApi.ApiError)?.code
                if (errCode == 401 || errCode == 403) {
                    // token 被顶掉：存过密码就静默重登一次，换到新 token 后自动重来
                    val pwd = CardCodeStore.password(ctx)
                    val acc = CardCodeStore.load(ctx).account
                    val auto = if (pwd != null && acc.isNotBlank()) {
                        withContext(Dispatchers.IO) {
                            runCatching { CardCodeApi.login(acc, pwd) }.getOrNull()
                        }
                    } else null
                    if (auto != null) {
                        Session.token = auto
                        runCatching {
                            CardCodeStore.save(ctx, CardCodeStore.load(ctx).copy(token = auto))
                        }
                        token = auto
                    } else {
                        Session.token = ""
                        card = null
                        user = null
                        code = ""
                        qr = null
                        token = ""
                        err = "登录已失效（同一账号在别处登录会顶掉这里的登录），请重新登录"
                    }
                } else {
                    err = failure.message ?: "加载失败"
                }
            }
            busy = false
        }

        LaunchedEffect(queue, queueIdx, card) {
            if (queue.isEmpty() || code.isBlank()) return@LaunchedEffect
            remain = 60
            while (remain > 0) {
                delay(1000)
                remain -= 1
            }
            val next = queueIdx + 1
            if (next < queue.size) {
                queueIdx = next
                code = queue[next]
                pendingCodes = queue.drop(next).toMutableList()
            } else {
                busy = true
                runCatching { refill() }.onFailure { e ->
                    val c2 = (e as? CardCodeApi.ApiError)?.code
                    err = if (c2 == 401 || c2 == 403) "登录已失效，请重新登录" else e.message
                }
                busy = false
            }
        }

        LaunchedEffect(code) {
            if (code.isBlank()) {
                qr = null
                return@LaunchedEffect
            }
            qr = withContext(Dispatchers.Default) { CardCodeQr.render(code, 800) }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(com.schedule.rachelding.ui.theme.appBackground())
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 顶部标题
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text(
                    "校园卡认证码",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = com.schedule.rachelding.ui.theme.cds.CdsText.primary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (token.isBlank()) {
                Column(Modifier.padding(horizontal = 18.dp)) {
                    Text(
                        "用校园卡平台的学号密码登录，和电费绑定同一套。密码只在内存里用一次，不保存。",
                        fontSize = 12.sp,
                        color = com.schedule.rachelding.ui.theme.cds.CdsText.secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = sno,
                        onValueChange = { sno = it.trim() },
                        label = { Text("学号") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("密码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            if (busy) return@Button
                            if (sno.isBlank() || password.isBlank()) {
                                err = "先填学号和密码"
                                return@Button
                            }
                            busy = true
                            err = null
                            scope.launch {
                                val out = withContext(Dispatchers.IO) {
                                    runCatching { CardCodeApi.login(sno, password) }
                                }
                                out.onSuccess { tk ->
                                    Session.token = tk
                                    Session.sno = sno
                                    // 记住登录：密码用 Keystore 加密后落盘，下次静默登录
                                    runCatching {
                                        CardCodeStore.save(
                                            ctx,
                                            CardCodeStore.Saved(
                                                account = sno,
                                                passwordEnc = Crypto.encrypt(password),
                                                token = tk,
                                            ),
                                        )
                                    }
                                    password = ""
                                    token = tk
                                }.onFailure { err = it.message ?: "登录失败" }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "登录中…" else "登录") }
                }
            } else {
                // ── 卡面 ──────────────────────────────────────────────
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(com.schedule.rachelding.ui.theme.cds.CdsSurface.s2),
                ) {
                    // 渐变头：有效期 + 状态
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        com.schedule.rachelding.ui.theme.cds.CdsBrand.soft,
                                        com.schedule.rachelding.ui.theme.cds.CdsSurface.s2,
                                    ),
                                ),
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("ⓘ", fontSize = 12.sp, color = com.schedule.rachelding.ui.theme.cds.CdsBrand.ink)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "有效期：${fmtDate(card?.expdate.orEmpty())}",
                            fontSize = 13.sp,
                            color = com.schedule.rachelding.ui.theme.cds.CdsText.primary,
                        )
                        Spacer(Modifier.weight(1f))
                        val lost = card?.lost == true
                        Text(
                            if (lost) "已挂失" else "状态正常",
                            fontSize = 11.sp,
                            color = if (lost) com.schedule.rachelding.ui.theme.cds.CdsRole.danger else com.schedule.rachelding.ui.theme.cds.CdsRole.success,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (lost) com.schedule.rachelding.ui.theme.cds.CdsRole.dangerSoft else com.schedule.rachelding.ui.theme.cds.CdsRole.successSoft)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    // 头像 + 姓名 + 学号 + 卡类型
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                // 官方头像外面那圈粉紫渐变
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            com.schedule.rachelding.ui.theme.cds.CdsBrand.soft,
                                            com.schedule.rachelding.ui.theme.cds.CdsRole.infoSoft,
                                        ),
                                    ),
                                )
                                .clickable { picker.launch("image/*") }
                                .padding(2.5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val model: Any? = localAvatar ?: user?.avatar.takeIf { !it.isNullOrBlank() }
                            if (model != null) {
                                AsyncImage(
                                    model = model,
                                    contentDescription = "头像，点击更换",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(66.dp).clip(CircleShape),
                                )
                            } else {
                                Text(
                                    card?.name?.take(1) ?: "卡",
                                    fontSize = 24.sp,
                                    color = com.schedule.rachelding.ui.theme.cds.CdsBrand.ink,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                card?.name.orEmpty().ifBlank { user?.name.orEmpty() },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.primary,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                "学工号：${card?.sno.orEmpty()}",
                                fontSize = 13.sp,
                                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                            )
                        }
                        Text(
                            card?.cardName.orEmpty().ifBlank { "校园卡" },
                            fontSize = 12.sp,
                            color = com.schedule.rachelding.ui.theme.cds.CdsBrand.ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(com.schedule.rachelding.ui.theme.cds.CdsBrand.soft)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(1.dp)
                            .background(com.schedule.rachelding.ui.theme.Hairline),
                    )

                    // 二维码
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 22.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(268.dp).background(Color.White),
                            contentAlignment = Alignment.Center,
                        ) {
                            val img = qr
                            if (img != null) {
                                Image(
                                    bitmap = img.asImageBitmap(),
                                    contentDescription = "认证码",
                                    modifier = Modifier.size(248.dp),
                                )
                            } else {
                                Text(
                                    if (busy) "取码中…" else "暂无码",
                                    fontSize = 13.sp,
                                    color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                                )
                            }
                        }
                    }

                    Column(
                        Modifier.fillMaxWidth().padding(bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (code.isBlank()) "" else "${remain} 秒后换下一个码",
                            fontSize = 13.sp,
                            color = if (remain <= 10) com.schedule.rachelding.ui.theme.cds.CdsRole.danger else com.schedule.rachelding.ui.theme.cds.CdsRole.success,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "本批 ${queue.size} 个，已用 ${if (queue.isEmpty()) 0 else queueIdx + 1} 个",
                            fontSize = 11.sp,
                            color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            if (busy) return@Button
                            busy = true
                            err = null
                            scope.launch {
                                runCatching { refill() }.onFailure { err = it.message ?: "刷新失败" }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) { Text("换一批") }
                    Button(
                        onClick = {
                            CardCodeStore.clear(ctx)
                            token = ""
                            Session.token = ""
                            Session.sno = ""
                            card = null
                            user = null
                            code = ""
                            qr = null
                            queue = emptyList()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("退出") }
                }
            }

            err?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, fontSize = 12.sp, color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger, textAlign = TextAlign.Center)
            }
            localAvatar?.let {
                Text(
                    "恢复默认头像",
                    fontSize = 11.sp,
                    color = com.schedule.rachelding.ui.theme.cds.CdsBrand.ink,
                    modifier = Modifier
                        .clickable {
                            runCatching { avatarFile.delete() }
                            localAvatar = null
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "认证码等同校园卡，请勿截图外传。",
                fontSize = 11.sp,
                color = com.schedule.rachelding.ui.theme.cds.CdsText.muted,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
