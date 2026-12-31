package com.schedule.rachelding.ui.profile

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.local.AppSettings
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.common.AppAlertDialog
import com.schedule.rachelding.ui.common.cdsPress
import com.schedule.rachelding.ui.common.rememberAppHaptics
import com.schedule.rachelding.ui.theme.AccentAmber
import com.schedule.rachelding.ui.theme.AccentOnColor
import com.schedule.rachelding.ui.theme.AppFontStyle
import com.schedule.rachelding.ui.theme.BackdropTheme
import com.schedule.rachelding.ui.theme.BarlowFamily
import com.schedule.rachelding.ui.theme.DotoFamily
import com.schedule.rachelding.ui.theme.Hairline
import com.schedule.rachelding.ui.theme.InkDark
import com.schedule.rachelding.ui.theme.InkGray
import com.schedule.rachelding.ui.theme.InkMid
import com.schedule.rachelding.ui.theme.InkMuted
import com.schedule.rachelding.ui.theme.ThemeMaterialTier
import com.schedule.rachelding.ui.theme.cds.CdsIcons
import com.schedule.rachelding.ui.theme.cds.CdsMotion
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.schedule.rachelding.data.local.BACKDROP_FILE

/**
 * 个性化设置（照抄 youwu 的「个性化」页结构）：
 *   主题与外观：主题风格（弹窗网格预览）/ 自定义背景图片（弹窗预览+更换/恢复）/ 背景纹理叠加
 *   （深浅色不再单独设置：主题风格自带极性，选主题即同步深浅）
 *   字体：字体模式（弹窗带 09:35 预览）
 *   桌面小组件外观、桌面图标
 */
