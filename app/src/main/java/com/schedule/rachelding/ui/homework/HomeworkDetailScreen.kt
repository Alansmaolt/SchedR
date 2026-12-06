package com.schedule.rachelding.ui.homework

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.xuexitong.homework.HomeworkAnswerHtml
import com.schedule.rachelding.data.xuexitong.homework.HomeworkDetail
import kotlinx.coroutines.launch
import com.schedule.rachelding.data.xuexitong.homework.HomeworkQuestion
import com.schedule.rachelding.data.xuexitong.homework.QuestionKind
import com.schedule.rachelding.data.xuexitong.homework.QuestionOption

/**
 * 作答页。
 *
 * 视觉照口袋的 `homework-detail.wxss`：
 *   q-card 白底 2rpx #eaedf2 / 圆角 20rpx / padding 28rpx
 *   option-row 2rpx #e5e8ee / 圆角 10rpx / padding 14rpx 20rpx
 *   option-key 32rpx 圆（多选 7rpx 方）/ 选中黑底白字
 *   submit-btn 黑底 / 圆角 16rpx / 28rpx 字 / padding 24rpx
 */
@Composable
fun HomeworkDetailScreen(
    detail: HomeworkDetail,
    /** 列表里的剩余时间文案（「剩余329小时20分钟」），没有就空。 */
    leftText: String = "",
    submitting: Boolean,
    message: String?,
    messageIsError: Boolean,
    onBack: () -> Unit,
    onSaveDraft: (Map<String, String>) -> Unit,
    onSubmit: (Map<String, String>) -> Unit,
    onConsumeMessage: () -> Unit,
    onUploadImage: (String, ByteArray) -> Unit = { _, _ -> },
    onOpenAttachment: (String) -> Unit = {},
    attachmentEvent: HomeworkUiState.AttachmentEvent? = null,
    onConsumeAttachment: () -> Unit = {},
    onRedo: () -> Unit = {},
    onUploadFile: (String, ByteArray, String) -> Unit = { _, _, _ -> },
    /** 加载作业图片（答案图），带会话。 */
    imageLoader: suspend (String) -> ByteArray = { ByteArray(0) },
) {
    val ctx = LocalContext.current
    var pickFor by remember { mutableStateOf<String?>(null) }
    var fileFor by remember { mutableStateOf<String?>(null) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        val qid = fileFor
        if (uri != null && qid != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment.bin"
            val bytes = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) onUploadFile(qid, bytes, name)
        }
        fileFor = null
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        val qid = pickFor
        if (uri != null && qid != null) {
            val bytes = runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) onUploadImage(qid, bytes)
        }
        pickFor = null
    }

    val answers = remember(detail) {
        mutableStateMapOf<String, String>().apply {
            detail.questions.forEach { q ->
                if (q.existingAnswer.isNotBlank()) put(q.questionId, q.existingAnswer)
            }
        }
    }

    LaunchedEffect(attachmentEvent) {
        val e = attachmentEvent ?: return@LaunchedEffect
        val cur = answers[e.questionId].orEmpty()
        answers[e.questionId] = if (cur.isBlank()) e.html else cur + e.html
        onConsumeAttachment()
    }

    // 全屏看图：(图片列表, 起始索引)
    var viewer by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    val questionListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirmSubmit by remember { mutableStateOf(false) }
    val answered = detail.questions.count { q -> q.answeredBy(answers[q.questionId].orEmpty()) }

    Column(Modifier.fillMaxSize().background(PocketColor.bg).imePadding()) {
        DetailNavBar(
            title = "作业详情",
            subtitle = "",
            onBack = onBack,
        )

        // 顶部状态卡：进行中 / 剩余 / 已答 / 满分（照口袋的作业详情头）
        StatusCard(detail = detail, answered = answered, leftText = leftText)

        if (message != null) {
            Text(
                message,
                color = if (messageIsError) PocketColor.danger else PocketColor.successText,
                fontSize = rpx(22).value.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = rpx(24), vertical = rpx(12))
                    .clip(RoundedCornerShape(rpx(12)))
                    .background(if (messageIsError) Color(0xFFFDECEC) else PocketColor.successSoft)
                    .clickable(onClick = onConsumeMessage)
                    .padding(rpx(16)),
            )
        }

        // 只读页说明按口袋的做法放到最底部（查看模式栏），顶部不再压黄底

        if (detail.attachments.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = rpx(24), vertical = rpx(8)),
            ) {
                detail.attachments.forEach { att ->
                    Text(
                        att.name,
                        color = PocketColor.sub,
                        fontSize = rpx(22).value.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = rpx(8))
                            .clip(RoundedCornerShape(rpx(10)))
                            .background(PocketColor.white)
                            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(10)))
                            .clickable(enabled = att.href.isNotBlank()) {
                                if (att.href.isNotBlank()) onOpenAttachment(att.href)
                            }
                            .padding(horizontal = rpx(20), vertical = rpx(16)),
                    )
                }
            }
        }

        LazyColumn(
            state = questionListState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = rpx(24), end = rpx(24), top = rpx(8), bottom = rpx(32),
            ),
        ) {
            item(key = "q-head") {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = rpx(16)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "题目",
                        color = PocketColor.ink,
                        fontSize = rpx(26).value.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "共 ${detail.questions.size} 道",
                        color = PocketColor.muted,
                        fontSize = rpx(21).value.sp,
                    )
                }
            }
            items(detail.questions, key = { it.questionId.ifBlank { it.index.toString() } }) { q ->
                QuestionCard(
                    question = q,
                    value = answers[q.questionId].orEmpty(),
                    editable = !detail.readOnly,
                    canUpload = detail.upload.ready,
                    onChange = { answers[q.questionId] = it },
                    onPickImage = {
                        pickFor = q.questionId
                        picker.launch("image/*")
                    },
                    onPickFile = {
                        fileFor = q.questionId
                        filePicker.launch("*/*")
                    },
                    showMyAnswer = detail.readOnly,
                    imageLoader = imageLoader,
                    onOpenImage = { list, idx -> viewer = list to idx },
                )
            }
            if (detail.questions.isEmpty() && detail.fallbackText.isNotBlank()) {
                item {
                    Text(
                        detail.fallbackText,
                        color = PocketColor.sub,
                        fontSize = rpx(24).value.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(rpx(20)))
                            .background(PocketColor.white)
                            .padding(rpx(28)),
                    )
                }
            }
        }

        // 答题卡：题号方块 + 已答/总数，点方块跳到那一题
        if (detail.questions.isNotEmpty()) {
            AnswerSheet(
                questions = detail.questions,
                answers = answers,
                onJump = { idx ->
                    scope.launch { questionListState.animateScrollToItem(idx + 1) }
                },
            )
        }

        if (detail.readOnly) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .background(PocketColor.white)
                    .padding(horizontal = rpx(24), vertical = rpx(16)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "👁  查看模式",
                    color = PocketColor.ink,
                    fontSize = rpx(24).value.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "  仅可查看，不能在此提交",
                    color = PocketColor.muted,
                    fontSize = rpx(21).value.sp,
                    modifier = Modifier.weight(1f),
                )

            }
        }

        // 提交栏滑入（口袋 CSS 的 barIn .26s）
        var barIn by remember { mutableStateOf(false) }
        LaunchedEffect(detail) { barIn = true }
        if (!detail.readOnly) {
            AnimatedVisibility(
                visible = barIn,
                enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { it },
            ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .background(PocketColor.white)
                    .padding(horizontal = rpx(24), vertical = rpx(16)),
                horizontalArrangement = Arrangement.spacedBy(rpx(20)),
            ) {
                // 次要：暂存（白底描边）
                Text(
                    if (submitting) "处理中…" else "暂存草稿",
                    color = PocketColor.sub,
                    fontSize = rpx(26).value.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(rpx(84))
                        .clip(RoundedCornerShape(rpx(12)))
                        .background(PocketColor.white)
                        .border(rpx(4), Color(0xFFD3D8E1), RoundedCornerShape(rpx(12)))
                        .clickable(enabled = !submitting) { onSaveDraft(answers.toMap()) }
                        .padding(vertical = rpx(24)),
                )
                // 主操作：提交（黑底）
                Text(
                    if (submitting) "处理中…" else "提交作业",
                    color = Color.White,
                    fontSize = rpx(28).value.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(rpx(84))
                        .clip(RoundedCornerShape(rpx(16)))
                        .background(PocketColor.ink)
                        .clickable(enabled = !submitting) { confirmSubmit = true }
                        .padding(vertical = rpx(24)),
                )
            }
            }
        }
    }

    viewer?.let { (list, idx) ->
        HomeworkImageViewer(
            images = list,
            startIndex = idx,
            loader = imageLoader,
            onClose = { viewer = null },
        )
    }

    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("确认提交作业") },
            text = {
                Text(
                    "提交后通常不能撤回。\n已答 $answered/${detail.questions.size} 题。\n建议先「暂存草稿」验证一次。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSubmit = false
                    onSubmit(answers.toMap())
                }) { Text("确认交卷") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSubmit = false }) { Text("再想想") }
            },
        )
    }
}

