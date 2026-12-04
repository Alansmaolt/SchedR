package com.schedule.rachelding.ui.imports

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.schedule.rachelding.data.imports.ImportSystem
import com.schedule.rachelding.data.imports.SchoolCatalog
import com.schedule.rachelding.data.imports.SchoolEntry

private val Bg = Color(0xFF15151A)
private val CardBg = Color(0xFF232329)
private val DimText = Color(0xFF8A8A93)

private fun systemColor(s: ImportSystem): Color = when (s) {
    ImportSystem.ZHENGFANG -> Color(0xFF5B6BD6)
    ImportSystem.QIANGZHI -> Color(0xFF4F8AE0)
    ImportSystem.JINZHI -> Color(0xFF3F9C8A)
    ImportSystem.EAMS -> Color(0xFF4A6FD4)
    ImportSystem.QINGGUO -> Color(0xFF7A63C9)
    ImportSystem.CXJW -> Color(0xFF3D8FC4)
    else -> Color(0xFFC08A3E)
}

/**
 * 教务系统导入 · 学校选择。
 *
 * 版式对着星课程表抄：搜索框 / 最近使用 / 按拼音首字母分组 / 右侧字母索引 /
 * 每个学校右侧一枚系统类型胶囊 / 右下角「导入帮助」/ 底部「通用导入」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchoolPickerScreen(
    catalog: SchoolCatalog,
    recentNames: List<String>,
    onBack: () -> Unit,
    onPick: (SchoolEntry) -> Unit,
    onGeneric: () -> Unit,
    onHelp: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val sections = remember { catalog.sections }
    val results = remember(query) { if (query.isBlank()) emptyList() else catalog.search(query) }

    // 字母 → 列表下标（用于右侧索引跳转）
    val indexMap = remember(sections) {
        val m = HashMap<String, Int>()
        var i = 0
        if (recentNames.isNotEmpty()) i += 2
        sections.forEach { (letter, items) ->
            m[letter] = i
            i += 1 + items.size
        }
        m
    }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = { Text("教务系统导入", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { listState.scrollToItem(0) } }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "回到顶部")
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = Bg) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A2A3A))
                        .clickable { onGeneric() }
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Public, null, tint = Color(0xFF9BA9FF), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("没找到学校？进入通用导入", color = Color(0xFF9BA9FF), fontWeight = FontWeight.Medium)
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索学校名称", color = DimText) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = DimText) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardBg,
                        unfocusedContainerColor = CardBg,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )

                if (query.isNotBlank()) {
                    // 搜索结果：平铺，不分字母
                    LazyColumn(Modifier.fillMaxSize()) {
                        if (results.isEmpty()) {
                            item {
                                Text(
                                    "没有匹配「$query」的学校，试试「通用导入」",
                                    color = DimText,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                        items(results, key = { it.n }) { s ->
                            SchoolRow(s, onClick = { onPick(s) }, showDivider = true)
                        }
                    }
                } else {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        if (recentNames.isNotEmpty()) {
                            item(key = "hdr-recent") { SectionHeader("最近使用") }
                            item(key = "recent") {
                                RecentCard(
                                    names = recentNames,
                                    catalog = catalog,
                                    onPick = onPick,
                                )
                            }
                        }
                        sections.forEach { (letter, items) ->
                            item(key = "hdr-$letter") { SectionHeader(letter) }
                            item(key = "card-$letter") {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = CardBg),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 2.dp),
                                ) {
                                    Column {
                                        items.forEachIndexed { i, s ->
                                            SchoolRow(s, onClick = { onPick(s) }, showDivider = i < items.size - 1)
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "tail") { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }

            // 右侧字母索引
            if (query.isBlank()) {
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp, top = 40.dp, bottom = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    catalog.letters.forEach { l ->
                        Text(
                            l,
                            color = Color(0xFF6E6E78),
                            fontSize = 10.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    indexMap[l]?.let { idx -> scope.launch { listState.scrollToItem(idx) } }
                                }
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            // 右下角：导入帮助
            Surface(
                color = Color(0xFF2A2A33),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 16.dp)
                    .clickable { onHelp() },
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.HelpOutline, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("导入帮助", color = Color.White, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = DimText,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 22.dp, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun RecentCard(
    names: List<String>,
    catalog: SchoolCatalog,
    onPick: (SchoolEntry) -> Unit,
) {
    val entries = names.mapNotNull { catalog.find(it) ?: SchoolEntry(it) }
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
    ) {
        Column {
            entries.forEachIndexed { i, s ->
                SchoolRow(s, onClick = { onPick(s) }, showDivider = i < entries.size - 1, showBadgeIcon = true)
            }
        }
    }
}

@Composable
private fun SchoolRow(
    s: SchoolEntry,
    onClick: () -> Unit,
    showDivider: Boolean,
    showBadgeIcon: Boolean = false,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (showBadgeIcon) Color(0xFF2F2F38) else Color(0xFF2A2A32)),
                contentAlignment = Alignment.Center,
            ) {
                if (showBadgeIcon) {
                    Icon(
                        Icons.Outlined.School,
                        null,
                        tint = Color(0xFFB9B9C4),
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text(
                        s.n.take(1),
                        color = Color(0xFFB9B9C4),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                s.n,
                color = Color(0xFFEDEDF2),
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (s.hasDomain) {
                val sys = s.system
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(systemColor(sys).copy(alpha = 0.22f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(sys.label, color = systemColor(sys), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                null,
                tint = Color(0xFF5C5C66),
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = Color(0xFF2E2E36),
                modifier = Modifier.padding(start = 64.dp),
            )
        }
    }
}
