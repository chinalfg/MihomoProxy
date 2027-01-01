package com.mihomobox.app.nativeui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
 * 接口与字段照抄旧版界面：
 * - Host：GET/PUT /api/host-override，字段 host / enabled / sync_sni
 * - 连接：GET /api/connections（后端裁剪/排序/截 200，同 旧版界面），
 *   DELETE /api/mihomo/connections/{id}，
 *   关闭全部 DELETE /api/mihomo/connections（内核不支持时逐条删兜底）
 * - 日志：GET /api/logs?after={lastId}，字段 id / time / level / msg，
 *   级别过滤在本地做
 */

// ---------------------------------------------------------------- 通用小组件

/** 旧版 --red：浅 #C24141 / 深 #F19090。 */
private val ToolRed: Color
    get() = if (LiveTheme.palette.dark) Color(0xFFF19090) else Color(0xFFC24141)

/** 旧版 --amber：浅 #A9771C / 深 #E4B45C。 */
private val ToolAmber: Color
    get() = if (LiveTheme.palette.dark) Color(0xFFE4B45C) else Color(0xFFA9771C)

/** 旧版 --faint：浅 #93A29D / 深 #61716D。 */
private val ToolFaint: Color
    get() = if (LiveTheme.palette.dark) Color(0xFF61716D) else Color(0xFF93A29D)

/**
 * 旧版 底部抽屉（.modal/.modal-card）：遮罩 + 底部上滑卡片，
 * 顶圆角 24、标题 16 粗体、右上圆形 ×、最高 84vh（heightFraction 给定时定高，
 * 不给则按内容高）。返回键/点遮罩/× 先关抽屉（带下滑动画），不退页。
 */
@Composable
fun ToolSheet(
    title: String,
    heightFraction: Float? = null,
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    fun requestClose() {
        if (!closing) {
            closing = true
            shown = false
        }
    }
    LaunchedEffect(closing) {
        if (closing) {
            delay(240)
            onClose()
        }
    }
    BackHandler { requestClose() }
    val dark = LiveTheme.palette.dark
    val scrimSource = remember { MutableInteractionSource() }
    val sheetSource = remember { MutableInteractionSource() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (dark) Color.Black.copy(alpha = 0.64f)
                        else Color(0xFF081210).copy(alpha = 0.38f)
                    )
                    .clickable(
                        interactionSource = scrimSource, indication = null,
                    ) { requestClose() }
            )
        }
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(260)),
            exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (heightFraction != null) {
                            Modifier.fillMaxHeight(heightFraction)
                        } else {
                            // 内容高抽屉最高 84vh（旧版 .modal-card max-height）
                            Modifier.heightIn(max = maxHeight * 0.84f)
                        }
                    )
                    .shadow(
                        12.dp,
                        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        clip = false,
                    )
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(
                        LiveTheme.palette.card.copy(
                            alpha = maxOf(LiveTheme.palette.cardAlpha, 0.94f)
                        )
                    )
                    // 点抽屉空白不穿透到遮罩
                    .clickable(interactionSource = sheetSource, indication = null) {}
                    .windowInsetsPadding(
                        WindowInsets.ime.union(WindowInsets.navigationBars)
                    )
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(TileColor)
                            .clickable { requestClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("×", fontSize = 20.sp, color = TextSub, maxLines = 1)
                    }
                }
                if (heightFraction != null) {
                    Box(Modifier.weight(1f)) { content() }
                } else {
                    content()
                }
            }
        }
    }
}