/** 答案图片：按 URL 拉字节再解码，失败就留占位。 */
@Composable
private fun AnswerImage(
    url: String,
    loader: suspend (String) -> ByteArray,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    var bytes by remember(url) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) bytes = runCatching { loader(url) }.getOrNull()
    }
    val bmp = remember(bytes) {
        bytes?.takeIf { it.isNotEmpty() }?.let {
            runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
                .getOrNull()?.asImageBitmap()
        }
    }
    Box(
        modifier
            // 缩略图固定小尺寸（约 96dp 宽），统一 3:4，内容裁切填满 —— 比例一致才对得齐
            .width(rpx(200))
            .aspectRatio(0.75f)
            .clip(RoundedCornerShape(rpx(12)))
            .background(Color(0xFFEFEFEF))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "答案图片",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("图片", color = PocketColor.faint, fontSize = rpx(20).value.sp)
        }
    }
}

/**
 * 简答作答区，照口袋 `homework-detail`：
 *   提示条（上次答案 / 可直接在下方修改）→ 带边框的框
 *   框内：文本输入 → 图片缩略（右上角 × 删）→ 分割线 → 工具条（上传图片 / 上传附件 / 还原 / 清空）
 */
@Composable
private fun EssayAnswerBlock(
    hasLastAnswer: Boolean,
    plainValue: String,
    images: List<String>,
    editable: Boolean,
    canUpload: Boolean,
    imageLoader: suspend (String) -> ByteArray,
    onChange: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onOpenImage: (Int) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onRestore: () -> Unit,
    onClear: () -> Unit,
) {
    if (hasLastAnswer) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = rpx(12)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "⏱ 上次答案",
                color = Color(0xFFB07A2A),
                fontSize = rpx(21).value.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(rpx(8)))
                    .background(Color(0xFFFDF3E2))
                    .padding(horizontal = rpx(14), vertical = rpx(6)),
            )
            Spacer(Modifier.width(rpx(12)))
            Text(
                "可直接在下方修改",
                color = PocketColor.faint,
                fontSize = rpx(21).value.sp,
            )
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(rpx(12)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(12))),
    ) {
        // 文本区：占位照口袋的「上次写的文字已带入，可直接编辑…」
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = rpx(180))
                .padding(horizontal = rpx(22), vertical = rpx(18)),
            contentAlignment = Alignment.TopStart,
        ) {
            if (plainValue.isEmpty()) {
                Text(
                    if (hasLastAnswer) "上次写的文字已带入，可直接编辑…" else "作答内容",
                    color = PocketColor.faint,
                    fontSize = rpx(24).value.sp,
                )
            }
            BasicTextField(
                value = plainValue,
                onValueChange = { if (editable) onChange(it) },
                enabled = editable,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = PocketColor.text,
                    fontSize = rpx(24).value.sp,
                    lineHeight = (rpx(24).value * 1.6f).sp,
                ),
                cursorBrush = SolidColor(PocketColor.blue),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 框内图片缩略：点开看大图，右上角 × 删掉这张
        if (images.isNotEmpty()) {
            Row(
                Modifier.padding(start = rpx(22), end = rpx(22), bottom = rpx(16)),
                horizontalArrangement = Arrangement.spacedBy(rpx(12)),
            ) {
                images.forEachIndexed { i, url ->
                    AnswerThumb(
                        url = url,
                        loader = imageLoader,
                        onOpen = { onOpenImage(i) },
                        onRemove = { onRemoveImage(url) },
                        removable = editable,
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(rpx(2)).background(PocketColor.lineSoft))
        AnswerToolBar(
            uploadEnabled = editable && canUpload,
            onPickImage = onPickImage,
            onPickFile = onPickFile,
            onRestore = onRestore,
            onClear = onClear,
        )
    }
}

/** 作答框底部工具条：四格等分，格间细竖线。 */
@Composable
private fun AnswerToolBar(
    uploadEnabled: Boolean,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onRestore: () -> Unit,
    onClear: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(rpx(88)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolCell("📷", "上传图片", PocketColor.blue, uploadEnabled, Modifier.weight(1f), onPickImage)
        ToolDivider()
        ToolCell("📎", "上传附件", PocketColor.warn, uploadEnabled, Modifier.weight(1f), onPickFile)
        ToolDivider()
        ToolCell("", "还原", PocketColor.muted, true, Modifier.weight(1f), onRestore)
        ToolDivider()
        ToolCell("", "清空", PocketColor.muted, true, Modifier.weight(1f), onClear)
    }
}

@Composable
private fun ToolCell(
    icon: String,
    label: String,
    tint: Color,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxHeight()
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon.isNotBlank()) {
            Text(icon, fontSize = rpx(22).value.sp)
            Spacer(Modifier.width(rpx(6)))
        }
        Text(
            label,
            color = if (enabled) tint else PocketColor.faint,
            fontSize = rpx(22).value.sp,
        )
    }
}

