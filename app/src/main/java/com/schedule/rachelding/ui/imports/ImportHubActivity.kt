package com.schedule.rachelding.ui.imports

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.schedule.rachelding.data.imports.RecentSchools
import com.schedule.rachelding.data.imports.SchoolCatalog
import com.schedule.rachelding.data.imports.SchoolEntry

/**
 * 教务导入中心：学校选择 → 导入方式 → 抓取。
 *
 * 目前只有两所学校真正接通业务：
 *  · 天津工业大学（jwxs.tiangong.edu.cn）
 *  · 梧州学院（jwxt.gxuwz.edu.cn，就是原来那条金智通道）
 * 其余学校先占位：选中会记住（学习页同步显示），但点导入会提示暂未适配，
 * 想折腾的走「通用导入」自己填地址。
 */
class ImportHubActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val catalog = SchoolCatalog(this)
        val recent = RecentSchools(this)

        setContent {
            MaterialTheme {
                var recentNames by remember { mutableStateOf(recent.list()) }
                var helpVisible by remember { mutableStateOf(false) }

                if (helpVisible) {
                    ImportHelpDialog(onDismiss = { helpVisible = false })
                }

                SchoolPickerScreen(
                    catalog = catalog,
                    recentNames = recentNames,
                    onBack = { finish() },
                    onPick = { school -> pickSchool(school, recent, catalog) },
                    onGeneric = {
                        startActivity(
                            Intent(this, QiangzhiImportActivity::class.java)
                                .putExtra(QiangzhiImportActivity.EXTRA_BASE_URL, "")
                        )
                    },
                    onHelp = { helpVisible = true },
                )
            }
        }
    }

    private fun pickSchool(school: SchoolEntry, recent: RecentSchools, catalog: SchoolCatalog) {
        // 记住选择：学习页读同一个键显示学校名
        getSharedPreferences("import_school", MODE_PRIVATE)
            .edit().putString("name", school.n).putString("domain", school.d).apply()
        recent.push(school.n)

        val domain = school.d
        if (domain.isBlank()) {
            Toast.makeText(this, "「${school.n}」还没有教务地址，用下面「通用导入」自己填一个", Toast.LENGTH_LONG).show()
            return
        }
        when (school.n) {
            "天津工业大学", "梧州学院", "梧州职业学院" -> {
                startActivity(
                    Intent(this, QiangzhiImportActivity::class.java)
                        .putExtra(QiangzhiImportActivity.EXTRA_BASE_URL, domain)
                )
            }
            else -> Toast.makeText(
                this,
                "「${school.n}」已选好，但这所学校的导入规则还没适配，暂时只能看界面",
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

@Composable
private fun ImportHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("知道了") } },
        title = { Text("导入帮助", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                HelpLine("1", "先在上面的搜索框找到自己的学校。")
                HelpLine("2", "点进去会打开学校教务的登录页，用学号密码正常登录。")
                HelpLine("3", "登录后回到导入页，点「抓取课表」，等它自己解析。")
                HelpLine("4", "解析完会问你导入什么：只导入课表，或课表 + 成绩 + 考试。")
                Spacer(Modifier.height(10.dp))
                Text(
                    "常见问题：\n" +
                        "· 页面提示「请在微信中打开」：多数学号系统只是校验浏览器标识，本页已经伪装成微信内置浏览器。\n" +
                        "· 抓不到课表：先手动在教务里点开「学期理论课表」，再回来抓。\n" +
                        "· 学校搜不到：用底部的「通用导入」直接填教务地址。\n" +
                        "· 校内网限制：部分学校只能校园网访问，连上校园 Wi-Fi 或 VPN 再试。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    )
}

@Composable
private fun HelpLine(no: String, text: String) {
    Row(Modifier.padding(vertical = 4.dp)) {
        Text(no, fontWeight = FontWeight.Bold, modifier = Modifier.width(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
