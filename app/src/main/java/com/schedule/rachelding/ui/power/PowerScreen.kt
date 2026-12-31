package com.schedule.rachelding.ui.power

import com.schedule.rachelding.ui.theme.AccentOnColor

import androidx.activity.compose.BackHandler
import com.schedule.rachelding.ui.theme.cds.cdsTopHighlight
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsType
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsLayout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.common.CdsDialogButton
import com.schedule.rachelding.ui.theme.cds.CdsButtonVariant
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.PowerApi
import com.schedule.rachelding.data.local.Crypto
import com.schedule.rachelding.data.local.PowerHistoryStore
import com.schedule.rachelding.data.local.PowerPoint
import com.schedule.rachelding.data.local.PowerStore
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.cdsAmbientBreathing
import com.schedule.rachelding.ui.common.cdsCardSheen
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.glass.liquidPress
import com.schedule.rachelding.ui.theme.BrandGreen
import com.schedule.rachelding.ui.theme.CardGlassTint
import com.schedule.rachelding.ui.theme.CardWhite
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.appBackground
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Step {
    Login, Campus, Building, Floor, Room, Detail,
    /** 空调绑定的三级：校区 → 楼栋 → 房间 */
    AirCampus, AirBuilding, AirRoom,
}

/**
 * 电费：余额 + 跳缴费。
 *
 * 绑定是四级下钻（校区 → 楼栋 → 楼层 → 房间），房间取列表里的 id，
 * 不能手填房间号——填 "501" 会命中另一台 MQTT 设备，读数永远是 0。
 */
