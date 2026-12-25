package com.mihomobox.app.nativeui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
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
 * 首页状态条上方的「配置覆写」胶囊入口。
 * 已选：绿点 + 「启动 · 免流」；未选：灰点 + 「不启动」。
 */
@Composable
fun OverridePill(ov: JSONObject?, onClick: () -> Unit) {
    val on = overrideActive(ov)
    val label = if (on) {
        "启动 · " + ov?.optString("name").orEmpty().ifBlank { "已选覆写" }
    } else {
        "不启动"
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(CardColor)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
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
}

private fun queryDocName(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * 原生「配置覆写」弹窗：内置免流/不免流一键启用 + 已有脚本填入 +
 * 名称/类型/内容手动编辑 + 导入文件 / 清除 / 保存。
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
    val scripts = remember { initial?.optJSONArray("scripts") ?: JSONArray() }
    val activeName = if (overrideActive(ov)) ov?.optString("name").orEmpty() else ""
    val builtinItems = remember {
        (0 until builtins.length()).mapNotNull { builtins.optJSONObject(it) }
    }
    val scriptItems = remember {
        (0 until scripts.length()).mapNotNull { scripts.optJSONObject(it) }
    }

    var enabled by remember { mutableStateOf(ov?.optBoolean("enabled") ?: false) }
    var name by remember { mutableStateOf(ov?.optString("name") ?: "") }
    var kind by remember { mutableStateOf(ov?.optString("kind")?.ifBlank { "js" } ?: "js") }
    var content by remember { mutableStateOf(ov?.optString("content") ?: "") }
    var busy by remember { mutableStateOf(false) }

    suspend fun submit(override: JSONObject?, toastText: String? = null) {
        val body = JSONObject()
        if (override == null) body.put("override", JSONObject.NULL) else body.put("override", override)
        val res = Api.request("PUT", "/api/override", body)
        val fresh = try {
            Api.request("GET", "/api/override")
        } catch (e: Exception) {
            null
        }
        onChanged(fresh)
        val msg = toastText ?: when {
            override == null -> "已清除，入口显示不启动"
            res.optBoolean("restarted") -> "覆写已保存并重启生效"
            else -> "覆写已保存，点启动或更新订阅后生效"
        }
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val fileName = queryDocName(context, uri) ?: "override.js"
                val text = context.contentResolver.openInputStream(uri)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw Api.ApiException("读取文件失败")
                if (text.isBlank()) throw Api.ApiException("文件内容为空")
                content = text
                if (name.isBlank()) name = fileName.substringBeforeLast(".")
                kind = if (fileName.endsWith(".yaml", true) || fileName.endsWith(".yml", true)) "yaml" else "js"
                enabled = true
                Toast.makeText(context, "已导入「${fileName.substringBeforeLast(".")}」，请点保存", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            }
        }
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
                    Column(
                        Modifier
                            .heightIn(max = 560.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            "选一个内置覆写或自己填写脚本，保存后入口显示「启动」；点中间电源键启动生效，更新订阅 / 切换节点会自动沿用。不选则显示「不启动」。",
                            fontSize = 12.sp, color = TextSub,
                        )
                        Spacer(Modifier.height(8.dp))

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("启用配置覆写", fontSize = 14.sp, color = TextMain, modifier = Modifier.weight(1f))
                            Switch(checked = enabled, onCheckedChange = { enabled = it })
                        }
                        Spacer(Modifier.height(6.dp))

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
                                        "${sc.optString("content").length} 字符 · 全量覆写",
                                        fontSize = 11.sp, color = TextSub, maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))

                        if (scriptItems.isNotEmpty()) {
                            Text("已有配置覆写脚本（点击填入）", fontSize = 13.sp, color = TextSub)
                            Spacer(Modifier.height(6.dp))
                            for ((i, sc) in scriptItems.withIndex()) {
                                val scName = sc.optString("name").ifBlank { "脚本 ${i + 1}" }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, BorderColor, RoundedCornerShape(10.dp))
                                        .clickable(enabled = !busy) {
                                            val c = sc.optString("content")
                                            content = c
                                            name = scName
                                            kind = if (Regex("function\\s+main\\s*\\(").containsMatchIn(c)) "js" else "yaml"
                                            enabled = true
                                            Toast.makeText(context, "已选用「$scName」，请点保存", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        scName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextMain,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${sc.optString("content").length} 字符",
                                        fontSize = 11.sp, color = TextSub, maxLines = 1,
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }

                        Text("名称", fontSize = 13.sp, color = TextSub)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            placeholder = { Text("例如：节点统一覆写") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 15.sp),
                        )
                        Spacer(Modifier.height(10.dp))

                        Text("覆写类型", fontSize = 13.sp, color = TextSub)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "js" to "JS 脚本 · main(config)",
                                "yaml" to "YAML 片段 · 顶层键合并",
                            ).forEach { (v, label) ->
                                val on = kind == v
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (on) SoftColor else Color.Transparent)
                                        .border(
                                            1.dp,
                                            if (on) Teal else BorderColor,
                                            RoundedCornerShape(50),
                                        )
                                        .clickable(enabled = !busy) { kind = v }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        label,
                                        fontSize = 12.sp,
                                        color = if (on) TealDark else TextSub,
                                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))

                        Text("覆写内容", fontSize = 13.sp, color = TextSub)
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it },
                            placeholder = { Text("JS: function main(config) { ... return config }\nYAML: 直接写要覆盖的配置键") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 6,
                            maxLines = 12,
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            ),
                        )
                        Spacer(Modifier.height(8.dp))

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            submit(null, "已清除，入口显示不启动")
                                            onDismiss()
                                        } catch (e: Exception) {
                                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                            ) { Text("清除", color = Color(0xFFC62828), fontSize = 13.sp) }
                            TextButton(
                                enabled = !busy,
                                onClick = { filePicker.launch(arrayOf("*/*")) },
                            ) { Text("导入文件", color = TealDark, fontSize = 13.sp) }
                            Spacer(Modifier.weight(1f))
                            TextButton(enabled = !busy, onClick = onDismiss) {
                                Text("取消", color = TextSub, fontSize = 13.sp)
                            }
                            Button(
                                enabled = !busy,
                                onClick = {
                                    val payload = JSONObject()
                                        .put("name", name.trim().ifBlank { if (content.isNotBlank()) "自定义覆写" else "" })
                                        .put("enabled", enabled)
                                        .put("kind", kind)
                                        .put("content", content)
                                    scope.launch {
                                        busy = true
                                        try {
                                            submit(payload)
                                            onDismiss()
                                        } catch (e: Exception) {
                                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            ) { Text(if (busy) "保存中…" else "保存") }
                        }
                    }
                }
            }
        }
    }
}
