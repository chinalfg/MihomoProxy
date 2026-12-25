package com.mihomobox.app.nativeui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale

/**
 * 旧版「自定义 Host / 活跃连接 / 日志」三个功能的原生页面。
 * 接口与字段照抄旧版 web/app.js：
 * - Host：GET/PUT /api/host-override，字段 host / enabled / sync_sni
 * - 连接：GET /api/mihomo/connections，DELETE /api/mihomo/connections/{id}，
 *   关闭全部 DELETE /api/mihomo/connections（内核不支持时逐条删兜底）
 * - 日志：GET /api/logs?after={lastId}，字段 id / time / level / msg，
 *   级别过滤在本地做
 */

// ---------------------------------------------------------------- 通用小组件

@Composable
private fun ToolTopBar(
    title: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CardColor)
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Text("‹", fontSize = 24.sp, color = TextMain, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

@Composable
private fun ToolPill(text: String, bg: Color, fg: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, fontSize = 11.sp, color = fg, maxLines = 1)
    }
}

@Composable
private fun ToolChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) SoftColor else CardColor)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            fontSize = 13.sp,
            color = if (active) TealDark else TextSub,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun ToolDetailRow(key: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, fontSize = 13.sp, color = TextSub, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = 13.sp,
            color = TextMain,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** 连接 start 为 RFC3339 时间串，解析失败返回 null。 */
private fun parseStartMillis(start: String): Long? {
    if (start.isBlank()) return null
    try {
        return Instant.parse(start).toEpochMilli()
    } catch (e: Exception) {
        // 继续尝试带偏移量的写法
    }
    return try {
        OffsetDateTime.parse(start).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

private fun formatStart(start: String): String {
    val ms = parseStartMillis(start) ?: return start.ifBlank { "—" }
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(ms))
}

/** 由 start 推导连接时长（旧版详情只显示开始时间，这里一并给出）。 */
private fun durationText(start: String, nowMs: Long): String {
    val ms = parseStartMillis(start) ?: return ""
    val sec = ((nowMs - ms) / 1000).coerceAtLeast(0)
    return when {
        sec < 60 -> "${sec}秒"
        sec < 3600 -> "${sec / 60}分${sec % 60}秒"
        else -> "${sec / 3600}时${(sec % 3600) / 60}分"
    }
}

// ---------------------------------------------------------------- 自定义 Host

@Composable
fun HostPage(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // 已保存的配置（接口返回）与编辑中的输入分开，避免轮询/刷新覆盖输入
    var savedHost by remember { mutableStateOf("") }
    var savedEnabled by remember { mutableStateOf(false) }
    var savedSync by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var sync by remember { mutableStateOf(true) }

    val on = savedEnabled && savedHost.isNotBlank()

    fun applyConfig(d: JSONObject) {
        savedHost = d.optString("host", "")
        savedEnabled = d.optBoolean("enabled", false)
        // 旧版语义：sync_sni 缺省视为 true（h.sync_sni !== false）
        savedSync = d.optBoolean("sync_sni", true)
        input = savedHost
        sync = savedSync
        loaded = true
        error = null
    }

    fun load() {
        if (loading) return
        loading = true
        scope.launch {
            try {
                applyConfig(Api.request("GET", "/api/host-override"))
            } catch (e: Exception) {
                error = friendlyError(e)
                if (loaded) {
                    Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                }
            } finally {
                loading = false
            }
        }
    }

    fun submit(payload: JSONObject, msg: String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val res = Api.request("PUT", "/api/host-override", payload)
                // 旧版直接用 PUT 返回值刷新状态；返回不含 host 时再 GET 一次兜底
                if (res.has("host")) {
                    applyConfig(res)
                } else {
                    applyConfig(Api.request("GET", "/api/host-override"))
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(
        Modifier
            .fillMaxSize()
            .background(PageBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToolTopBar("自定义 Host", onBack) {
            TextButton(enabled = !loading && !busy, onClick = { load() }) {
                Text("刷新", color = TealDark, maxLines = 1)
            }
        }

        when {
            !loaded && loading -> WhiteCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取…", color = TextSub)
                }
            }
            !loaded -> WhiteCard {
                Text(error ?: "读取失败", color = TextSub)
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = !loading,
                    onClick = { load() },
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                ) { Text("重试") }
            }
            else -> {
                WhiteCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (on) "自定义 Host" else "普通模式",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMain,
                                maxLines = 1,
                            )
                            Text(
                                savedHost.ifBlank { "未设置" },
                                fontSize = 13.sp,
                                color = if (on) TealDark else TextSub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (savedHost.isNotBlank()) {
                            // 与旧版首页开关一致：保留 Host，只切 enabled
                            Switch(
                                checked = on,
                                enabled = !busy,
                                onCheckedChange = { checked ->
                                    submit(
                                        JSONObject()
                                            .put("host", savedHost)
                                            .put("enabled", checked)
                                            .put("sync_sni", savedSync),
                                        if (checked) {
                                            "自定义 Host 已启用，内核重启中"
                                        } else {
                                            "已恢复普通模式，内核重启中"
                                        },
                                    )
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ToolDetailRow("同步 TLS SNI", if (savedSync) "开启" else "关闭")
                    ToolDetailRow("内核", if (state.running) "运行中" else "已停止")
                }

                WhiteCard {
                    Text(
                        "开启后同时替换订阅中 VMess WS 与 HTTP 伪装（http-opts）节点的 Host；" +
                            "勾选「同步 TLS SNI」会同时替换 TLS 握手中的 SNI。保存后内核自动重启。",
                        fontSize = 13.sp,
                        color = TextSub,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("Host") },
                        placeholder = { Text("example.com") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { sync = !sync }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = sync,
                            onCheckedChange = { sync = it },
                            enabled = !busy,
                        )
                        Text("同步 TLS SNI", color = TextMain, maxLines = 1)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (on || savedHost.isNotBlank()) {
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    // 旧版：启用中点「恢复普通模式」保留 Host 只关 enabled；
                                    // 未启用但有 Host 时点「清空 Host」把 host 置空
                                    if (on) {
                                        submit(
                                            JSONObject()
                                                .put("host", savedHost)
                                                .put("enabled", false)
                                                .put("sync_sni", savedSync),
                                            "已恢复普通模式，内核重启中",
                                        )
                                    } else {
                                        submit(
                                            JSONObject()
                                                .put("host", "")
                                                .put("enabled", false)
                                                .put("sync_sni", savedSync),
                                            "已清空 Host，内核重启中",
                                        )
                                    }
                                },
                            ) {
                                Text(
                                    if (on) "恢复普通模式" else "清空 Host",
                                    color = TextSub,
                                    maxLines = 1,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            enabled = !busy,
                            onClick = {
                                val v = input.trim()
                                if (v.isEmpty()) {
                                    Toast.makeText(
                                        context, "请填写 Host", Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    submit(
                                        JSONObject()
                                            .put("host", v)
                                            .put("enabled", true)
                                            .put("sync_sni", sync),
                                        "Host 已设为 $v，内核重启中",
                                    )
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        ) {
                            Text(
                                when {
                                    busy -> "处理中…"
                                    on -> "保存"
                                    else -> "保存并启用"
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

// ---------------------------------------------------------------- 活跃连接

private data class ConnItem(
    val id: String,
    val host: String,
    val network: String,
    val rule: String,
    val rulePayload: String,
    val dnsMode: String,
    val chain: String,
    val download: Double,
    val upload: Double,
    val start: String,
    val metaHost: String,
    val destIp: String,
    val destPort: String,
    val remoteDest: String,
    val sourceIp: String,
    val sourcePort: String,
    val inbound: String,
    val sniffHost: String,
    val process: String,
)

@Composable
fun ConnectionsPage(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var conns by remember { mutableStateOf<List<ConnItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(true) }
    var showAll by remember { mutableStateOf(false) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var closingId by remember { mutableStateOf<String?>(null) }
    var closingAll by remember { mutableStateOf(false) }
    var loadedAtMs by remember { mutableStateOf(System.currentTimeMillis()) }

    suspend fun load(silent: Boolean) {
        if (refreshing) return
        refreshing = true
        try {
            val data = Api.request("GET", "/api/mihomo/connections")
            val arr = data.optJSONArray("connections")
            val list = mutableListOf<ConnItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    val meta = c.optJSONObject("metadata") ?: JSONObject()
                    val metaHost = meta.optString("host", "")
                    val destIp = meta.optString("destinationIP", "")
                    val destPort = meta.optString("destinationPort", "")
                    val hostBase = metaHost.ifBlank { destIp }.ifBlank { "—" }
                    val host = if (destPort.isNotBlank()) "$hostBase:$destPort" else hostBase
                    val chains = c.optJSONArray("chains")
                    val chain = if (chains == null) {
                        ""
                    } else {
                        (0 until chains.length())
                            .map { chains.optString(it) }
                            .reversed()
                            .joinToString(" › ")
                    }
                    list.add(
                        ConnItem(
                            id = c.optString("id", ""),
                            host = host,
                            network = meta.optString("network", "").ifBlank { "tcp" },
                            rule = c.optString("rule", ""),
                            rulePayload = c.optString("rulePayload", ""),
                            dnsMode = meta.optString("dnsMode", ""),
                            chain = chain,
                            download = c.optDouble("download", 0.0),
                            upload = c.optDouble("upload", 0.0),
                            start = c.optString("start", ""),
                            metaHost = metaHost,
                            destIp = destIp,
                            destPort = destPort,
                            remoteDest = meta.optString("remoteDestination", ""),
                            sourceIp = meta.optString("sourceIP", ""),
                            sourcePort = meta.optString("sourcePort", ""),
                            inbound = listOf(
                                meta.optString("inboundName", ""),
                                meta.optString("type", ""),
                            ).filter { it.isNotBlank() }.joinToString(" · "),
                            sniffHost = meta.optString("sniffHost", ""),
                            process = meta.optString("process", "")
                                .ifBlank { meta.optString("processPath", "") },
                        )
                    )
                }
            }
            // 旧版按下载量从大到小排
            conns = list.sortedByDescending { it.download }
            loadedAtMs = System.currentTimeMillis()
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            if (conns == null) conns = emptyList()
            if (!silent) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            }
        } finally {
            refreshing = false
        }
    }

    fun closeConn(c: ConnItem) {
        if (closingId != null || c.id.isBlank()) return
        closingId = c.id
        scope.launch {
            try {
                Api.request("DELETE", "/api/mihomo/connections/" + Api.enc(c.id))
                Toast.makeText(context, "已关闭此会话", Toast.LENGTH_SHORT).show()
                expandedId = null
                load(silent = true)
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                closingId = null
            }
        }
    }

    fun closeAllConns() {
        val targets = conns ?: emptyList()
        if (closingAll || closingId != null || targets.isEmpty()) return
        closingAll = true
        scope.launch {
            try {
                try {
                    // mihomo 控制接口：DELETE /connections 关闭全部，
                    // 经后端 /api/mihomo/* 代理转发（方法原样透传）
                    Api.request("DELETE", "/api/mihomo/connections")
                } catch (e: Exception) {
                    // 个别内核不支持批量关闭时，退回逐条 DELETE /{id}
                    var failed = 0
                    for (c in targets) {
                        if (c.id.isBlank()) continue
                        try {
                            Api.request(
                                "DELETE", "/api/mihomo/connections/" + Api.enc(c.id),
                            )
                        } catch (err: Exception) {
                            failed++
                        }
                    }
                    if (failed > 0) {
                        throw Api.ApiException(
                            "关闭全部失败：$failed 个连接未能关闭（${friendlyError(e)}）",
                        )
                    }
                }
                Toast.makeText(context, "已关闭全部连接", Toast.LENGTH_SHORT).show()
                expandedId = null
                load(silent = true)
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                load(silent = true)
            } finally {
                closingAll = false
            }
        }
    }

    LaunchedEffect(Unit) { load(silent = false) }
    // 自动轮询 4 秒一次（降 CPU）；离开页面或关掉开关即停
    LaunchedEffect(auto) {
        if (!auto) return@LaunchedEffect
        while (true) {
            delay(4000)
            load(silent = true)
        }
    }

    val list = conns ?: emptyList()
    val shown = if (showAll) list else list.take(8)

    Column(
        Modifier
            .fillMaxSize()
            .background(PageBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolTopBar("活跃连接", onBack) {
            TextButton(
                enabled = list.isNotEmpty() && !closingAll && closingId == null,
                onClick = { closeAllConns() },
            ) {
                Text(
                    if (closingAll) "关闭中…" else "关闭全部连接",
                    color = Color(0xFFC62828), maxLines = 1,
                )
            }
            TextButton(
                enabled = !refreshing,
                onClick = { scope.launch { load(silent = false) } },
            ) {
                Text(if (refreshing) "刷新中…" else "刷新", color = TealDark, maxLines = 1)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                when {
                    conns == null -> "正在读取会话…"
                    state.running -> "共 ${list.size} 个连接 · 按下载量排序"
                    else -> "共 ${list.size} 个连接 · 内核已停止"
                },
                fontSize = 13.sp,
                color = TextSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ToolChip(if (auto) "自动刷新 开" else "自动刷新 关", auto) { auto = !auto }
            if (list.size > 8) {
                ToolChip(if (showAll) "收起" else "查看全部", showAll) { showAll = !showAll }
            }
        }

        if (error != null && list.isNotEmpty()) {
            Text(
                "刷新失败：$error",
                fontSize = 12.sp,
                color = Color(0xFFC62828),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when {
            conns == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            list.isEmpty() -> WhiteCard {
                Text(
                    if (error != null) "会话读取失败：$error" else "当前没有活动连接",
                    color = TextSub,
                )
            }
            else -> LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(shown) { c ->
                    WhiteCard {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedId = if (expandedId == c.id) null else c.id
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.host,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextMain,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ToolPill(
                                        c.network,
                                        Color(0xFFE3F0FF),
                                        Color(0xFF1565C0),
                                    )
                                    val ruleText = listOf(c.rule, c.rulePayload)
                                        .filter { it.isNotBlank() }.joinToString(" ")
                                    if (ruleText.isNotBlank()) {
                                        Text(
                                            ruleText,
                                            fontSize = 12.sp,
                                            color = TextSub,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                    }
                                    if (c.dnsMode.isNotBlank()) {
                                        Text(
                                            "DNS ${c.dnsMode}",
                                            fontSize = 12.sp,
                                            color = TextSub,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                if (c.chain.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        c.chain,
                                        fontSize = 12.sp,
                                        color = TealDark,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val dur = durationText(c.start, loadedAtMs)
                                if (dur.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "已连接 $dur",
                                        fontSize = 12.sp,
                                        color = TextSub,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "↓${fmtBytes(c.download)}",
                                    fontSize = 13.sp,
                                    color = TextMain,
                                    maxLines = 1,
                                )
                                Text(
                                    "↑${fmtBytes(c.upload)}",
                                    fontSize = 13.sp,
                                    color = TextSub,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (expandedId == c.id) "▾" else "›",
                                color = TextSub,
                                maxLines = 1,
                            )
                        }

                        if (expandedId == c.id) {
                            Spacer(Modifier.height(8.dp))
                            // 详情字段与旧版展开区一致
                            ToolDetailRow("链接", c.host)
                            ToolDetailRow("域名", c.metaHost.ifBlank { "—" })
                            ToolDetailRow(
                                "目标 IP",
                                c.destIp.ifBlank { "—" } +
                                    (if (c.destPort.isNotBlank()) ":${c.destPort}" else ""),
                            )
                            ToolDetailRow("远程目标", c.remoteDest.ifBlank { "—" })
                            ToolDetailRow(
                                "来源",
                                c.sourceIp.ifBlank { "—" } +
                                    (if (c.sourcePort.isNotBlank()) ":${c.sourcePort}" else ""),
                            )
                            ToolDetailRow("入站", c.inbound.ifBlank { "—" })
                            ToolDetailRow("DNS 模式", c.dnsMode.ifBlank { "—" })
                            ToolDetailRow("嗅探域名", c.sniffHost.ifBlank { "—" })
                            ToolDetailRow("进程", c.process.ifBlank { "—" })
                            ToolDetailRow(
                                "规则",
                                listOf(c.rule.ifBlank { "—" }, c.rulePayload)
                                    .filter { it.isNotBlank() }.joinToString(" "),
                            )
                            ToolDetailRow("链路", c.chain.ifBlank { "—" })
                            ToolDetailRow(
                                "流量",
                                "↓${fmtBytes(c.download)} ↑${fmtBytes(c.upload)}",
                            )
                            ToolDetailRow("开始", formatStart(c.start))
                            val dur = durationText(c.start, loadedAtMs)
                            if (dur.isNotBlank()) {
                                ToolDetailRow("连接时长", dur)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(onClick = {
                                    copyToClipboard(context, "host", c.host)
                                    Toast.makeText(
                                        context, "已复制 ${c.host}", Toast.LENGTH_SHORT,
                                    ).show()
                                }) {
                                    Text("复制链接", color = TealDark, maxLines = 1)
                                }
                                TextButton(
                                    enabled = closingId == null && !closingAll,
                                    onClick = { closeConn(c) },
                                ) {
                                    Text(
                                        if (closingId == c.id) "关闭中…" else "关闭此会话",
                                        color = Color(0xFFC62828),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                if (!showAll && list.size > 8) {
                    item {
                        Text(
                            "还有 ${list.size - 8} 个，点「查看全部」",
                            fontSize = 13.sp,
                            color = TextSub,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }
    }
}

// ---------------------------------------------------------------- 日志

private data class LogItem(val id: Long, val time: String, val level: String, val msg: String)

@Composable
fun LogsPage(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logs by remember { mutableStateOf<List<LogItem>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // 级别本地过滤：all / info / warning / error，不重新请求后端
    var levelFilter by remember { mutableStateOf("all") }
    // 增量游标：清空视图时保留，只显示之后的新日志
    var lastId by remember { mutableStateOf(0L) }
    val listState = rememberLazyListState()

    suspend fun load(append: Boolean, silent: Boolean) {
        if (loading) return
        loading = true
        try {
            // 参数照旧版：after=最后一条 id（首次为 0）
            val data = Api.request("GET", "/api/logs?after=" + (if (append) lastId else 0L))
            val arr = data.optJSONArray("logs")
            val items = mutableListOf<LogItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val l = arr.optJSONObject(i) ?: continue
                    val lv = l.optString("level", "info").lowercase(Locale.ROOT)
                    items.add(
                        LogItem(
                            id = l.optLong("id", 0L),
                            time = l.optString("time", ""),
                            // 后端同时有 warn / warning 两种写法，统一成 warning
                            level = when (lv) {
                                "warn" -> "warning"
                                "debug", "info", "warning", "error" -> lv
                                else -> "info"
                            },
                            msg = l.optString("msg", ""),
                        )
                    )
                }
            }
            if (append) {
                val known = logs.map { it.id }.toHashSet()
                val merged = logs + items.filter { it.id !in known }
                logs = if (merged.size > 500) merged.takeLast(500) else merged
            } else {
                logs = items
            }
            val maxId = items.maxOfOrNull { it.id }
            if (maxId != null) {
                lastId = if (append) maxOf(lastId, maxId) else maxId
            } else if (!append) {
                lastId = 0L
            }
            loaded = true
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            loaded = true
            if (!silent) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { load(append = false, silent = false) }
    // 实时刷新 4 秒增量拉取（降 CPU）；暂停或离开页面即停
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        while (true) {
            delay(4000)
            load(append = true, silent = true)
        }
    }
    val filteredLogs = if (levelFilter == "all") {
        logs
    } else {
        logs.filter { it.level == levelFilter }
    }
    // 新日志进来自动滚到底（旧版 renderLogs 同行为），暂停时不打扰查看
    val shownCount = minOf(filteredLogs.size, 300)
    LaunchedEffect(shownCount, paused, levelFilter) {
        if (!paused && shownCount > 0) {
            listState.animateScrollToItem(shownCount - 1)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(PageBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolTopBar("日志", onBack) {
            TextButton(
                enabled = !loading,
                onClick = { scope.launch { load(append = true, silent = false) } },
            ) {
                Text(if (loading) "刷新中…" else "刷新", color = TealDark, maxLines = 1)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                when {
                    paused -> "内核日志 · 已暂停"
                    state.running -> "内核日志 · 实时刷新"
                    else -> "内核日志 · 内核已停止"
                },
                fontSize = 13.sp,
                color = TextSub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ToolChip(if (paused) "继续" else "暂停", paused) {
                paused = !paused
                if (!paused) {
                    // 旧版点「继续」立即增量拉一次
                    scope.launch { load(append = true, silent = true) }
                }
            }
            ToolChip("复制", false) {
                if (logs.isEmpty()) {
                    Toast.makeText(context, "暂无日志可复制", Toast.LENGTH_SHORT).show()
                } else {
                    val text = logs.joinToString("\n") {
                        "${it.time} [${it.level}] ${it.msg}"
                    }
                    copyToClipboard(context, "logs", text)
                    Toast.makeText(context, "日志已复制", Toast.LENGTH_SHORT).show()
                }
            }
            ToolChip("清空视图", false) {
                // 只清当前视图，不动后端日志；游标保留，之后只显示新日志
                logs = emptyList()
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "all" to "全部",
                "info" to "info",
                "warning" to "warning",
                "error" to "error",
            ).forEach { (key, label) ->
                ToolChip(label, levelFilter == key) { levelFilter = key }
            }
            if (levelFilter != "all") {
                Text(
                    "${filteredLogs.size} 条",
                    fontSize = 12.sp, color = TextSub, maxLines = 1,
                )
            }
        }

        if (error != null && logs.isNotEmpty()) {
            Text(
                "刷新失败：$error",
                fontSize = 12.sp,
                color = Color(0xFFC62828),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
            when {
                !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Teal)
                }
                filteredLogs.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    contentAlignment = Alignment.TopStart,
                ) {
                    Text(
                        when {
                            error != null && logs.isEmpty() -> "日志读取失败：$error"
                            levelFilter != "all" -> "暂无 $levelFilter 级别日志"
                            else -> "暂无日志"
                        },
                        color = TextSub,
                    )
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    // 旧版列表最多展示最近 300 条（过滤后）
                    items(filteredLogs.takeLast(300)) { l ->
                        val levelColor = when (l.level) {
                            "error" -> Color(0xFFC62828)
                            "warning" -> Color(0xFFB8860B)
                            "debug" -> TextSub
                            else -> Color(0xFF1565C0)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                        ) {
                            Text(
                                l.time,
                                fontSize = 11.sp,
                                color = TextSub,
                                maxLines = 1,
                                modifier = Modifier.width(62.dp),
                            )
                            Text(
                                l.level.uppercase(Locale.ROOT),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = levelColor,
                                maxLines = 1,
                                modifier = Modifier.width(58.dp),
                            )
                            Text(
                                l.msg,
                                fontSize = 12.sp,
                                color = TextMain,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
