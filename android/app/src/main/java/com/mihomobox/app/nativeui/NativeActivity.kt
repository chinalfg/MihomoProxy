package com.mihomobox.app.nativeui

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mihomobox.app.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

val Teal = Color(0xFF00897B)
val TealDark = Color(0xFF00695C)
val PageBg = Color(0xFFF4F7F5)
val TextMain = Color(0xFF1A1D21)
val TextSub = Color(0xFF7A828E)

/**
 * 原生壳启动 Activity。旧 WebView 界面保留在 MainActivity，
 * 设置页里有「旧版界面」入口可跳过去。
 */
class NativeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        requestVpnPermission()
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Teal,
                    background = PageBg,
                    surface = Color.White,
                    onSurface = TextMain,
                )
            ) {
                AppShell()
            }
        }
    }

    private fun requestVpnPermission() {
        try {
            val intent = VpnService.prepare(this)
            if (intent != null) {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, VPN_REQUEST)
            }
        } catch (t: Throwable) {
            // 与旧壳一致：权限弹窗失败不阻塞界面，启动内核时后端会再报错提示。
        }
    }

    companion object {
        private const val VPN_REQUEST = 2001
    }
}

/** 全局共享状态：overview 轮询结果 + 当前节点名。 */
class AppState {
    var overview by mutableStateOf<JSONObject?>(null)
    var nodeName by mutableStateOf("—")
    val running: Boolean get() = overview?.optBoolean("running") == true
    val mode: String
        get() = overview?.optJSONObject("configs")?.optString("mode", "rule") ?: "rule"
    val coreName: String
        get() = overview?.optJSONObject("core")?.optString("name", "Dance RS")
            ?.ifBlank { "Dance RS" } ?: "Dance RS"
    val version: String get() = overview?.optString("version", "") ?: ""
}

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Filled.Home),
    PROXIES("代理", Icons.Filled.Share),
    PROFILES("订阅", Icons.Filled.List),
    SETTINGS("设置", Icons.Filled.Settings),
}

@Composable
fun AppShell() {
    val state = remember { AppState() }
    var tab by remember { mutableStateOf(Tab.HOME) }
    val context = LocalContext.current

    // 2 秒轮询 overview 刷新运行状态；失败静默（与旧版一致）。
    LaunchedEffect(Unit) {
        while (true) {
            try {
                state.overview = Api.request("GET", "/api/overview")
            } catch (e: Exception) {
                // 忽略轮询中的临时错误
            }
            delay(2000)
        }
    }
    // 当前节点名来自代理组（与旧版 currentNodeName 同逻辑），低频刷新。
    LaunchedEffect(state.running) {
        while (true) {
            try {
                val data = Api.request("GET", "/api/mihomo/proxies")
                state.nodeName = pickNodeName(data) ?: state.overview?.optString("active", "未选择")
                    ?: "未选择"
            } catch (e: Exception) {
                // 内核未运行时接口不可用，保持上次显示
            }
            delay(5000)
        }
    }

    Scaffold(
        containerColor = PageBg,
        bottomBar = {
            // 悬浮胶囊底栏（原版同款）：白底大圆角、左右/底部留边距
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color.White)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tab.entries.forEach { t ->
                    val selected = tab == t
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (selected) Color(0xFFDFF3EE) else Color.Transparent)
                            .clickable { tab = t }
                            .padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            t.icon,
                            contentDescription = t.label,
                            tint = if (selected) TealDark else TextSub,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            t.label,
                            fontSize = 12.sp,
                            color = if (selected) TealDark else TextSub,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (tab) {
                Tab.HOME -> HomePage(
                    state = state,
                    onOpenProxies = { tab = Tab.PROXIES },
                    onOpenLegacy = {
                        context.startActivity(Intent(context, MainActivity::class.java))
                    },
                )
                Tab.PROXIES -> ProxiesPage(state)
                Tab.PROFILES -> ProfilesPage(state)
                Tab.SETTINGS -> SettingsPage(state)
            }
        }
    }
}

/** 与旧版一致：优先 Selector 组的 now，其次任意组的 now。 */
fun pickNodeName(data: JSONObject): String? {
    val proxies = data.optJSONObject("proxies") ?: return null
    var fallback: String? = null
    val keys = proxies.keys()
    while (keys.hasNext()) {
        val g = proxies.optJSONObject(keys.next()) ?: continue
        val all = g.optJSONArray("all") ?: continue
        if (all.length() == 0) continue
        val now = g.optString("now", "")
        if (now.isBlank()) continue
        if (g.optString("type") == "Selector") return now
        if (fallback == null) fallback = now
    }
    return fallback
}

