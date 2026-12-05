package com.schedule.rachelding.ui.homework

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.xuexitong.homework.HomeworkDetail
import com.schedule.rachelding.data.xuexitong.homework.HomeworkQuestion
import com.schedule.rachelding.data.xuexitong.homework.QuestionKind
import com.schedule.rachelding.data.xuexitong.homework.QuestionOption
import com.schedule.rachelding.ui.glass.liquidPress
import com.schedule.rachelding.ui.theme.cds.CdsBorder
import com.schedule.rachelding.ui.theme.cds.CdsRadius
import com.schedule.rachelding.ui.theme.cds.CdsRole
import com.schedule.rachelding.ui.theme.cds.CdsSpace
import com.schedule.rachelding.ui.theme.cds.CdsSurface
import com.schedule.rachelding.ui.theme.cds.CdsText
import com.schedule.rachelding.ui.theme.cds.CdsType

/**
 * 作答页。
 *
 * 只做一件事：把题目渲染出来、把答案收集到 `answers`、交给 ViewModel。
 * 提交策略是**两段式**：暂存（幂等）→ 人确认 → 正式交卷，中间不让程序自己决定。
 */
@Composable
fun HomeworkDetailScreen(
    detail: HomeworkDetail,
    submitting: Boolean,
    message: String?,
    messageIsError: Boolean,
    onBack: () -> Unit,
    onSaveDraft: (Map<String, String>) -> Unit,
    onSubmit: (Map<String, String>) -> Unit,
    onConsumeMessage: () -> Unit,
    /** 上传图片：题号 + 字节。 */
    onUploadImage: (String, ByteArray) -> Unit = { _, _ -> },
    /** 打开附件（交给宿主用浏览器）。 */
    onOpenAttachment: (String) -> Unit = {},
    attachmentEvent: HomeworkUiState.AttachmentEvent? = null,
    onConsumeAttachment: () -> Unit = {},
    /** 只读页里点「尝试重做」。 */
    onRedo: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var pickFor by remember { mutableStateOf<String?>(null) }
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
    // 上传成功后把 <p><img></p> 拼进那道题的答案（必须放在 answers 之后）
    LaunchedEffect(attachmentEvent) {
        val e = attachmentEvent ?: return@LaunchedEffect
        val cur = answers[e.questionId].orEmpty()
        answers[e.questionId] = if (cur.isBlank()) e.html else cur + e.html
        onConsumeAttachment()
    }
    var confirmSubmit by remember { mutableStateOf(false) }
    val answered = answers.count { it.value.isNotBlank() }

    Column(
        Modifier
            .fillMaxSize()
            .background(CdsSurface.s0)
            .imePadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "‹",
                color = CdsText.primary,
                fontSize = CdsType.display,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CdsRadius.shapePill)
                    .liquidPress(pressedScale = 0.94f, onClick = onBack)
                    .padding(start = CdsSpace.sm),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    detail.title,
                    color = CdsText.primary,
                    fontSize = CdsType.title,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    listOfNotNull(
                        detail.courseName.takeIf { it.isNotBlank() },
                        "已答 $answered/${detail.questions.size}",
                        detail.deadlineText.takeIf { it.isNotBlank() },
                    ).joinToString(" · "),
                    color = CdsText.muted,
                    fontSize = CdsType.caption,
                )
            }
        }

        if (message != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs)
                    .clip(CdsRadius.shapeLg)
                    .background(if (messageIsError) CdsRole.dangerSoft else CdsRole.successSoft)
                    .padding(CdsSpace.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    message,
                    color = if (messageIsError) CdsRole.danger else CdsRole.success,
                    fontSize = CdsType.bodySm,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "×",
                    color = CdsText.muted,
                    fontSize = CdsType.label,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CdsRadius.shapePill)
                        .liquidPress(pressedScale = 0.9f, onClick = onConsumeMessage)
                        .padding(start = CdsSpace.sm),
                )
            }
        }

        if (detail.readOnly) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.sm)
                    .clip(CdsRadius.shapeLg)
                    .background(CdsRole.warningSoft)
                    .padding(CdsSpace.md),
            ) {
                Column {
                    Text(
                        "这是只读详情页（已提交或已批阅），超星没有下发提交表单，只能看不能交。",
                        color = CdsRole.warning,
                        fontSize = CdsType.bodySm,
                    )
                    Spacer(Modifier.height(CdsSpace.sm))
                    Text(
                        "尝试重做",
                        color = CdsRole.info,
                        fontSize = CdsType.caption,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(CdsRadius.shapePill)
                            .liquidPress(pressedScale = 0.94f, onClick = onRedo)
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                    )
                }
            }
        }

        if (detail.attachments.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.xs),
                verticalArrangement = Arrangement.spacedBy(CdsSpace.xs),
            ) {
                Text("附件 ${detail.attachments.size} 个", color = CdsText.muted, fontSize = CdsType.caption)
                detail.attachments.forEach { att ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(CdsRadius.shapeLg)
                            .background(CdsSurface.s1)
                            .liquidPress(
                                enabled = att.href.isNotBlank(),
                                pressedScale = 0.99f,
                                onClick = { if (att.href.isNotBlank()) onOpenAttachment(att.href) },
                            )
                            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            att.name,
                            color = CdsText.primary,
                            fontSize = CdsType.bodySm,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            listOfNotNull(att.type.takeIf { it.isNotBlank() },
                                att.size.takeIf { it.isNotBlank() }).joinToString(" · "),
                            color = CdsText.muted,
                            fontSize = CdsType.caption,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = CdsSpace.lg,
                end = CdsSpace.lg,
                top = CdsSpace.sm,
                bottom = CdsSpace.xxl,
            ),
            verticalArrangement = Arrangement.spacedBy(CdsSpace.md),
        ) {
            items(detail.questions, key = { it.questionId.ifBlank { it.index.toString() } }) { q ->
                QuestionBlock(
                    question = q,
                    value = answers[q.questionId].orEmpty(),
                    editable = !detail.readOnly,
                    canUpload = detail.upload.ready,
                    onChange = { answers[q.questionId] = it },
                    onPickImage = {
                        pickFor = q.questionId
                        picker.launch("image/*")
                    },
                )
            }
            if (detail.questions.isEmpty() && detail.fallbackText.isNotBlank()) {
                item {
                    Text(detail.fallbackText, color = CdsText.secondary, fontSize = CdsType.bodySm)
                }
            }
        }

        if (!detail.readOnly) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .background(CdsSurface.s2)
                    .padding(horizontal = CdsSpace.lg, vertical = CdsSpace.md),
                horizontalArrangement = Arrangement.spacedBy(CdsSpace.md),
            ) {
                ActionButton(
                    text = if (submitting) "处理中…" else "暂存",
                    filled = false,
                    enabled = !submitting,
                    modifier = Modifier.weight(1f),
                    onClick = { onSaveDraft(answers.toMap()) },
                )
                ActionButton(
                    text = if (submitting) "处理中…" else "提交作业",
                    filled = true,
                    enabled = !submitting,
                    modifier = Modifier.weight(1f),
                    onClick = { confirmSubmit = true },
                )
            }
        }
    }

    if (confirmSubmit) {
        AlertDialog(
            onDismissRequest = { confirmSubmit = false },
            title = { Text("确认提交作业") },
            text = {
                Text(
                    "提交后超星通常不允许再改（部分作业支持重交）。\n" +
                        "已答 $answered/${detail.questions.size} 题。\n" +
                        "建议先用「暂存」验证一次，确认无误再交卷。",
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

@Composable
private fun QuestionBlock(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    canUpload: Boolean,
    onChange: (String) -> Unit,
    onPickImage: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(CdsRadius.shapeXxl)
            .background(CdsSurface.s2)
            .padding(CdsSpace.lg),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "${question.index}.",
                color = CdsText.muted,
                fontSize = CdsType.bodySm,
                modifier = Modifier.width(CdsSpace.xl),
            )
            Text(
                question.stem.ifBlank { "（题干为空）" },
                color = CdsText.primary,
                fontSize = CdsType.body,
                modifier = Modifier.weight(1f),
            )
            question.score?.let {
                Spacer(Modifier.width(CdsSpace.sm))
                Text("${it.toInt()} 分", color = CdsText.muted, fontSize = CdsType.caption)
            }
        }

        Spacer(Modifier.height(CdsSpace.md))

        when (question.kind) {
            QuestionKind.SINGLE, QuestionKind.MULTI, QuestionKind.JUDGE ->
                ChoiceAnswers(question, value, editable, onChange)
            QuestionKind.FILL -> FillAnswer(question, value, editable, onChange)
            else -> EssayAnswer(value, editable, onChange)
        }

        if (editable && canUpload &&
            (question.kind == QuestionKind.ESSAY || question.kind == QuestionKind.FILL)
        ) {
            Spacer(Modifier.height(CdsSpace.sm))
            Text(
                "＋ 插入图片",
                color = CdsRole.info,
                fontSize = CdsType.caption,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .clip(CdsRadius.shapePill)
                    .liquidPress(pressedScale = 0.94f, onClick = onPickImage)
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
            )
        }
    }
}

@Composable
private fun ChoiceAnswers(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    onChange: (String) -> Unit,
) {
    val options = if (question.kind == QuestionKind.JUDGE && question.options.isEmpty()) {
        listOf(
            QuestionOption(key = "true", label = "对", text = "正确"),
            QuestionOption(key = "false", label = "错", text = "错误"),
        )
    } else {
        question.options
    }
    val selected = value.replace(Regex("[,\\s、，]"), "")

    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
        options.forEach { opt ->
            val checked = if (question.kind == QuestionKind.MULTI) {
                selected.contains(opt.key)
            } else {
                selected == opt.key
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(CdsRadius.shapeLg)
                    .background(if (checked) CdsRole.infoSoft else CdsSurface.s1)
                    .liquidPress(
                        enabled = editable,
                        pressedScale = 0.99f,
                        onClick = {
                            if (editable) {
                                if (question.kind == QuestionKind.MULTI) {
                                    val letter = opt.key.firstOrNull()
                                    if (letter != null) {
                                        val merged = if (checked) {
                                            selected.filterNot { it == letter }
                                        } else {
                                            selected + letter
                                        }
                                        onChange(
                                            merged.toSet().sorted().joinToString(""),
                                        )
                                    }
                                } else {
                                    onChange(opt.key)
                                }
                            }
                        },
                    )
                    .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(if (question.kind == QuestionKind.MULTI) CdsRadius.shapeSm else CircleShape)
                        .background(if (checked) CdsRole.info else CdsSurface.s3)
                        .border(1.dp, if (checked) CdsRole.info else CdsBorder.normal,
                            if (question.kind == QuestionKind.MULTI) CdsRadius.shapeSm else CircleShape),
                )
                Spacer(Modifier.width(CdsSpace.sm))
                Text(
                    "${opt.label}. ${opt.text}".trim(),
                    color = CdsText.primary,
                    fontSize = CdsType.bodySm,
                )
            }
        }
    }
}