@Composable
fun PowerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initial by androidx.compose.runtime.produceState<PowerStore.Config?>(null, context) {
        value = withContext(Dispatchers.IO) { PowerStore.load(context) }
    }
    val loadedConfig = initial ?: run {
        Text("正在读取电费设置…", modifier = Modifier.statusBarsPadding().padding(20.dp))
        return
    }
    var config by remember(context) { mutableStateOf(loadedConfig) }
    var step by remember { mutableStateOf(if (config.bound) Step.Detail else Step.Login) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var meter by remember { mutableStateOf<PowerApi.Meter?>(null) }
    var askRebind by remember { mutableStateOf(false) }
    var airCampus by remember { mutableStateOf("") }
    var airBuilding by remember { mutableStateOf("") }
    var airBuildings by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }
    var airRooms by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }
    var selectionJob by remember { mutableStateOf<Job?>(null) }
    var saving by remember { mutableStateOf(false) }

    var account by remember { mutableStateOf(config.account) }
    var password by remember { mutableStateOf("") }
    var campuses by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }
    var buildings by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }
    var floors by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<PowerApi.Node>>(emptyList()) }

    /** 拿 token：本地有就用，没有就现登。 */
    suspend fun token(): String {
        val cfg = PowerStore.load(context)
        if (cfg.token.isNotBlank()) return cfg.token
        // 换包/换 UID 后 Keystore 密钥变了，旧密文解不开会抛 AEADBadTagException。
        // 这里降级成「需要重新输入一次密码」，别让整页炸出来。
        val pwd = Crypto.decryptOrNull(cfg.passwordEnc)
            ?: throw IllegalStateException("电费密码已失效（换包后系统密钥变了），请重新输入一次")
        val session = PowerApi.login(cfg.account, pwd)
        val next = cfg.copy(token = session.token, tokenAt = System.currentTimeMillis())
        PowerStore.save(context, next)
        return session.token
    }

    fun loadMeter() {
        if (loading || step != Step.Detail) return
        loading = true
        error = null
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val cfg = PowerStore.load(context)
                    fun query(tk: String) = PowerApi.meter(
                        tk, cfg.campusId, cfg.buildingId, cfg.floorId, cfg.roomId,
                    )

                    suspend fun attempt(allowRelogin: Boolean): PowerApi.Meter {
                        try {
                            return query(cfg.token.ifBlank { token() })
                        } catch (e: PowerApi.AuthExpired) {
                            // 被网页登录顶掉了（单点），用存的密码静默重登一次
                            if (!allowRelogin) throw e
                            val pwd = Crypto.decryptOrNull(cfg.passwordEnc).orEmpty()
                            if (pwd.isBlank()) throw e
                            val fresh = PowerApi.login(cfg.account, pwd)
                            PowerStore.save(
                                context,
                                cfg.copy(token = fresh.token, tokenAt = System.currentTimeMillis()),
                            )
                            return query(fresh.token)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // 新开普那侧会间歇性吐「参数错误」——同一组 id 换个时刻就能过。
                            // 隔 700ms 再试一次，多数情况第二次就回来了。
                            kotlinx.coroutines.delay(700)
                            return query(cfg.token.ifBlank { token() })
                        }
                    }

                    val m = attempt(true)
                    val sampledAt = System.currentTimeMillis()
                    val lightValue = m.battery.replace(",", "").trim().toDoubleOrNull()
                        ?.takeIf { it.isFinite() } ?: kotlin.error("照明读数无效，已保留上次结果")
                    val base = PowerStore.load(context)
                    check(base.historyId(PowerHistoryStore.LIGHT) == cfg.historyId(PowerHistoryStore.LIGHT)) { "房间已切换，请重新查询" }
                    // 空调是另一套系统，查不到不该把照明这次刷新也带崩
                    val air = if (base.airBound) {
                        runCatching { PowerApi.airBalance(base.airUser, base.airId) }.getOrNull()
                            ?.takeIf { it.replace(",", "").trim().toDoubleOrNull()?.isFinite() == true }
                    } else null
                    val next = base.copy(
                        battery = m.battery,
                        deviceName = m.deviceName,
                        deviceCode = m.deviceCode,
                        airMoney = air ?: base.airMoney,
                        meterAt = sampledAt,
                        airAt = if (air != null) System.currentTimeMillis() else base.airAt,
                    )
                    coroutineContext.ensureActive()
                    check(PowerStore.load(context) == base) { "电费配置已更改，请重新查询" }
                    runCatching { PowerHistoryStore(context, PowerHistoryStore.LIGHT, next).record(lightValue, next.meterAt) }
                    air?.replace(",", "")?.trim()?.toDoubleOrNull()?.let {
                        runCatching { PowerHistoryStore(context, PowerHistoryStore.AIR, next).record(it, next.airAt) }
                    }
                    PowerStore.save(context, next)
                    next to m
                }
            }
            outcome.onSuccess { (cfg, m) ->
                config = cfg
                meter = m
                error = null
                step = Step.Detail
            }.onFailure { e ->
                error = e.message ?: e.javaClass.simpleName
            }
            loading = false
        }
    }

    // 选择过程只改内存草稿。选好房间再一次写入，返回、空列表或网络失败都保留原绑定。
    fun <T> loadSelection(read: () -> T, success: (T) -> Unit) {
        if (loading) return
        loading = true
        error = null
        selectionJob = scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { read() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loading = false
                error = e.message ?: "读取失败，请重试"
                return@launch
            }
            loading = false
            success(result)
        }
    }

    fun saveBinding(next: PowerStore.Config) {
        if (loading) return
        saving = true
        loading = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { PowerStore.save(context, next) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "无法保存电费绑定，请重试"
                return@launch
            } finally {
                saving = false
                loading = false
            }
            config = next
            meter = null
            step = Step.Detail
            loadMeter()
        }
    }

    fun choices(nodes: List<PowerApi.Node>, label: String): List<PowerApi.Node> {
        val valid = nodes.filter {
            it.name.isNotBlank() && it.name != "null" && it.value.isNotBlank() && it.value != "null"
        }
            .distinctBy { it.value }
        check(valid.isNotEmpty()) { "没有可选的$label，请重试或重新登录" }
        return valid
    }

    fun pickAirCampus(campus: String) {
        loadSelection({
            choices(PowerApi.airBuildings(campus).map { PowerApi.Node(it, it) }, "宿舍楼")
        }) { list ->
            airCampus = campus
            airBuildings = list
            step = Step.AirBuilding
        }
    }

    fun pickAirBuilding(building: String) {
        val campus = airCampus
        loadSelection({
            choices(PowerApi.airRooms(campus, building).map { PowerApi.Node(it, it) }, "房间")
        }) { list ->
            airBuilding = building
            airRooms = list
            step = Step.AirRoom
        }
    }

    fun pickAirRoom(number: String) {
        val campus = airCampus
        val building = airBuilding
        loadSelection({ PowerApi.airBind(campus, building, number) }) { (user, id) ->
            saveBinding(config.copy(airUser = user, airId = id, airMoney = "", airAt = 0L))
        }
    }

    fun pickCampus(node: PowerApi.Node) {
        val draft = config
        loadSelection({ choices(PowerApi.buildings(draft.token, node.value), "楼栋") }) { list ->
            config = draft.copy(
                campusId = node.value, campusName = node.name,
                buildingId = "", buildingName = "", floorId = "", floorName = "", roomId = "", roomName = "",
                battery = "", meterAt = 0L, deviceCode = "", deviceName = "",
            )
            buildings = list
            step = Step.Building
        }
    }

    fun pickBuilding(node: PowerApi.Node) {
        val draft = config
        loadSelection({ choices(PowerApi.floors(draft.token, draft.campusId, node.value), "楼层") }) { list ->
            config = draft.copy(
                buildingId = node.value, buildingName = node.name,
                floorId = "", floorName = "", roomId = "", roomName = "",
            )
            floors = list
            step = Step.Floor
        }
    }

    fun pickFloor(node: PowerApi.Node) {
        val draft = config
        loadSelection({
            choices(PowerApi.rooms(draft.token, draft.campusId, draft.buildingId, node.value), "房间")
        }) { list ->
            config = draft.copy(floorId = node.value, floorName = node.name, roomId = "", roomName = "")
            rooms = list
            step = Step.Room
        }
    }

    fun pickRoom(node: PowerApi.Node) {
        saveBinding(config.copy(roomId = node.value, roomName = node.name))
    }

    fun doLogin() {
        val submittedAccount = account
        val submittedPassword = password
        if (submittedAccount.isBlank() || submittedPassword.isBlank()) {
            error = "学号和密码都要填"
            return
        }
        loadSelection({
            val session = PowerApi.login(submittedAccount, submittedPassword)
            val list = choices(PowerApi.campuses(session.token), "校区")
            val previous = PowerStore.load(context).takeIf { it.account == submittedAccount } ?: PowerStore.Config()
            previous.copy(
                account = submittedAccount,
                passwordEnc = Crypto.encrypt(submittedPassword),
                token = session.token,
                tokenAt = System.currentTimeMillis(),
            ) to list
        }) { (draft, list) ->
            password = ""
            config = draft
            campuses = list
            step = Step.Campus
            list.singleOrNull()?.let { pickCampus(it) }
        }
    }

    /** 详情态第一次进来直接查一次读数。 */
    LaunchedEffect(Unit) {
        if (step == Step.Detail && meter == null && config.bound) {
            meter = config.battery.takeIf { it.isNotBlank() }?.let {
                PowerApi.Meter(it, config.deviceName, config.deviceCode, config.roomId)
            }
            loadMeter()
        }
    }

    fun goBack() {
        if (saving) return
        selectionJob?.cancel()
        selectionJob = null
        error = null
        if (step != Step.Detail) loading = false
        when (step) {
            Step.AirRoom -> step = Step.AirBuilding
            Step.AirBuilding -> step = Step.AirCampus
            Step.AirCampus -> step = Step.Detail
            Step.Detail, Step.Login -> onBack()
            Step.Room -> step = Step.Floor
            Step.Floor -> step = Step.Building
            Step.Building -> step = if (campuses.size > 1) Step.Campus else Step.Login
            Step.Campus -> step = Step.Login
        }
    }
    BackHandler { goBack() }

    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            // 这一页是盖在课表上的浮层。空白处不消费事件的话，
            // 手指会落到下面的课程格子上——点空白就等于点课。
            // 挂一个无涟漪的 clickable 把整页的空白兜住，子元素的点击不受影响。
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {}
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = CdsSpace.sm, end = CdsSpace.md, top = CdsSpace.xs, bottom = CdsSpace.hairline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(CdsRadius.xl))
                    .liquidPress(pressedScale = 0.985f) { goBack() },
                contentAlignment = Alignment.Center,
            ) { Icon(CdsIcons.ArrowBack, "返回", tint = InkDark, modifier = Modifier.size(21.dp)) }

            Text(
                "电费",
                modifier = Modifier
                    .weight(1f)
                    .padding(start = CdsSpace.sm),
                fontSize = CdsType.titleLg,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )

            if (step == Step.Detail) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(CdsRadius.xl))
                        .liquidPress(pressedScale = 0.985f) { if (!loading) loadMeter() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = InkMid)
                    } else {
                        Icon(CdsIcons.Refresh, "刷新", tint = InkMid, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val w = if (CdsReduceMotion.enabled) 0 else 28
                (slideInHorizontally(CdsMotion.base()) { if (forward) it / 3 else -it / 3 } + fadeIn(CdsMotion.base())) togetherWith
                    (slideOutHorizontally(CdsMotion.snap()) { if (forward) -it / 6 else it / 6 } + fadeOut(CdsMotion.snap()))
            },
            label = "powerStep",
        ) { current ->
            when (current) {
                Step.Login -> LoginPane(
                    account = account,
                    password = password,
                    loading = loading,
                    error = error,
                    onAccount = { account = it.trim() },
                    onPassword = { password = it },
                    onSubmit = { if (step == current) doLogin() },
                )
                Step.Campus -> PickerPane(
                    title = "选校区",
                    breadcrumb = "照明电费 · 绑定",
                    items = campuses,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickCampus(it) },
                )
                Step.Building -> PickerPane(
                    title = "选楼栋",
                    breadcrumb = config.campusName,
                    items = buildings,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickBuilding(it) },
                )
                Step.Floor -> PickerPane(
                    title = "选楼层",
                    breadcrumb = listOf(config.campusName, config.buildingName)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    items = floors,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickFloor(it) },
                )
                Step.Room -> PickerPane(
                    title = "选房间",
                    breadcrumb = listOf(config.buildingName, config.floorName)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    items = rooms,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickRoom(it) },
                )
                Step.AirCampus -> PickerPane(
                    title = "选校区",
                    breadcrumb = "空调电费 · 绑定",
                    items = PowerApi.AIR_CAMPUSES.map { PowerApi.Node(it, it) },
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickAirCampus(it.value) },
                )
                Step.AirBuilding -> PickerPane(
                    title = "选宿舍楼",
                    breadcrumb = airCampus,
                    items = airBuildings,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickAirBuilding(it.value) },
                )
                Step.AirRoom -> PickerPane(
                    title = "选房间",
                    breadcrumb = "$airCampus $airBuilding",
                    items = airRooms,
                    loading = loading,
                    error = error,
                    onPick = { if (step == current) pickAirRoom(it.value) },
                )
                Step.Detail -> DetailPane(
                    config = config,
                    meter = meter,
                    loading = loading,
                    error = error,
                    onRebind = { if (step == current && !loading) askRebind = true },
                    onRefresh = { if (!loading) loadMeter() },
                    onAirBind = {
                        if (step == current && !loading) {
                            error = null
                            step = Step.AirCampus
                        }
                    },
                    onAirRecharge = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(
                                        PowerApi.airRechargeUrl(config.airUser, config.airId)
                                    ),
                                )
                            )
                        }
                    },
                )
            }
        }
    }

    // 重新配置：先问清是照明还是空调，两个是完全不同的系统
    if (askRebind) {
        com.schedule.rachelding.ui.common.AppAlertDialog(
            onDismissRequest = { askRebind = false },
            title = { Text("重新配置") },
            text = { Text("要重新配置哪一项？", fontSize = CdsType.body, color = InkMid) },
            confirmButton = {
                CdsDialogButton(
                    text = "照明电费",
                    variant = CdsButtonVariant.Primary,
                    onClick = {
                        askRebind = false
                        error = null
                        step = Step.Login
                    },
                )
            },
            dismissButton = {
                CdsDialogButton(
                    text = "空调电费",
                    onClick = {
                        askRebind = false
                        error = null
                        step = Step.AirCampus
                    },
                )
            },
        )
    }
}