fun modeLabel(mode: String): String = when (mode) {
    "global" -> "全局"
    "direct" -> "直连"
    else -> "规则"
}

fun fmtBytes(n: Double): String {
    var v = if (n.isNaN() || n < 0) 0.0 else n
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var i = 0
    while (v >= 1024 && i < units.size - 1) { v /= 1024; i++ }
    val digits = if (i == 0) 0 else if (v >= 100) 1 else 2
    return String.format("%.${digits}f %s", v, units[i])
}

/** egress 返回 {direct:{ip,label}, proxied:{ip,label}}，地区取 label 前三段（与旧版一致）。 */
fun egressShort(data: JSONObject?, key: String): String {
    val label = data?.optJSONObject(key)?.optString("label", "") ?: ""
    if (label.isBlank()) return "—"
    return label.split(" ").filter { it.isNotBlank() }.take(3).joinToString(" ")
}

@Composable
fun WhiteCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
private fun HomePage(state: AppState, onOpenProxies: () -> Unit, onOpenLegacy: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var tunStack by remember { mutableStateOf("gvisor") }
    var egress by remember { mutableStateOf<JSONObject?>(null) }
    var egressBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            tunStack = Api.request("GET", "/api/tun-stack").optString("stack", "gvisor")
        } catch (e: Exception) {
            // 保持默认显示
        }
        try {
            egress = Api.request("GET", "/api/egress", timeoutMs = 20_000)
        } catch (e: Exception) {
            // 检测行保持 —
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 头像：assets/logo.jpg（从旧版 web APP_LOGO 提取的同一张图）
            val logo = remember {
                try {
                    context.assets.open("logo.jpg").use {
                        android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap()
                    }
                } catch (e: Exception) {
                    null
                }
            }
            if (logo != null) {
                Image(
                    bitmap = logo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text("Mihomo Proxy", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE3F2EC))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("PRE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TealDark)
            }
            Spacer(Modifier.weight(1f))
            val mem = state.overview?.optLong("mem_mib", 0) ?: 0
            val cpu = state.overview?.optDouble("cpu", 0.0) ?: 0.0
            if (state.running) {
                Text(
                    "内存 $mem MB · CPU ${cpu.toInt()}%",
                    fontSize = 12.sp, color = TextSub, maxLines = 1,
                )
            }
        }

        // 运行状态胶囊：运行中 · 内核名 · TUN stack（点按切换 gvisor/mips）
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable {
                    val next = if (tunStack == "mips") "gvisor" else "mips"
                    scope.launch {
                        try {
                            Api.request(
                                "PUT", "/api/tun-stack",
                                JSONObject().put("stack", next),
                            )
                            tunStack = next
                            Toast.makeText(context, "TUN 栈已切换为 $next", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (state.running) Color(0xFF2ECC71) else Color(0xFFB0B7C3))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                if (state.running) "运行中" else "已停止",
                color = if (state.running) TealDark else TextSub,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Text(
                " · ${state.coreName}" + if (state.version.isNotBlank()) " ${state.version}" else "",
                color = TextSub,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(" · TUN ", color = TextSub, maxLines = 1)
            Text(tunStack, color = TealDark, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(" ⇅", color = TextSub, maxLines = 1)
        }

        // 地球占位：渐变圆 + 大电源开关
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            // 地球复用旧版 WebGL 地球（assets/globe.html），只这一块用 WebView，
            // 其余界面原生，页面操作不依赖它加载。
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.webkit.WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        settings.javaScriptEnabled = true
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        loadUrl("file:///android_asset/globe.html")
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp),
            )
            Box(
                Modifier
                    .padding(top = 288.dp)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            if (state.running) {
                                listOf(Color(0xFF2ED573), Color(0xFF00B894))
                            } else {
                                listOf(Color(0xFFC3CAD4), Color(0xFF9AA5B1))
                            }
                        )
                    )
                    .clickable(enabled = !busy) {
                        busy = true
                        val action = if (state.running) "stop" else "start"
                        scope.launch {
                            try {
                                Api.request("POST", "/api/core/$action", JSONObject())
                                Toast.makeText(
                                    context,
                                    if (action == "stop") "内核已停止" else "内核已启动",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                try {
                                    state.overview = Api.request("GET", "/api/overview")
                                } catch (e: Exception) {
                                    // 轮询会补上
                                }
                            } catch (e: Exception) {
                                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                            } finally {
                                busy = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp))
                } else {
                    androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
                        val stroke = 3.dp.toPx()
                        drawArc(
                            color = Color.White,
                            startAngle = -55f,
                            sweepAngle = 290f,
                            useCenter = false,
                            topLeft = androidx.compose.ui.geometry.Offset(stroke, stroke + 4.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width - stroke * 2, size.height - stroke * 2 - 4.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                        )
                        drawLine(
                            color = Color.White,
                            start = androidx.compose.ui.geometry.Offset(size.width / 2, 2.dp.toPx()),
                            end = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.45f),
                            strokeWidth = stroke,
                        )
                    }
                }
            }
        }

        // 网络检测胶囊 + 国内/国外地区一行（旧版 AirGo 同款）
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable(enabled = !egressBusy) {
                        egressBusy = true
                        scope.launch {
                            try {
                                egress = Api.request(
                                    "GET", "/api/egress?refresh=1", timeoutMs = 20_000,
                                )
                            } catch (e: Exception) {
                                Toast.makeText(context, friendlyError(e), Toast.LENGTH_SHORT).show()
                            } finally {
                                egressBusy = false
                            }
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (state.running) Color(0xFF2ECC71) else Color(0xFFB0B7C3))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (egressBusy) "检测中…" else "网络检测",
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
                    maxLines = 1,
                )
                Text(" ›", color = TextSub, fontSize = 14.sp, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("国内 ", fontSize = 13.sp, color = TextSub, maxLines = 1)
                Text(
                    egressShort(egress, "direct"),
                    fontSize = 13.sp, color = TealDark, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text("  |  国外 ", fontSize = 13.sp, color = TextSub, maxLines = 1)
                Text(
                    egressShort(egress, "proxied"),
                    fontSize = 13.sp, color = TealDark, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
        }

        // 当前节点卡：点卡片去代理页，点模式胶囊循环切换模式
        WhiteCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 52.dp, height = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFE53935)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("★", color = Color.White, fontSize = 18.sp)
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    state.nodeName,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextMain,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenProxies() },
                )
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFE0F2F1))
                        .clickable {
                            val next = when (state.mode) {
                                "rule" -> "global"
                                "global" -> "direct"
                                else -> "rule"
                            }
                            scope.launch {
                                try {
                                    Api.request(
                                        "PATCH", "/api/mihomo/configs",
                                        JSONObject().put("mode", next),
                                    )
                                    if (state.running) {
                                        try {
                                            Api.request("POST", "/api/core/restart", JSONObject())
                                        } catch (e: Exception) {
                                            // 与旧版一致：重启失败忽略，模式已保存
                                        }
                                    }
                                    Toast.makeText(
                                        context,
                                        "代理模式已切换为 ${modeLabel(next)}",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    try {
                                        state.overview = Api.request("GET", "/api/overview")
                                    } catch (e: Exception) {
                                        // 轮询会补上
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text("${modeLabel(state.mode)} ▾", color = TealDark, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(6.dp))
                Text("›", color = TextSub, fontSize = 18.sp)
            }
            Spacer(Modifier.height(14.dp))
            // 配额进度条（原版同款）：暂无配额数据，只画左端一小段占位
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE4EAE6))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(0.02f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF37474F))
                )
            }
        }

        Text("快捷入口", fontSize = 14.sp, color = TextSub)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 第一版：流量监控/自定义 Host/活跃连接/日志先跳旧版界面对应功能
            listOf(
                Triple("流量监控", "◎", Color(0xFFDFF3EE) to TealDark),
                Triple("自定义 Host", "⚡", Color(0xFFFFF3D6) to Color(0xFFB8860B)),
                Triple("活跃连接", "⇄", Color(0xFFE2F5E9) to Color(0xFF2E7D32)),
                Triple("日志", "☰", Color(0xFFEDE7F6) to Color(0xFF6A4C93)),
            ).forEach { (label, glyph, colors) ->
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .height(92.dp)
                        .clickable { onOpenLegacy() },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.first),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(glyph, color = colors.second, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(label, fontSize = 12.sp, color = TextMain, maxLines = 1)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
