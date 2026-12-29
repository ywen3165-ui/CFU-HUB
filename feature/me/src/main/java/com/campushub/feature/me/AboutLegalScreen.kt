package com.campushub.feature.me

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.campushub.core.designsystem.CampusPageScaffold
import com.campushub.core.designsystem.CampusSpacing
import com.campushub.core.designsystem.FooterNote

private data class LegalSection(val title: String, val paragraphs: List<String>)

private val LEGAL_SECTIONS = listOf(
    LegalSection(
        title = "免责声明",
        paragraphs = listOf(
            "本应用为非官方第三方客户端，与赤峰大学及各校园服务提供方无隶属、授权或合作关系。",
            "课表、成绩、余额、账单与活动等信息来自各官方系统，仅供参考，最终以官方系统为准。",
            "使用本应用产生的任何后果由使用者自行承担；接口失效或学校政策调整时，请改用官方客户端。",
        ),
    ),
    LegalSection(
        title = "隐私说明",
        paragraphs = listOf(
            "本应用仅在本机运行，不连接任何自建服务器，账号、课表与账单等数据只保存在这台设备上。",
            "凭证（Cookie、Token 等）经 Android Keystore 的 AES-256-GCM 加密后落盘，应用不保存你的密码。",
            "签到、作业提交、开阀、下单等写操作仅在本人点击确认后发起；不代做、不批量提交、不模拟定位。",
            "校园码与使用码仅限本人使用，请勿截图或转发给他人。",
        ),
    ),
)

/** 「关于 → 免责声明与隐私」三级页：纯文本分段排版，不用大卡片包裹 */
@Composable
fun AboutLegalScreen(onBack: () -> Unit) {
    CampusPageScaffold(title = "免责声明与隐私", subtitle = "使用前请阅读", onBack = onBack) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            LEGAL_SECTIONS.forEach { section ->
                item(key = "title-${section.title}") {
                    Text(
                        text = section.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            start = CampusSpacing.page,
                            end = CampusSpacing.page,
                            top = 18.dp,
                            bottom = 10.dp,
                        ),
                    )
                }
                items(section.paragraphs) { paragraph ->
                    Text(
                        text = paragraph,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 23.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            start = CampusSpacing.page,
                            end = CampusSpacing.page,
                            bottom = 14.dp,
                        ),
                    )
                }
            }
            item(key = "footer") {
                Spacer(modifier = Modifier.height(4.dp))
                FooterNote("如对以上内容有疑问，请停止使用本应用并改用各服务官方客户端。")
            }
        }
    }
}