@Composable
private fun LoginPane(
    account: String,
    password: String,
    loading: Boolean,
    error: String?,
    onAccount: (String) -> Unit,
    onPassword: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(Modifier.padding(horizontal = CdsLayout.gutter)) {
        Spacer(Modifier.height(CdsSpace.sm))
        Text(
            "用校园卡平台的学号密码登录，\n一次绑定，之后自动续期。",
            fontSize = CdsType.body,
            color = InkGray,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(CdsSpace.xl))
        OutlinedTextField(
            value = account,
            onValueChange = onAccount,
            enabled = !loading,
            label = { Text("学号") },
            singleLine = true,
            shape = RoundedCornerShape(CdsRadius.xl),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(CdsSpace.md))
        OutlinedTextField(
            value = password,
            onValueChange = onPassword,
            enabled = !loading,
            label = { Text("密码") },
            singleLine = true,
            shape = RoundedCornerShape(CdsRadius.xl),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(CdsSpace.xl))
        PrimaryButton("继续", loading) { onSubmit() }
        error?.let {
            Spacer(Modifier.height(CdsSpace.md))
            Text(it, fontSize = CdsType.bodySm, color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun PickerPane(
    title: String,
    breadcrumb: String,
    items: List<PowerApi.Node>,
    loading: Boolean,
    error: String?,
    onPick: (PowerApi.Node) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, fontSize = CdsType.body, fontWeight = FontWeight.Medium, color = InkDark)
            if (breadcrumb.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text(breadcrumb, fontSize = CdsType.bodySm, color = InkGray, maxLines = 1)
            }
        }

        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(22.dp), strokeWidth = 2.dp, color = InkMid)
        } else if (error != null) {
            Text(error, modifier = Modifier.padding(horizontal = CdsSpace.xl, vertical = CdsSpace.sm),
                fontSize = CdsType.bodySm, color = CdsRole.danger)
        }
        when {
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("没有数据，请返回重试", fontSize = CdsType.body, color = InkGray)
            }
            else -> LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = CdsSpace.lg),
                verticalArrangement = Arrangement.spacedBy(CdsSpace.hairline),
            ) {
                itemsIndexed(items, key = { _, n -> n.value }) { index, node ->
                    NodeRow(node = node, index = index, enabled = !loading, onClick = { onPick(node) })
                }
                item { Spacer(Modifier.height(28.dp)) }
            }
        }
    }
}

