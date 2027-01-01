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

/**
 * 上传配置（同 旧版界面 importProfileFromFile）：选本地文件 → 生成一条订阅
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

