package com.mihomobox.app.nativeui

import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 全局覆写是否处于「已选并启用」状态。 */
internal fun overrideActive(ov: JSONObject?): Boolean =
    ov != null && ov.optBoolean("enabled") && ov.optString("content").isNotBlank()

/**
 * 上传配置（同 Web 壳 importProfileFromFile）：选本地文件 → 生成一条订阅
 * （POST /api/profiles/import），不再直接启用为全局覆写盖住当前配置。
 * 文件内容是单条 http(s) 链接时按链接导入，其余按 YAML/订阅内容导入。
 * 返回启动选文件器的 lambda；成功回调后订阅页刷新列表。
 */
@Composable
fun rememberConfigFilePicker(onUploaded: (JSONObject?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        AppScope.launch {
            try {
                val (fileName, text) = withContext(Dispatchers.IO) {
                    var name = "上传配置"
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (i >= 0 && c.moveToFirst()) name = c.getString(i) ?: name
                    }
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw Exception("读取文件失败")
                    if (bytes.size > 2 * 1024 * 1024) throw Exception("文件太大（上限 2MB）")
                    name to bytes.toString(Charsets.UTF_8)
                }
                if (text.isBlank()) throw Exception("文件内容为空")
                val display = fileName.substringBeforeLast('.').trim()
                val trimmed = text.trim()
                val isUrl = Regex("^https?://\\S+$").matches(trimmed)
                val payload = JSONObject().put("name", display.ifBlank { "上传配置" })
                if (isUrl) payload.put("url", trimmed) else payload.put("content", text)
                Api.request("POST", "/api/profiles/import", payload, 60_000)
                Toast.makeText(
                    context,
                    "已从文件导入「${display.ifBlank { "配置" }}」",
                    Toast.LENGTH_SHORT,
                ).show()
                onUploaded(null)
            } catch (e: Exception) {
                showErrorToast(context, e)
            }
        }
    }
    return {
        try { launcher.launch(arrayOf("*/*")) }
        catch (e: Exception) { Toast.makeText(context, "打不开文件选择器", Toast.LENGTH_SHORT).show() }
    }
}

/** 首页覆写框：免流 / 不免流并排等宽，点选启用对应内置覆写，选中高亮。 */
@Composable
fun OverrideBox(label: String, selected: Boolean, busy: Boolean, modifier: Modifier = Modifier, onEdit: () -> Unit = {}, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) SoftColor else CardColor)
            .border(1.dp, if (selected) Teal else GlassBorder, RoundedCornerShape(16.dp))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (selected) Color(0xFF2ECC71) else Color(0xFFB0B7C3))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 15.sp,
            color = if (selected) TealDark else TextMain,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
        )
        Text(" 配置", fontSize = 13.sp, color = TextSub, maxLines = 1)
        if (selected) Text(" ✓", fontSize = 13.sp, color = TealDark, fontWeight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(if (selected) Color.White.copy(alpha = 0.45f) else SoftColor)
                .clickable(enabled = !busy, onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Edit, contentDescription = "编辑配置", tint = TealDark, modifier = Modifier.size(15.dp)) }
    }
}

/**
 * 原生「配置覆写」弹窗：内置覆写一键填入、已有脚本点击填入，
 * 名称 / 类型 / 内容可编辑，保存并启用走 PUT /api/override。
 */