@Composable
private fun ToolDivider() {
    Box(Modifier.width(rpx(2)).height(rpx(40)).background(PocketColor.lineSoft))
}

/** 作答框里的缩略图：正方形小图 + 右上角 ×。 */
@Composable
private fun AnswerThumb(
    url: String,
    loader: suspend (String) -> ByteArray,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    removable: Boolean,
) {
    var bytes by remember(url) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) bytes = runCatching { loader(url) }.getOrNull()
    }
    val bmp = remember(bytes) {
        bytes?.takeIf { it.isNotEmpty() }?.let {
            runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
                .getOrNull()?.asImageBitmap()
        }
    }
    Box(
        Modifier
            .size(rpx(170))
            .clip(RoundedCornerShape(rpx(10)))
            .background(Color(0xFFEFEFEF))
            .clickable(onClick = onOpen),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "答案图片",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text("图片", color = PocketColor.faint, fontSize = rpx(20).value.sp)
        }
        if (removable) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(rpx(6))
                    .size(rpx(44))
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = Color.White, fontSize = rpx(26).value.sp)
            }
        }
    }
}

/**
 * 是否已答：有文字**或**有图片都算。
 *
 * 只提交作业的答案常常只有手写照片、没有文字，
 * 只看文字会全部显示成 0/N，进度条、答题卡、绿框就全灭了。
 */
