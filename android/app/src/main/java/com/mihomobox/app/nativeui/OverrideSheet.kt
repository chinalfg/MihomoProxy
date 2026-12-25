package com.mihomobox.app.nativeui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** 全局覆写是否处于「已选并启用」状态。 */
internal fun overrideActive(ov: JSONObject?): Boolean =
    ov != null && ov.optBoolean("enabled") && ov.optString("content").isNotBlank()

/**
 * 首页「配置覆写」胶囊入口（与网络检测胶囊上下排列、同宽对齐）。
 * 已选：绿点 + 「启动 · 免流」；未选：灰点 + 「不启动」。
 */
@Composable
fun OverridePill(ov: JSONObject?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val on = overrideActive(ov)
    val label = if (on) {
        "启动 · " + ov?.optString("name").orEmpty().ifBlank { "已选覆写" }
    } else {
        "不启动"
    }
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(CardColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (on) Color(0xFF2ECC71) else Color(0xFFB0B7C3))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 13.sp,
            color = if (on) TealDark else TextSub,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
        Text(" ›", color = TextSub, fontSize = 13.sp, maxLines = 1)
    }
}

/**
 * 原生「配置覆写」弹窗：只能选内置覆写（一键启用/取消），不可编辑、不能上传。
 */
@Composable
fun OverrideDialog(
    initial: JSONObject?,
    onDismiss: () -> Unit,
    onChanged: (JSONObject?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ov = remember { initial?.optJSONObject("override") }
    val builtins = remember { initial?.optJSONArray("builtins") ?: JSONArray() }
    val activeName = if (overrideActive(ov)) ov?.optString("name").orEmpty() else ""
    val builtinItems = remember {
        (0 until builtins.length()).mapNotNull { builtins.optJSONObject(it) }
    }
    var busy by remember { mutableStateOf(false) }

    suspend fun submit(override: JSONObject?, toastText: String) {
        val body = JSONObject()
        if (override == null) body.put("override", JSONObject.NULL) else body.put("override", override)
        Api.request("PUT", "/api/override", body)
        val fresh = try {
            Api.request("GET", "/api/override")
        } catch (e: Exception) {
            null
        }
        onChanged(fresh)
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
    }

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = CardColor,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "配置覆写",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextMain,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(enabled = !busy, onClick = onDismiss) {
                            Text("关闭", color = TextSub)
                        }
                    }
                    Text(
                        if (activeName.isNotBlank()) {
                            "当前启用：「$activeName」。点电源键启动生效，更新订阅 / 切换节点会自动沿用；再点一次已选的取消。"
                        } else {
                            "当前未启用。选一个内置覆写一键启用，点电源键启动生效。"
                        },
                        fontSize = 12.sp, color = TextSub,
                    )
                    Spacer(Modifier.height(10.dp))

                    Text("内置覆写（一键启用）", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (sc in builtinItems) {
                            val scName = sc.optString("name")
                            val isActive = activeName.isNotBlank() && activeName == scName
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isActive) SoftColor else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (isActive) Teal else BorderColor,
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable(enabled = !busy) {
                                        scope.launch {
                                            busy = true
                                            try {
                                                if (isActive) {
                                                    submit(null, "已取消，入口显示不启动")
                                                } else {
                                                    val payload = JSONObject()
                                                        .put("name", scName)
                                                        .put("enabled", true)
                                                        .put("kind", "js")
                                                        .put("content", sc.optString("content"))
                                                    submit(payload, "已启用「$scName」")
                                                }
                                                onDismiss()
                                            } catch (e: Exception) {
                                                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                    .padding(12.dp),
                            ) {
                                Text(
                                    scName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isActive) TealDark else TextMain,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (isActive) "已启用 · 点按取消" else "${sc.optString("content").length} 字符 · 全量覆写",
                                    fontSize = 11.sp, color = TextSub, maxLines = 1,
                                )
                            }
                        }
                    }
                    if (builtinItems.isEmpty()) {
                        Text("暂无内置覆写", fontSize = 13.sp, color = TextSub)
                    }
                }
            }
        }
    }
}