@Composable
private fun ToolTopBar(
    title: String,
    onBack: () -> Unit,
    inSheet: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    if (inSheet) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) { trailing() }
        return
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(CardColor)
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1)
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
            .background(if (active) SoftColor else TileColor)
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
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, fontSize = 13.sp, color = TextSub, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            fontSize = 12.5.sp,
            fontFamily = FontFamily.Monospace,
            color = TextMain,
            textAlign = TextAlign.End,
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
fun HostPage(state: AppState, onBack: () -> Unit, inSheet: Boolean = false) {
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
                    showErrorToast(context, e)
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
                val res = Api.request("PUT", "/api/host-override", payload, 60_000)
                // 旧版直接用 PUT 返回值刷新状态；返回不含 host 时再 GET 一次兜底
                if (res.has("host")) {
                    applyConfig(res)
                } else {
                    applyConfig(Api.request("GET", "/api/host-override"))
                }
                val warnings = res.optJSONArray("warnings")
                val warn = if (warnings != null && warnings.length() > 0) {
                    (0 until warnings.length()).joinToString("；") { warnings.optString(it) }
                } else ""
                Toast.makeText(
                    context,
                    if (warn.isNotBlank()) warn else msg,
                    if (warn.isNotBlank()) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
                ).show()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(
        (if (inSheet) {
            Modifier.fillMaxWidth().heightIn(max = 560.dp)
        } else {
            Modifier.fillMaxSize().background(PageBg)
        })
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp, end = 16.dp,
                top = if (inSheet) 0.dp else 12.dp,
                bottom = if (inSheet) 20.dp else 12.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToolTopBar("自定义 Host", onBack, inSheet) {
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
                                            "自定义 Host 已启用，已写入订阅原文，内核已重启"
                                        } else {
                                            "已取消 Host，恢复订阅原文，内核已重启"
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
                    Text(
                        "保存后直接写进订阅原文：ws/http/h2/xhttp/httpupgrade、http/cns、ss 插件、snell 混淆等有 Host 的节点原本没写也会补上，编辑 YAML 里能看到；同步 SNI 时 grpc/anytls/hy2/tuic/shadow-tls 等 SNI 一并改。取消 Host 恢复节点原来的 Host/SNI。",
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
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
                                            "已取消 Host，恢复订阅原文，内核已重启",
                                        )
                                    } else {
                                        submit(
                                            JSONObject()
                                                .put("host", "")
                                                .put("enabled", false)
                                                .put("sync_sni", savedSync),
                                            "已取消 Host，恢复订阅原文，内核已重启",
                                        )
                                    }
                                },
                            ) {
                                Text(
                                    "取消 Host",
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
                                        "自定义 Host 已设为 $v，已写入订阅原文，内核已重启",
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
fun ConnectionsPage(state: AppState, onBack: () -> Unit, inSheet: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var conns by remember { mutableStateOf<List<ConnItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(NativePageState.connAuto) }
    var showAll by remember { mutableStateOf(NativePageState.connShowAll) }
    var expandedId by remember { mutableStateOf(NativePageState.connExpandedId) }
    androidx.compose.runtime.SideEffect {
        NativePageState.connAuto = auto
        NativePageState.connShowAll = showAll
        NativePageState.connExpandedId = expandedId
    }
    var closingId by remember { mutableStateOf<String?>(null) }
    var closingAll by remember { mutableStateOf(false) }
    var loadedAtMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var totalConns by remember { mutableStateOf(0) }

    suspend fun load(silent: Boolean) {
        if (refreshing) return
        refreshing = true
        try {
            // 同 旧版界面走后端裁剪接口（排序/截 200/快速失败），不再原始转发全量
            val data = Api.request("GET", "/api/connections", timeoutMs = 8_000)
            totalConns = data.optInt("total", 0)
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
            // 后端已按下载量排序；本地再排一次兜底旧后端
            conns = list.sortedByDescending { it.download }
            if (totalConns < conns!!.size) totalConns = conns!!.size
            loadedAtMs = System.currentTimeMillis()
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            if (conns == null) conns = emptyList()
            if (!silent) {
                showErrorToast(context, e)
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
                showErrorToast(context, e)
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
                showErrorToast(context, e)
                load(silent = true)
            } finally {
                closingAll = false
            }
        }
    }

    LaunchedEffect(Unit) { load(silent = false) }
    // 自动轮询 4 秒一次（降 CPU）；离开页面、关掉开关或退后台即停，
    // 回前台立即刷一次再继续（load 自带 refreshing 守卫，不会与首拉重叠）
    val foreground = rememberAppForeground()
    LaunchedEffect(auto, foreground) {
        if (!auto || !foreground) return@LaunchedEffect
        while (true) {
            load(silent = true)
            delay(4000)
        }
    }

    val list = conns ?: emptyList()
    val shown = if (showAll) list else list.take(8)

    Column(
        Modifier
            .fillMaxSize()
            .then(if (inSheet) Modifier else Modifier.background(PageBg))
            .padding(
                start = 16.dp, end = 16.dp,
                top = if (inSheet) 0.dp else 12.dp,
                bottom = if (inSheet) 20.dp else 12.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolTopBar("活跃连接", onBack, inSheet) {
            TextButton(
                enabled = list.isNotEmpty() && !closingAll && closingId == null,
                onClick = { closeAllConns() },
            ) {
                Text(
                    if (closingAll) "关闭中…" else "关闭全部连接",
                    color = ToolRed, maxLines = 1,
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
                    state.running -> "共 $totalConns 个连接 · 按下载量排序" +
                        if (totalConns > list.size) "（显示前 ${list.size}）" else ""
                    else -> "共 $totalConns 个连接 · 内核已停止"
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
                color = ToolRed,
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
            // 旧版 home-conns：分隔线行（首行无线）、padding 10/0、长域名换行看全，
            // 展开详情 tile 底圆角 14，行内分隔线 + 等宽右对齐值
            else -> LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(shown) { index, c ->
                    Column(Modifier.fillMaxWidth()) {
                        if (index > 0) {
                            Box(
                                Modifier.fillMaxWidth().height(1.dp)
                                    .background(BorderColor)
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedId = if (expandedId == c.id) null else c.id
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.host,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextMain,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ToolPill(c.network, SoftColor, TealDark)
                                    val ruleText = listOf(c.rule, c.rulePayload)
                                        .filter { it.isNotBlank() }.joinToString(" ")
                                    if (ruleText.isNotBlank()) {
                                        Text(
                                            ruleText,
                                            fontSize = 12.sp,
                                            color = TextSub,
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
                                    Spacer(Modifier.height(7.dp))
                                    Text(c.chain, fontSize = 12.sp, color = TextSub)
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
                                    fontSize = 11.5.sp,
                                    color = TextSub,
                                    maxLines = 1,
                                )
                                Text(
                                    "↑${fmtBytes(c.upload)}",
                                    fontSize = 11.5.sp,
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
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(TileColor)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                // 详情字段与旧版展开区一致
                                val detailRows = mutableListOf(
                                    "链接" to c.host,
                                    "域名" to c.metaHost.ifBlank { "—" },
                                    "目标 IP" to (c.destIp.ifBlank { "—" } +
                                        (if (c.destPort.isNotBlank()) ":${c.destPort}" else "")),
                                    "远程目标" to c.remoteDest.ifBlank { "—" },
                                    "来源" to (c.sourceIp.ifBlank { "—" } +
                                        (if (c.sourcePort.isNotBlank()) ":${c.sourcePort}" else "")),
                                    "入站" to c.inbound.ifBlank { "—" },
                                    "DNS 模式" to c.dnsMode.ifBlank { "—" },
                                    "嗅探域名" to c.sniffHost.ifBlank { "—" },
                                    "进程" to c.process.ifBlank { "—" },
                                    "规则" to listOf(c.rule.ifBlank { "—" }, c.rulePayload)
                                        .filter { it.isNotBlank() }.joinToString(" "),
                                    "链路" to c.chain.ifBlank { "—" },
                                    "流量" to "↓${fmtBytes(c.download)} ↑${fmtBytes(c.upload)}",
                                    "开始" to formatStart(c.start),
                                )
                                val dur = durationText(c.start, loadedAtMs)
                                if (dur.isNotBlank()) {
                                    detailRows.add("连接时长" to dur)
                                }
                                detailRows.forEachIndexed { rowIndex, (k, v) ->
                                    if (rowIndex > 0) {
                                        Box(
                                            Modifier.fillMaxWidth().height(1.dp)
                                                .background(BorderColor)
                                        )
                                    }
                                    ToolDetailRow(k, v)
                                }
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
                                            color = ToolRed,
                                            maxLines = 1,
                                        )
                                    }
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
fun LogsPage(state: AppState, onBack: () -> Unit, inSheet: Boolean = false) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var logs by remember { mutableStateOf<List<LogItem>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(NativePageState.logPaused) }
    var error by remember { mutableStateOf<String?>(null) }
    // 级别本地过滤：all / info / warning / error，不重新请求后端
    var levelFilter by remember { mutableStateOf(NativePageState.logLevelFilter) }
    androidx.compose.runtime.SideEffect {
        NativePageState.logPaused = paused
        NativePageState.logLevelFilter = levelFilter
    }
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
                showErrorToast(context, e)
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { load(append = false, silent = false) }
    // 实时刷新 4 秒增量拉取（降 CPU）；暂停、离开页面或退后台即停，
    // 回前台立即增量拉一次再继续（load 自带 loading 守卫）
    val foreground = rememberAppForeground()
    LaunchedEffect(paused, foreground) {
        if (paused || !foreground) return@LaunchedEffect
        while (true) {
            load(append = true, silent = true)
            delay(4000)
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
            .then(if (inSheet) Modifier else Modifier.background(PageBg))
            .padding(
                start = 16.dp, end = 16.dp,
                top = if (inSheet) 0.dp else 12.dp,
                bottom = if (inSheet) 20.dp else 12.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolTopBar("日志", onBack, inSheet) {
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
                color = ToolRed,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 旧版 log-list：等宽 11.5/行高 1.6、行 padding 3/0、虚线分隔、
        // 时间 faint、级别定宽粗体按色、消息换行看全（无卡片容器）
        when {
            !loaded -> Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Teal)
            }
            filteredLogs.isEmpty() -> Box(
                Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp),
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
            else -> {
                val lineColor = BorderColor
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    // 旧版列表最多展示最近 300 条（过滤后）
                    items(filteredLogs.takeLast(300)) { l ->
                        val levelColor = when (l.level) {
                            "error" -> ToolRed
                            "warning" -> ToolAmber
                            "debug" -> TextSub
                            else -> Teal
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .drawBehind {
                                    drawLine(
                                        color = lineColor,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(4.dp.toPx(), 3.dp.toPx())
                                        ),
                                    )
                                }
                                .padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                l.time,
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                color = ToolFaint,
                                maxLines = 1,
                                modifier = Modifier.width(58.dp),
                            )
                            Text(
                                l.level.uppercase(Locale.ROOT),
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = levelColor,
                                maxLines = 1,
                                modifier = Modifier.width(52.dp),
                            )
                            Text(
                                l.msg,
                                fontSize = 11.5.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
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

/**
 * QX 地球图标：DNS 查询页。内核运行中走内核 controller /dns/query
 * （经后端 /api/mihomo 转发，结果含 TTL）；未运行或内核不支持时
 * 系统直连解析兜底并明示来源，不留死图标。
 */
@Composable
fun DnsQueryPage(state: AppState, onBack: () -> Unit) {
    var domain by remember { mutableStateOf("") }
    var qtype by remember { mutableStateOf("A") }
    var busy by remember { mutableStateOf(false) }
    var resultLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var resultSource by remember { mutableStateOf("") }
    BackHandler { onBack() }
    fun query() {
        val name = domain.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore("/").substringBefore(":")
        if (name.isBlank() || busy) return
        busy = true
        resultLines = emptyList()
        resultSource = ""
        AppScope.launch {
            try {
                if (state.running) {
                    try {
                        val data = Api.request(
                            "GET",
                            "/api/mihomo/dns/query?name=" + Api.enc(name) +
                                "&type=" + qtype,
                            timeoutMs = 10_000,
                        )
                        val answers = data.optJSONArray("Answer")
                        val lines = mutableListOf<String>()
                        if (answers != null) {
                            for (i in 0 until answers.length()) {
                                val a = answers.optJSONObject(i) ?: continue
                                lines.add(
                                    a.optString("data") +
                                        "   TTL " + a.optInt("TTL", 0)
                                )
                            }
                        }
                        if (lines.isNotEmpty()) {
                            resultLines = lines
                            resultSource = "内核 DNS · $name · $qtype"
                            return@launch
                        }
                    } catch (e: Exception) {
                        // 内核不支持/失败落直连兜底
                    }
                }
                val addrs = kotlinx.coroutines.withContext(
                    kotlinx.coroutines.Dispatchers.IO
                ) {
                    java.net.InetAddress.getAllByName(name)
                        .map { it.hostAddress ?: it.toString() }
                }
                resultLines = addrs.ifEmpty { listOf("无结果") }
                resultSource = "系统直连解析 · $name" +
                    if (state.running) "（内核查询无结果）" else "（内核未运行）"
            } catch (e: Exception) {
                resultLines = listOf("查询失败：" + (e.message ?: "未知错误"))
                resultSource = name
            } finally {
                busy = false
            }
        }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .background(SoftColor.copy(alpha = 0.55f))
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", fontSize = 22.sp, color = TextMain)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("DNS 查询", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
                Text(
                    if (state.running) "走内核 DNS" else "内核未运行，系统直连解析",
                    fontSize = 12.5.sp, color = TextSub,
                )
            }
        }
        WhiteCard(contentPadding = 16.dp) {
            OutlinedTextField(
                value = domain,
                onValueChange = { domain = it },
                label = { Text("域名，如 www.google.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("A", "AAAA", "CNAME", "TXT", "MX").forEach { t ->
                    val on = t == qtype
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(if (on) TealDark else SoftColor)
                            .clickable { qtype = t }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            t, fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (on) androidx.compose.ui.graphics.Color.White else TextSub,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { query() },
                enabled = !busy && domain.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "查询中…" else "查询")
            }
        }
        if (resultLines.isNotEmpty()) {
            WhiteCard(contentPadding = 16.dp) {
                Text(resultSource, fontSize = 12.5.sp, color = TextSub)
                Spacer(Modifier.height(8.dp))
                resultLines.forEach { line ->
                    Text(
                        line, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = TextMain,
                        modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
            }
        }
    }
}