private fun HomeworkQuestion.answeredBy(value: String): Boolean =
    value.isNotBlank() || myAnswerImages.isNotEmpty()

/** 把「2026-12-08 07:48」这类截止文字换算成「xx 小时 xx 分钟」；失败返回空串。 */
private fun remainText(deadline: String): String {
    if (deadline.isBlank()) return ""
    val m = Regex("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})").find(deadline)
        ?: return ""
    return runCatching {
        val at = java.time.LocalDateTime.of(
            m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(),
            m.groupValues[4].toInt(), m.groupValues[5].toInt(),
        )
        val minutes = java.time.Duration.between(java.time.LocalDateTime.now(), at).toMinutes()
        when {
            minutes <= 0 -> "已过"
            minutes < 60 -> "$minutes 分钟"
            minutes < 24 * 60 -> "${minutes / 60} 小时 ${minutes % 60} 分钟"
            else -> "${minutes / (24 * 60)} 天 ${(minutes % (24 * 60)) / 60} 小时"
        }
    }.getOrDefault("")
}

/** 答题卡：题号方块，已答实心，未答描边。 */
@Composable
private fun AnswerSheet(
    questions: List<HomeworkQuestion>,
    answers: Map<String, String>,
    onJump: (Int) -> Unit,
) {
    val answered = questions.count { q -> q.answeredBy(answers[q.questionId].orEmpty()) }
    Column(
        Modifier
            .fillMaxWidth()
            .background(PocketColor.white)
            .padding(horizontal = rpx(24), vertical = rpx(12)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            questions.forEachIndexed { i, q ->
                val on = q.answeredBy(answers[q.questionId].orEmpty())
                Text(
                    "${q.index}",
                    color = if (on) PocketColor.successText else PocketColor.keyText,
                    fontSize = rpx(21).value.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(end = rpx(10))
                        .size(width = rpx(56), height = rpx(56))
                        .clip(RoundedCornerShape(rpx(12)))
                        .background(if (on) PocketColor.successSoft else PocketColor.white)
                        .border(
                            rpx(2),
                            if (on) PocketColor.successSoft else PocketColor.line,
                            RoundedCornerShape(rpx(12)),
                        )
                        .clickable { onJump(i) },
                )
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .clip(RoundedCornerShape(rpx(10)))
                    .border(rpx(2), PocketColor.ink, RoundedCornerShape(rpx(10)))
                    .padding(horizontal = rpx(16), vertical = rpx(8)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "答题卡",
                    color = PocketColor.ink,
                    fontSize = rpx(21).value.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(rpx(8)))
                Text(
                    "$answered/${questions.size}",
                    color = PocketColor.blue,
                    fontSize = rpx(21).value.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** 作业详情顶部状态卡。 */
@Composable
private fun StatusCard(detail: HomeworkDetail, answered: Int, leftText: String = "") {
    val stateText = when {
        detail.readOnly -> "已提交"
        detail.submitted -> "已提交"
        detail.canSubmit -> "进行中"
        else -> "只读"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = rpx(24), vertical = rpx(12))
            .clip(RoundedCornerShape(rpx(20)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.lineCard, RoundedCornerShape(rpx(20)))
            .padding(rpx(24)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                detail.title,
                color = PocketColor.ink,
                fontSize = rpx(28).value.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            val done = detail.readOnly || detail.submitted
            // 右上角：口袋这里放的是剩余时间胶囊（「⏱ 剩余329小时20分钟」），
            // 只有在拿不到剩余时间时才退回显示「已完成 / 进行中」标签。
            val remain = leftText.ifBlank { remainText(detail.deadlineText) }
            if (remain.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(rpx(8)))
                        .background(Color(0xFFFEF3E0))
                        .padding(horizontal = rpx(10), vertical = rpx(4)),
                ) {
                    Text("⏱", fontSize = rpx(18).value.sp)
                    Spacer(Modifier.width(rpx(6)))
                    Text(
                        if (done) "已截止" else remain,
                        color = PocketColor.warn,
                        fontSize = rpx(20).value.sp,
                    )
                }
            } else {
                Text(
                    if (done) "✓ 已完成" else stateText,
                    color = if (done) PocketColor.successText else PocketColor.navDoneText,
                    fontSize = rpx(20).value.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(rpx(8)))
                        .background(if (done) PocketColor.successSoft else PocketColor.navDoneBg)
                        .padding(horizontal = rpx(10), vertical = rpx(4)),
                )
            }
        }
        Spacer(Modifier.height(rpx(12)))
        // 已答进度条
        val total = detail.questions.size.coerceAtLeast(1)
        // 已提交的作业进度条推满（口袋就是这样）
        val ratio = if (detail.readOnly || detail.submitted) 1f
        else (answered.toFloat() / total).coerceIn(0f, 1f)
        val animRatio by androidx.compose.animation.core.animateFloatAsState(
            targetValue = ratio,
            animationSpec = androidx.compose.animation.core.tween(600),
            label = "hwProgress",
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(rpx(10))
                .clip(RoundedCornerShape(rpx(10)))
                .background(Color(0xFFEEF1F6)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(animRatio)
                    .height(rpx(10))
                    .clip(RoundedCornerShape(rpx(10)))
                    .background(PocketColor.blue),
            )
        }
        Spacer(Modifier.height(rpx(8)))
        // 未批阅的作业没有得分 —— 只显示「满分 100」；
        // 有得分才显示「90 / 100 分」。之前一律显示成「0 / 100 分」。
        // 得分 > 0 才算「已批阅」。未批阅的作业有时也会解析出 0，
        // 那种情况要和口袋一样只显示「满分 100」（灰色，不是绿色）。
        val scored = detail.questions.any { (it.score ?: 0.0) > 0.0 }
        val gotScore = detail.questions.sumOf { it.score ?: 0.0 }
        val fullScore = detail.fullScore ?: 0.0
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildString {
                    append(detail.courseName.ifBlank { "作业" })
                    append(" · 已答 $answered/${detail.questions.size}")
                    if (scored || fullScore > 0) append(" · ")
                },
                color = PocketColor.muted,
                fontSize = rpx(21).value.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (scored) {
                Text(
                    "${gotScore.toInt()} / ${fullScore.toInt()} 分",
                    color = PocketColor.successText,
                    fontSize = rpx(21).value.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else if (fullScore > 0) {
                Text(
                    "满分 ${fullScore.toInt()}",
                    color = PocketColor.muted,
                    fontSize = rpx(21).value.sp,
                )
            }
        }
    }
}

@Composable
private fun DetailNavBar(title: String, subtitle: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(PocketColor.white).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(rpx(96)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹",
                color = PocketColor.ink,
                fontSize = 26.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .width(rpx(88))
                    .height(rpx(88))
                    .clickable(onClick = onBack),
            )
            // 标题居中（左侧返回、右侧留等宽占位，保证视觉中线不偏）
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    title,
                    color = PocketColor.ink,
                    fontSize = rpx(30).value.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(rpx(88)))
        }
        Box(Modifier.fillMaxWidth().height(rpx(2)).background(PocketColor.lineSoft))
    }
}

