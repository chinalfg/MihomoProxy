package com.mihomobox.app.nativeui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val ComplianceBlue = Color(0xFF2E5A88)
private val ComplianceBlueSoft = Color(0xFFE3EDF7)
private val ComplianceRed = Color(0xFFB00020)
private val ComplianceRedSoft = Color(0xFFFBE9EC)

/**
 * 使用声明与合规承诺：首次打开弹一次，同意后持久保存、不再弹。
 * 勾选后才能点「同意并继续」；「不同意并退出」直接退出 App；
 * 点弹窗外 / 按返回键关不掉。
 */
@Composable
fun ComplianceDialog(onAgree: () -> Unit, onDisagree: () -> Unit) {
    var checked by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { /* 不可关闭：必须同意或退出 */ },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = LiveTheme.palette.card.copy(alpha = 0.98f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 24.dp)
                ) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(ComplianceBlueSoft)
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = null,
                            tint = ComplianceBlue,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "使用声明与合规承诺",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "使用 Mihomo Proxy 前，请认真阅读以下声明：",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                    )
                    Spacer(Modifier.height(16.dp))
                    ComplianceSection(
                        glyph = "</>",
                        title = "完全透明开源",
                        body = "本项目完全透明开源，构建脚本和完整项目源码均随发布包提供，可供审查、学习、修改和自行编译。",
                    )
                    ComplianceSection(
                        glyph = "✓",
                        title = "仅限合法用途",
                        body = "仅可用于学习研究、软件开发、网络调试、个人隐私保护，以及已经获得明确授权的网络和设备。",
                    )
                    ComplianceSection(
                        glyph = "⊘",
                        title = "禁止违法滥用",
                        body = "禁止用于未经授权的入侵、攻击、扫描、诈骗、窃取数据、侵犯隐私、传播违法内容或其他违法活动。",
                        danger = true,
                    )
                    ComplianceSection(
                        glyph = "i",
                        title = "责任说明",
                        body = "本项目不提供节点、订阅或内容服务。使用者应遵守法律法规，并自行承担配置和使用行为产生的责任。",
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { checked = !checked }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { checked = it },
                            colors = CheckboxDefaults.colors(checkedColor = ComplianceBlue),
                        )
                        Text(
                            "我已阅读、理解并同意遵守以上声明",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextMain,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDisagree) {
                            Text("不同意并退出", color = ComplianceBlue, fontSize = 15.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onAgree,
                            enabled = checked,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ComplianceBlue,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text("同意并继续", fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComplianceSection(
    glyph: String,
    title: String,
    body: String,
    danger: Boolean = false,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(if (danger) ComplianceRedSoft else ComplianceBlueSoft),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                glyph,
                fontSize = if (glyph.length > 1) 13.sp else 17.sp,
                fontWeight = FontWeight.Bold,
                color = if (danger) ComplianceRed else ComplianceBlue,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (danger) ComplianceRed else TextMain,
            )
            Spacer(Modifier.height(4.dp))
            Text(body, fontSize = 14.sp, color = TextSub, lineHeight = 20.sp)
        }
    }
}
