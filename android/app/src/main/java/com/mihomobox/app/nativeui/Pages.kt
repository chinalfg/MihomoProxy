package com.mihomobox.app.nativeui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.mihomobox.app.MainActivity
import kotlinx.coroutines.launch
import org.json.JSONObject

// ---------------------------------------------------------------- 代理页

private data class ProxyGroup(val name: String, val type: String, val now: String, val all: List<String>)

private val GROUP_TYPES = setOf("Selector", "URLTest", "Fallback", "LoadBalance", "Smart", "Relay")

@Composable
fun ProxiesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<ProxyGroup>?>(null) }
    var delays by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }

    suspend fun load() {
        try {
            val data = Api.request("GET", "/api/mihomo/proxies")
            val proxies = data.optJSONObject("proxies") ?: JSONObject()
            val list = mutableListOf<ProxyGroup>()
            val delayMap = mutableMapOf<String, Int>()
            val keys = proxies.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val p = proxies.optJSONObject(name) ?: continue
                val history = p.optJSONArray("history")
                if (history != null && history.length() > 0) {
                    val last = history.optJSONObject(history.length() - 1)
                    val d = last?.optInt("delay", 0) ?: 0
                    if (d > 0) delayMap[name] = d
                }
                val all = p.optJSONArray("all") ?: continue
                if (all.length() == 0) continue
                val type = p.optString("type")
                if (type !in GROUP_TYPES) continue
                list.add(
                    ProxyGroup(
                        name = name,
                        type = type,
                        now = p.optString("now", ""),
                        all = (0 until all.length()).map { all.optString(it) },
                    )
                )
            }
            groups = list
            delays = delayMap
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            if (groups == null) groups = emptyList()
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("代理", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { scope.launch { load() } }) { Text("刷新", color = TealDark) }
        }
        Spacer(Modifier.height(10.dp))
        when {
            groups == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            groups!!.isEmpty() -> WhiteCard {
                Text(
                    error ?: "当前配置没有代理组，导入包含节点的订阅后即可在这里切换。",
                    color = TextSub,
                )
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(groups!!) { g ->
                    WhiteCard {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expanded = if (g.name in expanded) {
                                        expanded - g.name
                                    } else {
                                        expanded + g.name
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(g.name, fontWeight = FontWeight.SemiBold, color = TextMain)
                                Text("${g.type} · ${g.now}", fontSize = 12.sp, color = TextSub)
                            }
                            delays[g.now]?.let {
                                Text("${it}ms", fontSize = 12.sp, color = TealDark)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (g.name in expanded) "▾" else "›", color = TextSub)
                        }
                        if (g.name in expanded) {
                            Spacer(Modifier.height(8.dp))
                            g.all.forEach { node ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (node == g.now) Color(0xFFE0F2F1) else Color.Transparent
                                        )
                                        .clickable {
                                            scope.launch {
                                                try {
                                                    Api.request(
                                                        "PUT",
                                                        "/api/mihomo/proxies/" + Api.enc(g.name),
                                                        JSONObject().put("name", node),
                                                    )
                                                    Toast.makeText(
                                                        context, "已切换到 $node", Toast.LENGTH_SHORT,
                                                    ).show()
                                                    load()
                                                } catch (e: Exception) {
                                                    Toast.makeText(
                                                        context, friendlyError(e), Toast.LENGTH_LONG,
                                                    ).show()
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(node, color = TextMain, modifier = Modifier.weight(1f))
                                    delays[node]?.let {
                                        Text("${it}ms", fontSize = 12.sp, color = TextSub)
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    if (node == g.now) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "当前",
                                            tint = Teal,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 订阅页

private data class Profile(
    val name: String,
    val active: Boolean,
    val sourceUrl: String,
    val updatedAt: String,
)

@Composable
fun ProfilesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<Profile>?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            val data = Api.request("GET", "/api/profiles")
            val arr = data.optJSONArray("profiles")
            val list = mutableListOf<Profile>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    list.add(
                        Profile(
                            name = p.optString("name"),
                            active = p.optBoolean("active"),
                            sourceUrl = p.optString("source_url", ""),
                            updatedAt = p.optString("updated_at", ""),
                        )
                    )
                }
            }
            profiles = list
        } catch (e: Exception) {
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            if (profiles == null) profiles = emptyList()
        }
    }

    LaunchedEffect(Unit) { load() }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { if (!importing) showImport = false },
            title = { Text("从链接导入订阅") },
            text = {
                Column {
                    Text("订阅链接（每行一条，可批量）", fontSize = 13.sp, color = TextSub)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        placeholder = { Text("https://example.com/sub/1") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !importing,
                    onClick = {
                        val lines = importText.lines().map { it.trim() }
                            .filter { it.isNotEmpty() && !it.startsWith("#") }
                        if (lines.isEmpty()) {
                            Toast.makeText(context, "请输入至少一条订阅链接", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        importing = true
                        scope.launch {
                            var ok = 0
                            var firstErr: String? = null
                            val existing = (profiles ?: emptyList()).map { it.name }.toMutableList()
                            for (line in lines) {
                                try {
                                    // 与旧版一致：http(s) 链接走 url，其余走 content（节点链接/base64）
                                    val isHttp = line.startsWith("http://") || line.startsWith("https://")
                                    val payload = JSONObject()
                                    if (isHttp) {
                                        val stem = line.substringBefore("?")
                                            .substringAfterLast("/")
                                            .substringBeforeLast(".")
                                            .ifBlank { "订阅" }
                                        var name = stem
                                        var n = 2
                                        while (name in existing) {
                                            name = "$stem ($n)"
                                            n++
                                        }
                                        payload.put("name", name)
                                        payload.put("url", line)
                                        existing.add(name)
                                    } else {
                                        payload.put("content", line)
                                    }
                                    Api.request("POST", "/api/profiles/import", payload, 60_000)
                                    ok++
                                } catch (e: Exception) {
                                    if (firstErr == null) firstErr = friendlyError(e)
                                }
                            }
                            importing = false
                            showImport = false
                            importText = ""
                            Toast.makeText(
                                context,
                                "已导入 $ok 条订阅" + (firstErr?.let { "，失败：$it" } ?: ""),
                                Toast.LENGTH_LONG,
                            ).show()
                            load()
                        }
                    },
                ) { Text(if (importing) "导入中…" else "导入", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { showImport = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { showImport = true }) {
                Icon(Icons.Filled.Add, contentDescription = "导入订阅", tint = TealDark)
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            profiles == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            profiles!!.isEmpty() -> WhiteCard {
                Text("还没有订阅，点右上角 + 从链接导入。", color = TextSub)
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(profiles!!) { p ->
                    WhiteCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(p.name, fontWeight = FontWeight.SemiBold, color = TextMain)
                                val sub = listOf(p.updatedAt, p.sourceUrl)
                                    .filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 12.sp, color = TextSub, maxLines = 1)
                                }
                            }
                            if (p.active) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xFFE0F2F1))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("使用中", fontSize = 12.sp, color = TealDark)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!p.active) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                Api.request(
                                                    "POST",
                                                    "/api/profiles/" + Api.enc(p.name) + "/activate",
                                                    JSONObject(),
                                                )
                                                Toast.makeText(
                                                    context, "已启用 ${p.name}", Toast.LENGTH_SHORT,
                                                ).show()
                                                load()
                                            } catch (e: Exception) {
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                ) { Text("启用") }
                            }
                            if (p.sourceUrl.isNotBlank()) {
                                TextButton(onClick = {
                                    scope.launch {
                                        try {
                                            Api.request(
                                                "POST",
                                                "/api/profiles/" + Api.enc(p.name) + "/refresh",
                                                JSONObject(), 60_000,
                                            )
                                            Toast.makeText(
                                                context, "订阅已更新", Toast.LENGTH_SHORT,
                                            ).show()
                                            load()
                                        } catch (e: Exception) {
                                            Toast.makeText(
                                                context, friendlyError(e), Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                }) { Text("更新订阅", color = TealDark) }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 设置页

private data class CoreEntry(
    val id: String,
    val name: String,
    val version: String,
    val arch: String,
    val size: Long,
    val preset: Boolean,
)

@Composable
fun SettingsPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cores by remember { mutableStateOf<List<CoreEntry>?>(null) }
    var currentCore by remember { mutableStateOf("") }
    var importingCore by remember { mutableStateOf(false) }

    suspend fun loadCores() {
        try {
            val data = Api.request("GET", "/api/cores")
            currentCore = data.optString("current", "")
            val arr = data.optJSONArray("cores")
            val list = mutableListOf<CoreEntry>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    list.add(
                        CoreEntry(
                            id = c.optString("id"),
                            name = c.optString("name", "未命名内核"),
                            version = c.optString("version", ""),
                            arch = c.optString("arch", ""),
                            size = c.optLong("size", 0),
                            preset = c.optBoolean("preset"),
                        )
                    )
                }
            }
            cores = list
        } catch (e: Exception) {
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            if (cores == null) cores = emptyList()
        }
    }

    LaunchedEffect(Unit) { loadCores() }

    val corePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importingCore = true
        scope.launch {
            try {
                val name = queryFileName(context, uri) ?: "core"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Api.ApiException("读取文件失败")
                if (bytes.size > 160 * 1024 * 1024) {
                    throw Api.ApiException("文件过大（上限 160 MB）")
                }
                val res = Api.upload("/api/cores/import?name=" + Api.enc(name), bytes)
                val coreName = res.optJSONObject("core")?.optString("name", name) ?: name
                Toast.makeText(context, "内核已导入：$coreName", Toast.LENGTH_SHORT).show()
                loadCores()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                importingCore = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("设置", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
        }
        item {
            Text("内核管理", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        }
        item {
            WhiteCard {
                when {
                    cores == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("正在读取…", color = TextSub)
                    }
                    cores!!.isEmpty() -> Text("没有可用内核", color = TextSub)
                    else -> Column {
                        cores!!.forEach { c ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (c.id == currentCore) Color(0xFFE0F2F1)
                                        else Color.Transparent
                                    )
                                    .clickable(enabled = c.id != currentCore) {
                                        scope.launch {
                                            try {
                                                val res = Api.request(
                                                    "PUT", "/api/cores/current",
                                                    JSONObject().put("id", c.id),
                                                )
                                                currentCore = c.id
                                                Toast.makeText(
                                                    context,
                                                    if (res.optBoolean("restarting")) {
                                                        "已切换内核，正在重启…"
                                                    } else {
                                                        "已切换内核"
                                                    },
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                loadCores()
                                            } catch (e: Exception) {
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, color = TextMain, fontWeight = FontWeight.SemiBold)
                                    val meta = listOf(
                                        c.version.ifBlank { "版本未知" },
                                        c.arch,
                                        if (c.size > 0) fmtBytes(c.size) else "",
                                        if (c.preset) "预置" else "",
                                    ).filter { it.isNotBlank() }.joinToString(" · ")
                                    Text(meta, fontSize = 12.sp, color = TextSub)
                                }
                                if (c.id == currentCore) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = "当前内核",
                                        tint = Teal,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            enabled = !importingCore,
                            onClick = { corePicker.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        ) {
                            Text(if (importingCore) "导入中…" else "导入内核文件")
                        }
                    }
                }
            }
        }
        item {
            Text("通用", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        }
        item {
            WhiteCard {
                // 第一版：运行参数/DNS/嗅探/主题/关于先跳旧版界面
                listOf(
                    "运行参数" to "端口、局域网、IPv6、日志与 TUN 栈",
                    "DNS 设置" to "Fake-IP、上游 DNS、域名策略",
                    "域名嗅探" to "从连接中嗅探 TLS / HTTP / QUIC 域名",
                    "主题" to "背景图、透明度、深浅色",
                    "关于" to "版本与免责声明",
                ).forEach { (title, desc) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                context.startActivity(Intent(context, MainActivity::class.java))
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, color = TextMain)
                            Text(desc, fontSize = 12.sp, color = TextSub)
                        }
                        Text("›", color = TextSub)
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        context.startActivity(Intent(context, MainActivity::class.java))
                    },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("旧版界面", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("打开原来的 WebView 界面（流量监控等功能在那边）", fontSize = 12.sp, color = TextSub)
                    }
                    Text("›", color = TextSub)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun fmtBytes(n: Long): String {
    if (n <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var v = n.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024
        i++
    }
    return if (i == 0) "$n B" else String.format("%.1f %s", v, units[i])
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    } catch (e: Exception) {
        null
    }
}