/** 题目卡：.q-card 白底 2rpx #eaedf2 / 圆角 20rpx / padding 28rpx。 */
@Composable
private fun QuestionCard(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    canUpload: Boolean,
    onChange: (String) -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    showMyAnswer: Boolean = false,
    imageLoader: suspend (String) -> ByteArray = { ByteArray(0) },
    onOpenImage: (List<String>, Int) -> Unit = { _, _ -> },
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 10 },
    ) {
    // 草稿答案可能是富文本（`<p><img class="ans-ued-img" src=.../></p>`）：
    // 界面只显示文本 + 缩略图，图片标签原样留在 value 里，提交时才不会被丢。
    val answerImgs = HomeworkAnswerHtml.imageUrls(value)
    val plainValue = HomeworkAnswerHtml.plainText(value)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = rpx(20))
            .clip(RoundedCornerShape(rpx(20)))
            .background(PocketColor.white)
            .border(rpx(2), PocketColor.lineCard, RoundedCornerShape(rpx(20)))
            .padding(rpx(28)),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (question.groupId.isNotBlank() && question.groupStem.isNotBlank()) {
                Box(Modifier.width(rpx(4)).height(rpx(40)).background(Color(0xFFD5DAE2)))
                Spacer(Modifier.width(rpx(12)))
            }
            Text(
                "第 ${question.index} 题",
                color = PocketColor.ink,
                fontSize = rpx(26).value.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(rpx(12)))
            Text(
                buildString {
                    append(question.typeLabel())
                    question.score?.let { append(" · ${it.toInt()} 分") }
                },
                color = PocketColor.muted,
                fontSize = rpx(22).value.sp,
                modifier = Modifier.padding(top = rpx(4)),
            )
        }

        Spacer(Modifier.height(rpx(14)))
        Text(
            // 标题行已经写了「1. 简答题」，题干自带的「1.(简答题)」剥掉
            question.stem
                .replace(Regex("^\\s*\\d+[.、]\\s*"), "")
                .replace(
                    Regex("^\\s*[（(]\\s*(单选题|多选题|判断题|填空题|简答题|论述题|名词解释|计算题)\\s*[）)]\\s*"),
                    "",
                )
                .ifBlank { "（题干为空）" },
            color = PocketColor.textStem,
            fontSize = rpx(25).value.sp,
            lineHeight = (rpx(25).value * 1.75f).sp,
        )
        // 题干配图（老师出的题面图），与口袋一致：紧跟在题干下面
        if (question.stemImages.isNotEmpty()) {
            Row(
                Modifier.padding(top = rpx(16)),
                horizontalArrangement = Arrangement.spacedBy(rpx(12)),
            ) {
                question.stemImages.forEachIndexed { i, url ->
                    AnswerImage(
                        url = url,
                        loader = imageLoader,
                        modifier = Modifier.width(rpx(230)),
                        onClick = { onOpenImage(question.stemImages, i) },
                    )
                }
            }
        }

        Spacer(Modifier.height(rpx(20)))

        // 已提交的作业：展示「我的答案」（文字 + 图片），与口袋一致
        if (showMyAnswer && (value.isNotBlank() || question.myAnswerImages.isNotEmpty())) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(rpx(16)))
                    .background(Color(0xFFF7F8FA))
                    .padding(rpx(20)),
            ) {
                Text(
                    "我的答案",
                    color = PocketColor.muted,
                    fontSize = rpx(20).value.sp,
                )
                if (plainValue.isNotBlank()) {
                    Text(
                        plainValue,
                        color = PocketColor.text,
                        fontSize = rpx(24).value.sp,
                        lineHeight = (rpx(24).value * 1.6f).sp,
                        modifier = Modifier.padding(top = rpx(8)),
                    )
                }
                if (question.myAnswerImages.isNotEmpty()) {
                    Row(
                        Modifier.padding(top = rpx(12)),
                        horizontalArrangement = Arrangement.spacedBy(rpx(12)),
                    ) {
                        question.myAnswerImages.forEachIndexed { i, url ->
                            AnswerImage(
                                url = url,
                                loader = imageLoader,
                                onClick = { onOpenImage(question.myAnswerImages, i) },
                            )
                        }
                    }
                }
            }
        }

        if (!showMyAnswer) {
            when (question.kind) {
                QuestionKind.SINGLE, QuestionKind.MULTI, QuestionKind.JUDGE ->
                    OptionList(question, value, editable, onChange)
                QuestionKind.FILL -> Column {
                    FillArea(question, value, editable, onChange)
                    if (editable) {
                        Box(Modifier.fillMaxWidth().height(rpx(2)).background(PocketColor.lineSoft))
                        AnswerToolBar(
                            uploadEnabled = canUpload,
                            onPickImage = onPickImage,
                            onPickFile = onPickFile,
                            onRestore = { onChange(question.existingAnswer) },
                            onClear = { onChange("") },
                        )
                    }
                }
                // 简答：照口袋的作答区 —— 提示条 + 带边框的框（文本 / 图片 / 工具条）
                else -> EssayAnswerBlock(
                    hasLastAnswer = question.existingAnswer.isNotBlank(),
                    plainValue = plainValue,
                    images = answerImgs,
                    editable = editable,
                    canUpload = canUpload,
                    imageLoader = imageLoader,
                    onChange = { onChange(HomeworkAnswerHtml.rebuild(value, it)) },
                    onRemoveImage = { url -> onChange(HomeworkAnswerHtml.removeImage(value, url)) },
                    onOpenImage = { i -> onOpenImage(answerImgs, i) },
                    onPickImage = onPickImage,
                    onPickFile = onPickFile,
                    onRestore = { onChange(question.existingAnswer) },
                    onClear = { onChange("") },
                )
            }
        }
    }
    }
}