@Composable
internal fun PersonalizePage(
    settings: AppSettings,
    model: MainViewModel,
    currentIconStyle: com.schedule.rachelding.data.local.AppIconStyle,
) {
    val context = LocalContext.current
    var editor by remember { mutableStateOf("") }

    val isAutoBackdrop = BackdropTheme.isAuto(settings.backdropTheme)
    val currentBackdrop = BackdropTheme.resolve(settings.backdropTheme, com.schedule.rachelding.ui.theme.IsDark)
    val currentFont = AppFontStyle.of(settings.fontStyle)
    val hasCustomBg = settings.customBackdropPath.isNotBlank()

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var changingImage by remember { mutableStateOf(false) }
    fun replaceImage(uri: android.net.Uri?) {
        if (changingImage) return
        changingImage = true
        scope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    val target = File(context.filesDir, BACKDROP_FILE)
                    if (uri == null) {
                        java.nio.file.Files.deleteIfExists(target.toPath())
                        return@withContext ""
                    }
                    val tmp = File.createTempFile("backdrop-", ".part", context.filesDir)
                    try {
                        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            tmp.outputStream().use { output ->
                                input.copyTo(output)
                                output.fd.sync()
                            }
                        }
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(tmp.absolutePath, bounds)
                        check(bounds.outWidth > 0 && bounds.outHeight > 0)
                        java.nio.file.Files.move(tmp.toPath(), target.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                        target.absolutePath
                    } finally {
                        tmp.delete()
                    }
                }
                model.setCustomBackdropPath(path)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                android.widget.Toast.makeText(context, "背景更新失败，请重试", android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                changingImage = false
            }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) replaceImage(uri)
    }

    SettingsSection("主题与外观") {
        SettingsItem(
            "主题风格",
            CdsIcons.Palette,
            value = when {
                hasCustomBg -> "自定义图片"
                isAutoBackdrop -> "跟随系统（${currentBackdrop.zhTitle}）"
                else -> currentBackdrop.zhTitle
            },
            divider = true,
        ) { editor = "backdropTheme" }
        SettingsItem(
            "自定义背景图片",
            CdsIcons.Image,
            value = if (changingImage) "处理中" else if (hasCustomBg) "已设置" else null,
            enabled = !changingImage,
            divider = true,
        ) {
            if (hasCustomBg) editor = "customBackdrop" else pickImage.launch("image/*")
        }
        SettingsSwitchItem(
            "背景纹理叠加",
            CdsIcons.Brush,
            "瑞士仪器主题在背景上叠一层细网格",
            settings.textureOverlay,
            { model.setTextureOverlay(it) },
        )
    }

    SettingsSection("字体") {
        SettingsItem(
            "字体模式",
            CdsIcons.Brush,
            value = currentFont.label,
        ) { editor = "fontStyle" }
    }

    SettingsSection("桌面图标") {
        IconStylePicker(
            current = currentIconStyle,
            onPick = { picked -> model.setIconStyle(picked) },
            modifier = Modifier.padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        )
        SettingsHint("点选即预览，返回桌面后生效。")
    }

    // ---- 主题风格弹窗（2 列网格 + 渐变预览块 + 实时切换对比不关弹窗）
    if (editor == "backdropTheme") {
        val haptics = rememberAppHaptics()
        AppAlertDialog(
            onDismissRequest = { editor = "" },
            title = {
                Column {
                    Text("主题风格", color = InkDark, fontWeight = FontWeight.SemiBold)
                    Text(
                        "点选即实时预览，可连点对比 ${BackdropTheme.entries.size} 套主题",
                        fontSize = 11.5.sp,
                        color = InkMuted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val autoSelected = !hasCustomBg && isAutoBackdrop
                    val autoBorder by animateColorAsState(
                        targetValue = if (autoSelected) AccentAmber else Hairline,
                        animationSpec = CdsMotion.base(),
                        label = "auto-border",
                    )
                    val autoBg by animateColorAsState(
                        targetValue = if (autoSelected) AccentAmber.copy(alpha = 0.16f) else backgroundSoft(),
                        animationSpec = CdsMotion.base(),
                        label = "auto-bg",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(autoBg)
                            .border(
                                width = if (autoSelected) 1.5.dp else 0.6.dp,
                                color = autoBorder,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .cdsPress(onClick = { model.setBackdropTheme("") })
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(width = 64.dp, height = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color(0xFFEFF1F4), Color(0xFFD71921), Color(0xFF0A0A0D))
                                    )
                                )
                                .border(0.6.dp, Hairline, RoundedCornerShape(10.dp))
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "跟随系统（默认）",
                                fontSize = 14.sp,
                                fontWeight = if (autoSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (autoSelected) AccentAmber else InkDark,
                            )
                            Text(
                                "浅色瑞士仪器 / 深色纯黑工业",
                                fontSize = 11.5.sp,
                                color = InkMuted,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        if (autoSelected) SelectedDot()
                    }
                    BackdropTheme.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            pair.forEach { item ->
                                val selected = !hasCustomBg && !isAutoBackdrop && item == currentBackdrop
                                val borderColor by animateColorAsState(
                                    targetValue = if (selected) AccentAmber else Hairline,
                                    animationSpec = CdsMotion.base(),
                                    label = "theme-border-${item.stored}",
                                )
                                val cardBg by animateColorAsState(
                                    targetValue = if (selected) AccentAmber.copy(alpha = 0.16f) else backgroundSoft(),
                                    animationSpec = CdsMotion.base(),
                                    label = "theme-bg-${item.stored}",
                                )
                                val borderW by animateDpAsState(
                                    targetValue = if (selected) 1.5.dp else 0.6.dp,
                                    animationSpec = CdsMotion.snap(),
                                    label = "theme-bw-${item.stored}",
                                )
                                val tierTag = when (item.materialTier) {
                                    ThemeMaterialTier.Atmospheric -> "流光"
                                    ThemeMaterialTier.Instrument -> "精密"
                                    ThemeMaterialTier.Print -> "版画"
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(cardBg)
                                        .border(
                                            width = borderW,
                                            color = borderColor,
                                            shape = RoundedCornerShape(18.dp),
                                        )
                                        .cdsPress(onClick = { model.setBackdropTheme(item.stored) })
                                        .padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(58.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Brush.verticalGradient(item.previewColors))
                                            .border(0.6.dp, Hairline, RoundedCornerShape(12.dp))
                                    ) {
                                        val resId = item.drawableResId
                                        if (resId != null) {
                                            Image(
                                                painter = painterResource(resId),
                                                contentDescription = item.zhTitle,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize(),
                                            )
                                        }
                                        Box(
                                            Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(6.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.34f))
                                                .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                        ) {
                                            Text(
                                                tierTag,
                                                fontSize = 9.5.sp,
                                                color = Color.White.copy(alpha = 0.92f),
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        if (selected) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp),
                                            ) { SelectedDot() }
                                        }
                                    }
                                    Text(
                                        item.zhTitle,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) AccentAmber else InkDark,
                                        maxLines = 1,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    haptics.tap()
                    editor = ""
                }) { Text("完成", color = AccentAmber, fontWeight = FontWeight.SemiBold) }
            },
        )
    }

    // ---- 自定义背景图片弹窗（预览 + 恢复主题背景 / 更换图片）
    if (editor == "customBackdrop") {
        val preview by produceState<ImageBitmap?>(initialValue = null, settings.customBackdropPath) {
            val path = settings.customBackdropPath
            value = if (path.isBlank()) null else withContext(Dispatchers.IO) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                    BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
        AppAlertDialog(
            onDismissRequest = { editor = "" },
            title = { Text("自定义背景图片", color = InkDark, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val img = preview
                    if (img != null) {
                        Image(
                            bitmap = img,
                            contentDescription = "当前自定义背景",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(0.6.dp, Hairline, RoundedCornerShape(18.dp)),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(com.schedule.rachelding.ui.theme.WellBg)
                                .clickable {
                                    replaceImage(null)
                                    editor = ""
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("恢复主题背景", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = InkDark)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(AccentAmber.copy(alpha = 0.18f))
                                .border(1.dp, AccentAmber, RoundedCornerShape(14.dp))
                                .clickable {
                                    editor = ""
                                    pickImage.launch("image/*")
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("更换图片", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = AccentAmber)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editor = "" }) { Text("关闭", color = AccentAmber) } },
        )
    }

    // ---- 字体模式弹窗（带 09:35 预览）
    if (editor == "fontStyle") {
        AppAlertDialog(
            onDismissRequest = { editor = "" },
            title = { Text("字体模式", color = InkDark, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppFontStyle.entries.forEach { item ->
                        val selected = item == currentFont
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (selected) AccentAmber.copy(alpha = 0.18f) else backgroundSoft())
                                .border(
                                    width = if (selected) 1.5.dp else 0.6.dp,
                                    color = if (selected) AccentAmber else Hairline,
                                    shape = RoundedCornerShape(18.dp),
                                )
                                .clickable { model.setFontStyle(item); editor = "" }
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) AccentAmber else InkDark,
                                )
                                Text(
                                    text = if (item == AppFontStyle.DotMatrix) "Doto 点阵数字 / 圆点表盘"
                                    else "Barlow 工业数字 / 游标刻度",
                                    fontSize = 11.5.sp,
                                    color = InkMuted,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "09:35",
                                fontFamily = if (item == AppFontStyle.DotMatrix) DotoFamily else BarlowFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                color = if (selected) AccentAmber else InkDark,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editor = "" }) { Text("关闭", color = AccentAmber) } },
        )
    }
}

@Composable
private fun backgroundSoft(): Color = com.schedule.rachelding.ui.theme.WellBg.copy(alpha = 0.5f)

@Composable
private fun SelectedDot() {
    Box(
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(AccentAmber),
        contentAlignment = Alignment.Center,
    ) {
        Icon(CdsIcons.Check, "已选", tint = AccentOnColor, modifier = Modifier.size(13.dp))
    }
}

@Composable
private fun OptionCard(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) AccentAmber.copy(alpha = 0.18f) else backgroundSoft())
            .border(
                width = if (selected) 1.5.dp else 0.6.dp,
                color = if (selected) AccentAmber else Hairline,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { content() }
        if (selected) SelectedDot()
    }
}