@Composable
private fun FillAnswer(
    question: HomeworkQuestion,
    value: String,
    editable: Boolean,
    onChange: (String) -> Unit,
) {
    val blanks = question.blanks.coerceAtLeast(1)
    val parts = value.split("|")
    Column(verticalArrangement = Arrangement.spacedBy(CdsSpace.sm)) {
        for (i in 0 until blanks) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "第 ${i + 1} 空",
                    color = CdsText.muted,
                    fontSize = CdsType.caption,
                    modifier = Modifier.width(52.dp),
                )
                EditField(
                    value = parts.getOrNull(i).orEmpty(),
                    placeholder = "填写答案",
                    singleLine = true,
                    editable = editable,
                    modifier = Modifier.weight(1f),
                    onChange = { text ->
                        val next = MutableList(blanks) { parts.getOrNull(it).orEmpty() }
                        next[i] = text
                        onChange(next.joinToString("|"))
                    },
                )
            }
        }
    }
}

@Composable
private fun EssayAnswer(value: String, editable: Boolean, onChange: (String) -> Unit) {
    EditField(
        value = value,
        placeholder = "作答内容",
        singleLine = false,
        editable = editable,
        modifier = Modifier.fillMaxWidth(),
        onChange = onChange,
    )
}

@Composable
private fun EditField(
    value: String,
    placeholder: String,
    singleLine: Boolean,
    editable: Boolean,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    Box(
        modifier
            .heightIn(min = if (singleLine) 48.dp else 120.dp)
            .clip(CdsRadius.shapeLg)
            .background(CdsSurface.s1)
            .padding(horizontal = CdsSpace.md, vertical = CdsSpace.sm),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = CdsText.muted, fontSize = CdsType.bodySm)
        }
        BasicTextField(
            value = value,
            onValueChange = { if (editable) onChange(it) },
            enabled = editable,
            singleLine = singleLine,
            textStyle = androidx.compose.ui.text.TextStyle(
                color = CdsText.primary,
                fontSize = CdsType.body,
            ),
            cursorBrush = SolidColor(CdsRole.info),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ActionButton(
    text: String,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(CdsRadius.shapePill)
            .background(if (filled) CdsRole.info else CdsSurface.s3)
            .liquidPress(enabled = enabled, pressedScale = 0.97f, onClick = onClick)
            .padding(vertical = CdsSpace.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (filled) androidx.compose.ui.graphics.Color.White else CdsText.primary,
            fontSize = CdsType.body,
            fontWeight = FontWeight.Medium,
        )
    }
}