private fun HomeworkQuestion.typeLabel(): String = when (kind) {
    QuestionKind.SINGLE -> "单选题"
    QuestionKind.MULTI -> "多选题"
    QuestionKind.JUDGE -> "判断题"
    QuestionKind.FILL -> "填空题"
    QuestionKind.ESSAY -> "简答题"
    QuestionKind.GROUP -> "大题"
    else -> ""
}

/** 选项：.option-row 2rpx #e5e8ee / 圆角 10rpx；选中 #f7f8fa + #1a1d24。 */
@Composable
private fun OptionList(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    onChange: (String) -> Unit,
) {
    val options = if (question.kind == QuestionKind.JUDGE && question.options.isEmpty()) {
        listOf(QuestionOption("true", "对", "正确"), QuestionOption("false", "错", "错误"))
    } else {
        question.options
    }
    val selected = value.replace(Regex("[,\\s、，]"), "")

    Column {
        options.forEach { opt ->
            val checked = if (question.kind == QuestionKind.MULTI) {
                selected.contains(opt.key)
            } else {
                selected == opt.key
            }
            val optionBg by animateColorAsState(
                targetValue = if (checked) PocketColor.optionSelectedBg else PocketColor.white,
                animationSpec = tween(180),
                label = "optBg",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = rpx(12))
                    .clip(RoundedCornerShape(rpx(10)))
                    .background(optionBg)
                    .border(
                        rpx(2),
                        if (checked) PocketColor.ink else PocketColor.line,
                        RoundedCornerShape(rpx(10)),
                    )
                    .clickable(enabled = editable) {
                        if (!editable) return@clickable
                        if (question.kind == QuestionKind.MULTI) {
                            val letter = opt.key.firstOrNull() ?: return@clickable
                            val merged = if (checked) {
                                selected.filterNot { it == letter }
                            } else {
                                selected + letter
                            }
                            onChange(merged.toSet().sorted().joinToString(""))
                        } else {
                            onChange(opt.key)
                        }
                    }
                    .padding(horizontal = rpx(20), vertical = rpx(14)),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier
                        .padding(top = rpx(4))
                        .size(rpx(32))
                        .clip(
                            if (question.kind == QuestionKind.MULTI) {
                                RoundedCornerShape(rpx(7))
                            } else {
                                CircleShape
                            },
                        )
                        .background(if (checked) PocketColor.ink else PocketColor.white)
                        .border(rpx(2), if (checked) PocketColor.ink else PocketColor.keyBorder,
                            if (question.kind == QuestionKind.MULTI) {
                                RoundedCornerShape(rpx(7))
                            } else {
                                CircleShape
                            }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        opt.label.take(1),
                        color = if (checked) Color.White else PocketColor.keyText,
                        fontSize = rpx(19).value.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.width(rpx(14)))
                Text(
                    opt.text.ifBlank { opt.label },
                    color = PocketColor.text,
                    fontSize = rpx(24).value.sp,
                    lineHeight = (rpx(24).value * 1.55f).sp,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FillArea(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    onChange: (String) -> Unit,
) {
    val blanks = question.blanks.coerceAtLeast(1)
    val parts = value.split("|")
    Column {
        for (i in 0 until blanks) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = rpx(12)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${i + 1}",
                    color = PocketColor.muted,
                    fontSize = rpx(20).value.sp,
                    modifier = Modifier.width(rpx(32)),
                )
                InputBox(
                    value = parts.getOrNull(i).orEmpty(),
                    placeholder = "填写答案",
                    singleLine = true,
                    editable = editable,
                    modifier = Modifier.weight(1f),
                ) { text ->
                    val next = MutableList(blanks) { parts.getOrNull(it).orEmpty() }
                    next[i] = text
                    onChange(next.joinToString("|"))
                }
            }
        }
    }
}

@Composable
private fun InputBox(
    value: String,
    placeholder: String,
    singleLine: Boolean,
    editable: Boolean,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    Box(
        modifier
            .heightIn(min = if (singleLine) rpx(72) else rpx(220))
            .clip(RoundedCornerShape(rpx(10)))
            .background(Color(0xFFFCFCFD))
            .border(rpx(2), PocketColor.line, RoundedCornerShape(rpx(10)))
            .padding(horizontal = rpx(20), vertical = rpx(16)),
        contentAlignment = Alignment.TopStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = PocketColor.faint, fontSize = rpx(23).value.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = { if (editable) onChange(it) },
            enabled = editable,
            singleLine = singleLine,
            textStyle = androidx.compose.ui.text.TextStyle(
                color = PocketColor.text,
                fontSize = rpx(24).value.sp,
            ),
            cursorBrush = SolidColor(PocketColor.blue),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 扫光效果：与列表骨架同一套。 */
private fun Modifier.shimmerSweep(shift: Float): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    drawRect(
        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
            0f to Color.Transparent,
            0.5f to Color(0x14000000),
            1f to Color.Transparent,
            startX = w * (shift - 0.3f),
            endX = w * (shift + 0.3f),
        ),
    )
}

/**
 * 作答页加载骨架（带扫光）。
 *
 * 照口袋的加载态：一张状态卡 + 两块题目卡，都是灰条占位，
 * 这样点开作业的瞬间不会白屏，视觉上也不会「跳一下」。
 */
@Composable
fun HomeworkDetailSkeleton(onBack: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "detailSkeleton")
    val shift by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Restart,
        ),
        label = "detailShimmer",
    )
    // 注意：局部函数里不能调 @Composable 的 rpx()，尺寸由调用处算好传进来，
    // 圆角用固定 8dp。
    fun bar(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp): Modifier =
        Modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFFEEF0F3))
            .shimmerSweep(shift)

    Column(Modifier.fillMaxSize().background(PocketColor.bg)) {
        DetailNavBar(title = "作业详情", subtitle = "", onBack = onBack)

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = rpx(24), vertical = rpx(12))
                .clip(RoundedCornerShape(rpx(20)))
                .background(PocketColor.white)
                .padding(rpx(24)),
        ) {
            Box(bar(rpx(260), rpx(34)))
            Spacer(Modifier.height(rpx(16)))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rpx(10))
                    .clip(RoundedCornerShape(rpx(10)))
                    .background(Color(0xFFEEF1F6))
                    .shimmerSweep(shift),
            )
            Spacer(Modifier.height(rpx(12)))
            Box(bar(rpx(180), rpx(24)))
        }

        // 只画一块题目卡：多数作业只有 1 道题，画两块反而在加载完时「缩」一下
        run {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = rpx(24), vertical = rpx(10))
                    .clip(RoundedCornerShape(rpx(20)))
                    .background(PocketColor.white)
                    .padding(rpx(28)),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(bar(rpx(120), rpx(26)))
                    Spacer(Modifier.width(rpx(12)))
                    Box(bar(rpx(160), rpx(22)))
                }
                Spacer(Modifier.height(rpx(16)))
                Box(bar(rpx(440), rpx(24)))
                Spacer(Modifier.height(rpx(10)))
                Box(bar(rpx(320), rpx(24)))
                Spacer(Modifier.height(rpx(20)))
                repeat(4) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = rpx(12))
                            .clip(RoundedCornerShape(rpx(10)))
                            .background(Color(0xFFFCFCFD))
                            .padding(horizontal = rpx(20), vertical = rpx(18)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(rpx(32))
                                .clip(CircleShape)
                                .background(Color(0xFFEEF0F3))
                                .shimmerSweep(shift),
                        )
                        Spacer(Modifier.width(rpx(14)))
                        Box(bar(rpx(360), rpx(24)))
                    }
                }
            }
        }
    }
}
