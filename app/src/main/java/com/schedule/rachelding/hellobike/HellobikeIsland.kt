package com.schedule.rachelding.hellobike

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.schedule.rachelding.ui.common.CdsRollingText
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.cdsTopSpecular
import com.schedule.rachelding.ui.theme.CardGlassTint
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsReduceMotion
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType
import java.util.Locale
import kotlinx.coroutines.delay

/** 只跟随当前账号；骑行优先于已还车账单，不在岛上发起任何订单操作。 */
@Composable
fun HellobikeStatusIsland(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onOpen: () -> Unit,
) {
    if (!enabled) return
    val ctx = LocalContext.current
    val store = remember(ctx) { HbStore(ctx) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return
    var current by remember(store) { mutableStateOf<List<HbSession>>(emptyList()) }
    LaunchedEffect(store, lifecycle) {
        store.changes().collect {
            current = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val owner = store.account()?.userGuid
                    if (owner.isNullOrBlank()) emptyList() else store.sessions(owner).filter { !it.dismissible }
                }.getOrDefault(emptyList())
            }
        }
    }
    val primary = current.firstOrNull { it.riding } ?: current.firstOrNull()
    // 退出过渡期间保留布局，禁用点击。重新进入时不在新账号上沿用原来的金额。
    var last by remember { mutableStateOf<HbSession?>(null) }
    LaunchedEffect(primary) { if (primary != null) last = primary }
    AnimatedVisibility(
        visible = primary != null,
        modifier = modifier,
        enter = fadeIn(CdsMotion.base()) +
            scaleIn(initialScale = 0.92f, animationSpec = CdsMotion.pop()) +
            slideInVertically(CdsMotion.base()) { it / 2 },
        exit = fadeOut(CdsMotion.snap()) +
            scaleOut(targetScale = 0.94f, animationSpec = CdsMotion.snap()) +
            slideOutVertically(CdsMotion.snap()) { it / 3 },
    ) {
        val item = primary ?: last ?: return@AnimatedVisibility
        IslandContent(item, (current.size - 1).coerceAtLeast(0), primary != null, onOpen)
    }
}

@Composable
private fun IslandContent(item: HbSession, extra: Int, enabled: Boolean, onOpen: () -> Unit) {
    val scene = item.sceneState()
    val title = when {
        scene == HbScene.Done -> when (item.settlement) {
            SETTLE_PAYING -> "支付待确认"
            SETTLE_PENDING -> "待支付"
            else -> "费用待确认"
        }
        item.uncertain -> scene.sceneTitle()
        item.tempAction == "lock" -> "正在临时锁车"
        item.tempAction == "unlock" -> "正在恢复骑行"
        else -> scene.sceneTitle()
    }
    val target = when (scene) {
        HbScene.Riding -> CdsRole.success
        HbScene.Opening, HbScene.Closing -> CdsRole.info
        else -> CdsRole.warning
    }
    val accent by animateColorAsState(target, tween(220), label = "ride status")
    val symbol = when (scene) {
        HbScene.Paused -> CdsIcons.Lock
        HbScene.Opening -> CdsIcons.LockOpen
        HbScene.Closing -> CdsIcons.AccessTime
        HbScene.Done -> CdsIcons.Receipt
        HbScene.Uncertain -> if (item.tempAction.isNullOrBlank() || item.uncertain) CdsIcons.Warning else CdsIcons.AccessTime
        else -> CdsIcons.DirectionsBike
    }
    val shape = RoundedCornerShape(28.dp)
    val ridingPulse = if (scene == HbScene.Riding && CdsReduceMotion.enabled) {
        val t = rememberInfiniteTransition(label = "hb-island-pulse")
        val p by t.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(1350, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "hb-pulse-s",
        )
        p
    } else 1f
    Box(contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .cdsPress(enabled = enabled, pressedScale = 0.97f, onClick = onOpen)
                .shadow(6.dp, shape, ambientColor = Color.Black.copy(.12f), spotColor = Color.Black.copy(.12f))
                .clip(shape)
                .background(CardGlassTint)
                .cdsTopSpecular()
                .border(1.dp, accent.copy(.28f), shape)
                .animateContentSize(CdsMotion.formSlide())
                .heightIn(min = 48.dp)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                if (scene == HbScene.Riding) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .graphicsLayer {
                                scaleX = ridingPulse
                                scaleY = ridingPulse
                                alpha = (1.25f - ridingPulse).coerceIn(0.08f, 0.32f)
                            }
                            .background(accent, CircleShape),
                    )
                }
                Icon(symbol, contentDescription = "哈啰", tint = accent,
                    modifier = Modifier.size(30.dp).background(accent.copy(.14f), CircleShape).padding(5.dp))
            }
            Text(title, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.SemiBold,
                fontSize = CdsType.body, color = CdsText.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            when {
                scene == HbScene.Paused -> Text("仍在计费", color = accent, fontSize = CdsType.caption)
                (scene == HbScene.Riding || scene == HbScene.Closing) && item.startedAtWall > 0 -> IslandTime(item.startedAtWall)
                scene == HbScene.Done && item.amount.isNotBlank() -> CdsRollingText(
                    text = "¥${item.amount}",
                    style = androidx.compose.ui.text.TextStyle(
                        color = accent,
                        fontSize = CdsType.body,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
            if (extra > 0) {
                Text("+$extra", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent,
                    modifier = Modifier.background(accent.copy(.12f), CircleShape).padding(horizontal = 6.dp, vertical = 3.dp)
                        .clearAndSetSemantics { contentDescription = "另有 $extra 笔行程或订单" })
            }
            Icon(CdsIcons.ChevronRight, contentDescription = null, tint = CdsText.secondary, modifier = Modifier.size(15.dp))
        }
    }
}

/** 秒级重组限制在这个节点，不使用 liveRegion，避免每秒打断读屏。 */
@Composable
private fun IslandTime(start: Long) {
    var now by remember(start) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L - (now - start).coerceAtLeast(0L) % 1000L)
        }
    }
    val seconds = ((now - start) / 1000L).coerceAtLeast(0L)
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    val label = if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%02d:%02d".format(Locale.ROOT, m, s)
    Text(label, color = CdsText.secondary, fontSize = CdsType.body,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        modifier = Modifier.clearAndSetSemantics { contentDescription = "已用时 $h 小时 $m 分 $s 秒" })
}

@Composable
@Preview(name = "多会话状态岛", showBackground = true, widthDp = 320)
private fun IslandPreview() {
    val session = HbSession(rideGuid = "preview")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(8.dp)) {
        IslandContent(session, 2, true) {}
        IslandContent(session.copy(tempLocked = true), 0, true) {}
        IslandContent(session.copy(uncertain = true), 1, true) {}
        IslandContent(session.copy(phase = PHASE_ENDED, settlement = SETTLE_PAYING, amount = "2.00"), 0, true) {}
    }
}