@Composable
private fun NodeRow(node: PowerApi.Node, index: Int, enabled: Boolean, onClick: () -> Unit) {
    // 错峰入场：每行晚 30ms，最多压到 300ms，长列表不会拖尾
    val appear = remember(node.value) { Animatable(if (CdsReduceMotion.enabled) 1f else 0f) }
    LaunchedEffect(node.value) {
        if (CdsReduceMotion.enabled) {
            appear.snapTo(1f)
        } else {
            delay((index.coerceAtMost(10) * 30).toLong())
            appear.animateTo(1f, tween(CdsMotion.durBase, easing = CdsMotion.EaseOut))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 14f
            }
            .clip(RoundedCornerShape(CdsRadius.xl))
            .liquidPress(enabled = enabled, pressedScale = 0.985f) { onClick() }
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(node.name, fontSize = CdsType.title, color = InkDark, modifier = Modifier.weight(1f))
        Icon(
            CdsIcons.ChevronRight,
            null,
            tint = InkGray,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DetailPane(
    config: PowerStore.Config,
    meter: PowerApi.Meter?,
    loading: Boolean,
    error: String?,
    onRebind: () -> Unit,
    onRefresh: () -> Unit,
    onAirBind: () -> Unit,
    onAirRecharge: () -> Unit,
) {
    // 卡片入场：0.96 → 1 + 淡入，200ms ease-out
    val appear = remember { Animatable(if (CdsReduceMotion.enabled) 1f else 0.96f) }
    val fade = remember { Animatable(if (CdsReduceMotion.enabled) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!CdsReduceMotion.enabled) {
            appear.animateTo(1f, tween(CdsMotion.durBase, easing = CdsMotion.EaseOut))
            fade.animateTo(1f, tween(CdsMotion.durBase, easing = CdsMotion.EaseOut))
        }
    }

    val batteryText = meter?.battery ?: config.battery.ifBlank { "—" }
    val batteryValue = batteryText.replace(",", "").trim().toDoubleOrNull()
    val low = batteryValue != null && batteryValue < 10.0

    // ② 采样：两套系统各写各的文件（照明=度，空调=元），一天只留最后一条。
    val historyCtx = androidx.compose.ui.platform.LocalContext.current
    var lightHistory by remember { mutableStateOf<List<PowerPoint>>(emptyList()) }
    var lightLeft by remember { mutableStateOf<Double?>(null) }
    var airHistory by remember { mutableStateOf<List<PowerPoint>>(emptyList()) }
    var airLeft by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(config.meterAt, config.airAt, config.historyId(PowerHistoryStore.LIGHT), config.historyId(PowerHistoryStore.AIR)) {
        val (light, air) = withContext(Dispatchers.IO) {
            fun history(series: String) = PowerHistoryStore(historyCtx, series, config).run { load().let { it to daysLeft(it) } }
            history(PowerHistoryStore.LIGHT) to history(PowerHistoryStore.AIR)
        }
        lightHistory = light.first
        lightLeft = light.second
        airHistory = air.first
        airLeft = air.second
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = CdsLayout.cardPaddingLg),
    ) {
        Spacer(Modifier.height(CdsSpace.sm))

        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = appear.value
                    scaleY = appear.value
                    alpha = fade.value
                }
                .clip(RoundedCornerShape(CdsRadius.composer))
                .background(CardGlassTint)
                .cdsAmbientBreathing(active = low, tint = com.schedule.rachelding.ui.theme.cds.CdsRole.danger)
                .cdsCardSheen(triggerKey = config.meterAt.takeIf { it > 0L })
                .cdsTopSpecular()
                .padding(horizontal = CdsSpace.xl, vertical = CdsSpace.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    config.place.ifBlank { "我的宿舍" },
                    fontSize = CdsType.body,
                    color = InkGray,
                    modifier = Modifier.weight(1f),
                )
                if (low) {
                    Text(
                        "余额偏低",
                        fontSize = CdsType.caption,
                        color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger,
                        modifier = Modifier
                            .clip(RoundedCornerShape(CdsRadius.lg))
                            .background(com.schedule.rachelding.ui.theme.cds.CdsRole.danger.copy(alpha = 0.08f))
                            .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.hairline),
                    )
                }
            }

            Spacer(Modifier.height(CdsSpace.lg))

            Row(verticalAlignment = Alignment.Bottom) {
                CdsRollingText(
                    text = batteryText,
                    style = androidx.compose.ui.text.TextStyle(
                        fontFeatureSettings = "tnum",
                        fontSize = CdsType.numXl,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        letterSpacing = (-1.5).sp,
                    ),
                )
                Text(
                    "度",
                    fontSize = CdsType.body,
                    color = InkGray,
                    modifier = Modifier.padding(start = CdsSpace.sm, bottom = CdsSpace.md),
                )
            }

            Spacer(Modifier.height(CdsSpace.xl))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Hairline),
            )
            Spacer(Modifier.height(CdsSpace.lg))

            Text(
                meter?.deviceName?.takeIf { it.isNotBlank() }
                    ?: config.deviceName.ifBlank { "电表" },
                fontSize = CdsType.body,
                color = InkMid,
            )
            Spacer(Modifier.height(CdsSpace.xs))
            Text(
                meter?.deviceCode?.takeIf { it.isNotBlank() }
                    ?: config.deviceCode.ifBlank { "—" },
                fontSize = CdsType.caption,
                color = InkGray,
            )

            Spacer(Modifier.height(20.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        loading -> "正在读取…"
                        config.meterAt > 0 -> "更新于 " + SimpleDateFormat(
                            "HH:mm", Locale.CHINA,
                        ).format(Date(config.meterAt))
                        else -> "还没读到"
                    },
                    fontSize = CdsType.caption,
                    color = InkGray,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (loading) "读取中" else "刷新",
                    fontSize = CdsType.caption,
                    color = if (loading) InkGray else BrandGreen,
                    modifier = Modifier
                        .clip(RoundedCornerShape(CdsRadius.lg))
                        .liquidPress(enabled = !loading, pressedScale = 0.985f) { onRefresh() }
                        .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
                )
            }
        }

        // ── 照明余额曲线：30 天。跌破 10 度的段转红，往上跳的点是充值 ──
        Spacer(Modifier.height(CdsSpace.md))
        PowerTrendCard(
            label = "近 30 天",
            unit = "度",
            points = lightHistory,
            decimals = 1,
            lowThreshold = 10.0,
            rechargeJump = 0.4,
            daysLeft = lightLeft,
            modifier = Modifier.graphicsLayer { alpha = fade.value },
        )

        // ── 空调电费：另一套系统（hfopte 智能用电），单位是元不是度，
        //    所以不做成第二张大卡，压成一行式，层级让给上面的照明。
        Spacer(Modifier.height(CdsSpace.md))
        Row(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = fade.value }
                .clip(RoundedCornerShape(CdsRadius.composer))
                .background(CardWhite).cdsTopHighlight()
                .padding(horizontal = CdsLayout.cardPaddingLg, vertical = CdsLayout.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 数字这块点一下 = 刷新余额，别跟「充值」抢同一个手势
            Column(
                Modifier
                    .weight(1f)
                    .liquidPress(pressedScale = 0.99f) { onRefresh() },
            ) {
                val airLabel = when {
                    !config.airBound -> "空调"
                    config.airAt <= 0L -> "空调 · 暂无有效采样时间"
                    else -> "空调 · 上次更新 " + SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA).format(Date(config.airAt))
                }
                Text(airLabel, fontSize = CdsType.bodySm, color = InkGray)
                Spacer(Modifier.height(CdsSpace.sm))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        if (config.airBound) config.airMoney.ifBlank { "—" } else "未绑定",
                        style = androidx.compose.ui.text.TextStyle(
                            fontFeatureSettings = "tnum",
                            fontSize = if (config.airBound) 26.sp else 15.sp,
                            fontWeight = if (config.airBound) FontWeight.Bold else FontWeight.Medium,
                            color = if (config.airBound) InkDark else InkGray,
                        ),
                    )
                    if (config.airBound) {
                        Text(
                            "元",
                            fontSize = CdsType.bodySm,
                            color = InkGray,
                            modifier = Modifier.padding(start = CdsSpace.xs, bottom = CdsSpace.xs),
                        )
                    }
                }
            }
            Text(
                if (config.airBound) "充值" else "绑定",
                fontSize = CdsType.bodySm,
                color = BrandGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(CdsRadius.lg))
                    .liquidPress(pressedScale = 0.985f) {
                        if (config.airBound) onAirRecharge() else onAirBind()
                    }
                    .padding(horizontal = CdsSpace.sm, vertical = CdsSpace.xs),
            )
            Icon(
                CdsIcons.ChevronRight,
                null,
                tint = InkGray,
                modifier = Modifier
                    .padding(start = CdsSpace.hairline)
                    .size(16.dp),
            )
        }

        // 空调的曲线压在下面一层：矮一半、字号小一档，不跟照明抢视线
        if (config.airBound) {
            Spacer(Modifier.height(CdsSpace.md))
            PowerTrendCard(
                label = "空调 · 近 30 天",
                unit = "元",
                points = airHistory,
                decimals = 2,
                lowThreshold = 5.0,
                rechargeJump = 1.0,
                daysLeft = airLeft,
                compact = true,
                modifier = Modifier.graphicsLayer { alpha = fade.value },
            )
        }

        error?.let {
            Spacer(Modifier.height(CdsSpace.md))
            Text(
                it,
                fontSize = CdsType.bodySm,
                color = com.schedule.rachelding.ui.theme.cds.CdsRole.danger,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = CdsSpace.xs),
            )
        }

        Spacer(Modifier.height(CdsSpace.lg))

        Text(
            "重新配置",
            fontSize = CdsType.bodySm,
            color = InkGray,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(CdsRadius.panel))
                .liquidPress(enabled = !loading, pressedScale = 0.985f) { onRebind() }
                .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun PrimaryButton(text: String, loading: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(CdsRadius.xxl))
            .background(BrandGreen)
            .liquidPress(enabled = !loading, pressedScale = 0.985f) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = AccentOnColor, strokeWidth = 2.dp)
        } else {
            Text(text, fontSize = CdsType.title, fontWeight = FontWeight.SemiBold, color = AccentOnColor)
        }
    }
}