@Composable
fun OverrideDialog(
    initial: JSONObject?,
    prefillName: String? = null,
    onDismiss: () -> Unit,
    onChanged: (JSONObject?) -> Unit,
) {
    val context = LocalContext.current
    val ov = remember { initial?.optJSONObject("override") }
    val builtins = remember { initial?.optJSONArray("builtins") ?: JSONArray() }
    val scripts = remember { initial?.optJSONArray("scripts") ?: JSONArray() }
    val builtinItems = remember { (0 until builtins.length()).mapNotNull { builtins.optJSONObject(it) } }
    val scriptItems = remember { (0 until scripts.length()).mapNotNull { scripts.optJSONObject(it) } }
    var busy by remember { mutableStateOf(false) }
    // 预填：当前覆写就是该配置时用当前内容（改过的版本），否则用内置原文
    val prefillBuiltin = remember { builtinItems.firstOrNull { it.optString("name") == prefillName } }
    val useCurrent = prefillName == null || ov?.optString("name") == prefillName
    var name by remember { mutableStateOf(if (useCurrent) ov?.optString("name").orEmpty() else prefillName.orEmpty()) }
    var kind by remember { mutableStateOf((if (useCurrent) ov?.optString("kind") else prefillBuiltin?.optString("kind")).let { if (it == "yaml" || it == "full") it else "js" }) }
    var content by remember { mutableStateOf(if (useCurrent) ov?.optString("content").orEmpty() else prefillBuiltin?.optString("content").orEmpty()) }
    suspend fun submit(override: JSONObject?, toastText: String) {
        val body = JSONObject()
        if (override == null) body.put("override", JSONObject.NULL) else body.put("override", override)
        val res = Api.request("PUT", "/api/override", body)
        val fresh = try { Api.request("GET", "/api/override") } catch (e: Exception) { null }
        onChanged(fresh)
        val warnings = res.optJSONArray("warnings")
        val warn = if (warnings != null && warnings.length() > 0) {
            warnings.optString(0)
        } else ""
        Toast.makeText(
            context,
            if (warn.isNotBlank()) "$toastText（$warn）" else toastText,
            if (warn.isNotBlank()) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
        ).show()
    }

    @Composable
    fun fieldColors() = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextMain, unfocusedTextColor = TextMain,
        focusedBorderColor = Teal, unfocusedBorderColor = BorderColor,
        cursorColor = Teal,
        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    )

    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = LiveTheme.palette.card.copy(alpha = 0.92f),
                border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("配置覆写", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            color = TextMain, modifier = Modifier.weight(1f))
                        TextButton(enabled = !busy, onClick = onDismiss) { Text("关闭", color = TextSub) }
                    }
                    Spacer(Modifier.height(6.dp))

                    Text("内置覆写（一键启用）", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (sc in builtinItems) {
                            val scName = sc.optString("name")
                            val isActive = name == scName && content == sc.optString("content")
                            Column(
                                Modifier.weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isActive) SoftColor else Color.Transparent)
                                    .border(1.dp, if (isActive) Teal else BorderColor, RoundedCornerShape(14.dp))
                                    .clickable(enabled = !busy) {
                                        name = scName; kind = sc.optString("kind").ifBlank { "js" }; content = sc.optString("content")
                                    }
                                    .padding(12.dp),
                            ) {
                                Text(scName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (isActive) TealDark else TextMain, maxLines = 1)
                                Spacer(Modifier.height(2.dp))
                                Text("${sc.optString("content").length} 字符 · " + if (sc.optString("kind") == "full") "完整配置" else "全量覆写",
                                    fontSize = 11.sp, color = TextSub, maxLines = 1)
                            }
                        }
                    }
                    if (builtinItems.isEmpty()) Text("暂无内置覆写", fontSize = 13.sp, color = TextSub)

                    if (scriptItems.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text("已有配置覆写脚本（点击填入）", fontSize = 13.sp, color = TextSub)
                        Spacer(Modifier.height(6.dp))
                        for (sc in scriptItems) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                                    .clickable(enabled = !busy) {
                                        name = sc.optString("name"); kind = "js"
                                        content = sc.optString("content")
                                    }
                                    .padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(sc.optString("name"), fontSize = 14.sp, color = TextMain,
                                    modifier = Modifier.weight(1f), maxLines = 1)
                                Text("${sc.optString("content").length} 字符", fontSize = 12.sp, color = TextSub)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("名称", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        shape = RoundedCornerShape(10.dp), colors = fieldColors(),
                    )

                    Spacer(Modifier.height(14.dp))
                    Text("覆写类型", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((k, label) in listOf("js" to "JS 脚本", "yaml" to "YAML 片段", "full" to "完整配置 · 直接启动")) {
                            val on = kind == k
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(if (on) SoftColor else Color.Transparent)
                                    .border(1.dp, if (on) Teal else BorderColor, RoundedCornerShape(50))
                                    .clickable(enabled = !busy) { kind = k }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(label, fontSize = 13.sp, color = if (on) TealDark else TextMain, maxLines = 1)
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(if (kind == "full") "完整配置内容" else "覆写内容", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = content, onValueChange = { content = it },
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                        shape = RoundedCornerShape(10.dp), colors = fieldColors(),
                    )

                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !busy, modifier = Modifier.weight(1f),
                            onClick = {
                                AppScope.launch {
                                    busy = true
                                    try { submit(null, "已取消覆写，可直接启动"); onDismiss() }
                                    catch (e: Exception) { showErrorToast(context, e) }
                                    finally { busy = false }
                                }
                            },
                        ) { Text("取消启用", color = TextSub) }
                        Button(
                            enabled = !busy, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            onClick = {
                                AppScope.launch {
                                    busy = true
                                    try {
                                        if (content.isBlank()) {
                                            // 不选配置也能启动：清掉覆写，订阅原样生效
                                            submit(null, "未选覆写，可直接启动")
                                            onDismiss()
                                            return@launch
                                        }
                                        val payload = JSONObject()
                                            .put("name", name.trim().ifBlank { "未命名" })
                                            .put("enabled", true)
                                            .put("kind", kind)
                                            .put("content", content)
                                        submit(payload, "已保存并启用「${name.trim().ifBlank { "未命名" }}」")
                                        onDismiss()
                                    } catch (e: Exception) { showErrorToast(context, e) }
                                    finally { busy = false }
                                }
                            },
                        ) { Text(if (content.isBlank()) "无覆写直接启动" else "保存并启用") }
                    }
                }
            }
        }
    }
}
