package com.mihomobox.app.nativeui

import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import com.mihomobox.app.TakeoverModeStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** 全局当前 palette，由 AppShell 根部从 ThemeStore 同步；颜色常量 getter 读它，
 *  Compose 读取 mutableState 会订阅，改主题各页立即重组生效。 */
object LiveTheme {
    var palette by mutableStateOf(
        ThemePalette(
            dark = false,
            bg = Color(0xFFF4F7F5),
            card = Color.White,
            text = Color(0xFF1A1D21),
            sub = Color(0xFF7A828E),
            border = Color(0xFFE1E8E4),
            primary = Color(0xFF00897B),
            primarySoft = Color(0xFF00897B).copy(alpha = 0.14f),
            cardAlpha = 1f,
        )
    )
}

val Teal: Color get() = LiveTheme.palette.primary
val TealDark: Color
    get() = if (LiveTheme.palette.dark) {
        LiveTheme.palette.primary
    } else {
        androidx.compose.ui.graphics.lerp(LiveTheme.palette.primary, Color.Black, 0.18f)
    }
val CardColor: Color get() = LiveTheme.palette.card.copy(alpha = LiveTheme.palette.cardAlpha)
/** 毛玻璃高光边框：浅色白边、深色淡白边。 */
val GlassBorder: Color
    get() = if (LiveTheme.palette.dark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.55f)
    }
val SoftColor: Color get() = LiveTheme.palette.primarySoft
val BorderColor: Color get() = LiveTheme.palette.border
const val LOGO_B64 = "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"
val PageBg: Color
    get() = LiveTheme.palette.let {
        // 有背景图时页面根背景半透明，让根部背景图透出来
        if (it.cardAlpha < 1f) it.bg.copy(alpha = 0.25f) else it.bg
    }
val TextMain: Color get() = LiveTheme.palette.text
val TextSub: Color get() = LiveTheme.palette.sub

/**
 * 原生壳启动 Activity。全部功能走原生页面，不再跳旧版 WebView
 * （MainActivity 代码保留，但原生壳内无入口）。
 */
class NativeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        ThemeStore.init(this)
        requestVpnPermission()
        setContent {
            ThemedRoot { AppShell(intent?.getStringExtra("open_page")) }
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
    // 内核名以 overview.core.name 为准（后端 currentCoreInfo），
    // overview 还没拉到时先显示「内核」，不再写死具体内核名
    val coreName: String
        get() = overview?.optJSONObject("core")?.optString("name", "")
            ?.ifBlank { "内核" } ?: "内核"
    val version: String get() = overview?.optString("version", "") ?: ""

}

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("首页", Icons.Filled.Home),
    PROXIES("代理", Icons.Filled.Share),
    PROFILES("订阅", Icons.Filled.List),
    SETTINGS("设置", Icons.Filled.Settings),
}

/** 全局主题根：同步 ThemeStore palette 到 LiveTheme，铺背景图，文本缩放，
 *  MaterialTheme 与状态栏图标跟随深浅。改主题立即生效，不用重启。 */
@Composable
fun ThemedRoot(content: @Composable () -> Unit) {
    val palette = rememberThemePalette()
    val prefs by ThemeStore.state.collectAsState()
    SideEffect { LiveTheme.palette = palette }
    val view = LocalView.current
    SideEffect {
        @Suppress("DEPRECATION")
        view.systemUiVisibility = if (palette.dark) {
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        } else {
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }
    val bgBitmap = remember(prefs.bgPath, prefs.bgVersion) {
        val path = prefs.bgPath
        if (path == null) {
            null
        } else {
            try {
                android.graphics.BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }
    val density = LocalDensity.current
    val scale = ThemeStore.textScaleFactor(prefs)
    val scheme = if (palette.dark) {
        darkColorScheme(
            primary = palette.primary,
            background = palette.bg,
            surface = palette.card.copy(alpha = 0.92f),
            onSurface = palette.text,
            onBackground = palette.text,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            background = palette.bg,
            surface = palette.card.copy(alpha = 0.92f),
            onSurface = palette.text,
            onBackground = palette.text,
        )
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale * scale)
    ) {
        MaterialTheme(colorScheme = scheme) {
            Box(Modifier.fillMaxSize().background(palette.bg)) {
                if (bgBitmap != null) {
                    Image(
                        bitmap = bgBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        // 背景图原样显示不模糊，毛玻璃靠卡片半透明+边框
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(Modifier.fillMaxSize().background(palette.bg.copy(alpha = 0.08f)))
                }
                content()
            }
        }
    }
}

@Composable
fun AppShell(openPage: String? = null) {
    val state = remember { AppState() }
    var tab by remember { mutableStateOf(Tab.HOME) }
    // 子页面：traffic/host/conns/logs/kernel:params|dns|sniffer/theme/about，null 为主 tab 页
    var subPage by remember { mutableStateOf<String?>(openPage) }
    // 使用声明：每次冷启动进 App 就弹，同意后本次运行不再弹
    var showCompliance by remember { mutableStateOf(true) }
    if (showCompliance) {
        val activity = LocalContext.current as? ComponentActivity
        ComplianceDialog(
            onAgree = { showCompliance = false },
            onDisagree = { activity?.finish() },
        )
    }

    // 前后台感知：进后台暂停全部轮询（别在后台打内核控制接口），
    // 回前台 LaunchedEffect 重启立即拉一次。
    var foreground by remember { mutableStateOf(true) }
    val lifecycleOwner = LocalContext.current as? ComponentActivity
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> foreground = true
                Lifecycle.Event.ON_STOP -> foreground = false
                else -> {}
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    // 5 秒轮询 overview 刷新运行状态；失败静默（与旧版一致）。
    LaunchedEffect(foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            try {
                val ov = Api.request("GET", "/api/overview")
                state.overview = ov
            } catch (e: Exception) {
                // 忽略轮询中的临时错误
            }
            delay(5000)
        }
    }
    // 当前节点名来自代理组（与旧版 currentNodeName 同逻辑），15 秒低频刷新，
    // 仅内核运行且在前台时跑（全量 /proxies 不便宜）。
    LaunchedEffect(foreground, state.running) {
        if (!foreground || !state.running) return@LaunchedEffect
        while (true) {
            try {
                val data = Api.request("GET", "/api/mihomo/proxies")
                state.nodeName = pickNodeName(data) ?: state.overview?.optString("active", "未选择")
                    ?: "未选择"
            } catch (e: Exception) {
                // 内核未运行时接口不可用，保持上次显示
            }
            delay(15000)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // 悬浮胶囊底栏（原版同款）：白底大圆角、左右/底部留边距
            // 四项严格等宽：按可用宽均分算死每项宽度，选中胶囊与未选同宽居中
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(28.dp))
                    .padding(6.dp)
            ) {
                val itemWidth = (maxWidth - 4.dp * (Tab.entries.size - 1)) / Tab.entries.size
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                Tab.entries.forEach { t ->
                    val selected = tab == t
                    Column(
                        Modifier
                            .width(itemWidth)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (selected) SoftColor else Color.Transparent)
                            .clickable { tab = t; subPage = null }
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
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val sub = subPage
            if (sub != null) {
                val back = { subPage = null }
                when {
                    sub == "traffic" -> TrafficPage(state, back)
                    sub == "host" -> HostPage(state, back)
                    sub == "conns" -> ConnectionsPage(state, back)
                    sub == "logs" -> LogsPage(state, back)
                    sub.startsWith("kernel:") -> KernelSettingsPage(
                        state, back, initialTab = sub.removePrefix("kernel:")
                    )
                    sub == "perapp" -> PerAppProxyPage(state, back)
                    sub == "theme" -> ThemePage(state, back)
                    sub == "about" -> AboutPage(state, back)
                    else -> { subPage = null }
                }
            } else when (tab) {
                Tab.HOME -> HomePage(
                    state = state,
                    onOpenProxies = { tab = Tab.PROXIES },
                    onOpenTool = { label ->
                        subPage = when (label) {
                            "流量监控" -> "traffic"
                            "自定义 Host" -> "host"
                            "活跃连接" -> "conns"
                            else -> "logs"
                        }
                    },
                )
                Tab.PROXIES -> ProxiesPage(state)
                Tab.PROFILES -> ProfilesPage(state)
                Tab.SETTINGS -> SettingsPage(state) { title ->
                    subPage = when (title) {
                        "运行参数" -> "kernel:params"
                        "DNS 设置" -> "kernel:dns"
                        "域名嗅探" -> "kernel:sniffer"
                        "分应用代理" -> "perapp"
                        "主题" -> "theme"
                        else -> "about"
                    }
                }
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

/** 国家代码转国旗 emoji（区域指示符），拿不到回退地球。 */
fun flagEmoji(code: String): String {
    val c = code.trim().uppercase()
    if (c.length != 2 || !c.all { it in 'A'..'Z' }) return "🌐"
    return c.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** 运行时长 HH:MM:SS（超 24h 小时继续累加）。 */
fun fmtUptime(sec: Long): String {
    val v = sec.coerceAtLeast(0)
    return String.format("%02d:%02d:%02d", v / 3600, (v % 3600) / 60, v % 60)
}

@Composable
fun WhiteCard(modifier: Modifier = Modifier, contentPadding: androidx.compose.ui.unit.Dp = 18.dp, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardColor),
        border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(contentPadding)) { content() }
    }
}


/** 灰色框分段行：左标签 + 右等宽胶囊按钮（选中白色高亮+主题色字，无蓝色）。 */
@Composable
private fun SegRow(
    label: String,
    // 标签宽默认 64dp（运行模式/接管方式四字）；配置只有两字，
    // 传窄宽贴近胶囊，免得标签后面留一大块白
    labelWidth: androidx.compose.ui.unit.Dp = 64.dp,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, color = TextMain, maxLines = 1, modifier = Modifier.width(labelWidth))
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun SegBtn(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    // statusPill=true 时用顶部「运行中/已停止」绿色胶囊样式：
    // 选中绿底白字，未选中灰底灰字，无描边、无前置圆点
    statusPill: Boolean = false,
    // compact=true 时再缩到「运行中」小胶囊大小（配置行）；运行模式/接管方式只换样式、保持大胶囊
    compact: Boolean = statusPill,
    onEdit: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val dark = LiveTheme.palette.dark
    Row(
        modifier
            .height(if (compact) 20.dp else 38.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    statusPill && selected -> Color(0xFF16A34A)
                    statusPill -> SoftColor
                    selected -> LiveTheme.palette.card.copy(alpha = 0.9f)
                    dark -> Color.White.copy(alpha = 0.08f)
                    else -> Color.White.copy(alpha = 0.35f)
                },
            )
            .then(
                if (statusPill) Modifier
                else Modifier.border(1.dp, if (selected) GlassBorder else GlassBorder.copy(alpha = 0.6f), RoundedCornerShape(50))
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            label,
            fontSize = if (compact) 11.sp else 15.sp, maxLines = 1,
            color = when {
                statusPill && selected -> Color.White
                statusPill -> TextSub
                selected -> TealDark
                else -> TextMain
            },
            fontWeight = if (selected || statusPill) FontWeight.Bold else FontWeight.Normal,
        )
        if (onEdit != null) {
            Spacer(Modifier.width(if (compact) 3.dp else 4.dp))
            Box(
                Modifier.size(if (compact) 16.dp else 24.dp).clip(CircleShape)
                    .clickable(enabled = enabled, onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit, contentDescription = "编辑配置",
                    tint = when {
                        statusPill && selected -> Color.White
                        statusPill -> TextSub
                        selected -> TealDark
                        else -> TextSub
                    },
                    modifier = Modifier.size(if (compact) 11.dp else 13.dp),
                )
            }
        }
    }
}

@Composable
private fun HomePage(state: AppState, onOpenProxies: () -> Unit, onOpenTool: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var overrideData by remember { mutableStateOf<JSONObject?>(null) }
    var tunStack by remember { mutableStateOf<String?>(null) } // 接管方式 tun/ebpf/tproxy，null=未拉到先不亮
    var egress by remember { mutableStateOf<JSONObject?>(null) }
    // 实时流量：运行中每秒拉累计量，差值算速率，历史留 40 个点画折线
    var downTotal by remember { mutableStateOf(0.0) }
    var upTotal by remember { mutableStateOf(0.0) }
    var connCount by remember { mutableStateOf(0) }
    var downSpeed by remember { mutableStateOf(0.0) }
    var upSpeed by remember { mutableStateOf(0.0) }
    var speedHist by remember { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(state.running) {
        downSpeed = 0.0; upSpeed = 0.0; speedHist = emptyList()
        if (!state.running) {
            downTotal = 0.0; upTotal = 0.0; connCount = 0
            return@LaunchedEffect
        }
        var prevDown = -1.0
        var prevUp = -1.0
        var prevAt = 0L
        while (true) {
            try {
                val t = Api.request("GET", "/api/traffic-summary")
                val d = t.optDouble("downloadTotal", 0.0)
                val u = t.optDouble("uploadTotal", 0.0)
                val now = System.currentTimeMillis()
                if (prevDown >= 0 && now > prevAt) {
                    val dt = (now - prevAt) / 1000.0
                    downSpeed = (d - prevDown).coerceAtLeast(0.0) / dt
                    upSpeed = (u - prevUp).coerceAtLeast(0.0) / dt
                    speedHist = (speedHist + downSpeed.toFloat()).takeLast(40)
                }
                prevDown = d; prevUp = u; prevAt = now
                downTotal = d; upTotal = u
                connCount = t.optInt("connections", 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 下一秒再试，速率保持
            }
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        try {
            // 初始高亮跟后端实际接管方式走，并同步本地镜像给 VpnService
            val stack = Api.request("GET", "/api/tun-stack").optString("stack", "tun")
            tunStack = if (stack == "ebpf" || stack == "tproxy") stack else "tun"
            TakeoverModeStore.setMode(context, tunStack)
        } catch (e: Exception) {
            tunStack = TakeoverModeStore.getMode(context) // 拉不到按本地镜像
        }
    }
    // 出口随启停刷新：运行中看代理出口，停止看直连出口。
    // 后端 egress 有 5 分钟缓存，启停后必须 refresh=1 才不拿旧数据。
    LaunchedEffect(state.running) {
        if (state.running) delay(600)
        try {
            egress = Api.request("GET", "/api/egress?refresh=1", timeoutMs = 20_000)
        } catch (e: Exception) {
            // 状态卡保持 —
        }
    }
    // 运行时长：以 overview.uptime 为准，每秒本地递增，轮询回来再校准
    var uptimeSec by remember { mutableStateOf(0L) }
    LaunchedEffect(state.overview?.optLong("uptime", 0L), state.running) {
        uptimeSec = if (state.running) state.overview?.optLong("uptime", 0L) ?: 0L else 0L
        while (state.running) {
            delay(1000)
            uptimeSec++
        }
    }

    LaunchedEffect(Unit) {
        try {
            overrideData = Api.request("GET", "/api/override")
        } catch (e: Exception) {
            // 入口保持「不启动」
        }
    }

    // 启停共用：花瓣开关和左半胶囊都走这里
    fun togglePower() {
        if (busy) return
        busy = true
        val action = if (state.running) "stop" else "start"
        AppScope.launch {
            try {
                Api.request("POST", "/api/core/$action", JSONObject())
                val wantRunning = action != "stop"
                var done = false
                for (i in 0 until 80) {
                    try {
                        val ov = Api.request("GET", "/api/overview")
                        state.overview = ov
                        if (ov.optBoolean("running") == wantRunning) {
                            done = true
                            break
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 继续等下一轮
                    }
                    delay(500)
                }
                Toast.makeText(
                    context,
                    when {
                        done && wantRunning -> "内核已启动"
                        done -> "内核已停止"
                        wantRunning -> "启动超时，请查看日志"
                        else -> "停止超时，请查看日志"
                    },
                    if (done) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
                ).show()
            } catch (e: CancellationException) {
                // 取消静默
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                busy = false
            }
        }
    }

    // 一屏排布：不滚动，各区块压缩间距/高度放下
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mihomo Proxy", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)
                    Spacer(Modifier.width(8.dp))
                    // 原 PRE 位置改状态胶囊：运行中绿底、已停止灰底，点按启停
                    // （与花瓣开关共用 togglePower，busy 时禁用）
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (state.running) Color(0xFF16A34A) else SoftColor)
                            .clickable(enabled = !busy) { togglePower() }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            if (state.running) "运行中" else "已停止",
                            fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            color = if (state.running) Color.White else TextSub,
                            maxLines = 1,
                        )
                    }
                }
                // 内核行只在开启后显示：Mihomo Proxy 标题下面
                // 「内核运行状态 · 内核名/版本」全名不截断，同 mihomo_box 主页副标题；
                // 不开启不显示
                if (state.running) {
                    val coreName = state.coreName
                    val versionLabel = state.version.trim().let { v ->
                        when {
                            v.isBlank() -> ""
                            v.startsWith(coreName, ignoreCase = true) &&
                                v.length > coreName.length &&
                                v[coreName.length] == ' ' ->
                                v.drop(coreName.length).trim()
                            v.startsWith("dance-rs ", ignoreCase = true) ->
                                v.drop("dance-rs ".length).trim()
                            else -> v
                        }
                    }
                    val coreLabel = coreName + if (versionLabel.isNotBlank()) " $versionLabel" else ""
                    Text(
                        "内核运行状态 · $coreLabel",
                        color = TextSub, fontSize = 12.sp, softWrap = true,
                    )
                }
            }
        }

        var overrideBusy by remember { mutableStateOf(false) }
        var editOverrideLabel by remember { mutableStateOf<String?>(null) }
        fun selectBuiltin(label: String) {
            if (overrideBusy) return
            overrideBusy = true
            AppScope.launch {
                try {
                    var data = overrideData
                    if (data?.optJSONArray("builtins") == null) {
                        data = Api.request("GET", "/api/override")
                        overrideData = data
                    }
                    val builtins = data?.optJSONArray("builtins")
                    var target: JSONObject? = null
                    if (builtins != null) {
                        for (i in 0 until builtins.length()) {
                            val b = builtins.optJSONObject(i) ?: continue
                            if (b.optString("name") == label) { target = b; break }
                        }
                    }
                    if (target == null) throw Exception("找不到内置覆写「$label」")
                    val payload = JSONObject()
                        .put("name", label)
                        .put("enabled", true)
                        .put("kind", target.optString("kind").ifBlank { "js" })
                        .put("content", target.optString("content"))
                    Api.request("PUT", "/api/override", JSONObject().put("override", payload))
                    overrideData = try { Api.request("GET", "/api/override") } catch (e: Exception) { data }
                    Toast.makeText(context, "已启用「$label」配置", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    showErrorToast(context, e)
                } finally {
                    overrideBusy = false
                }
            }
        }
        val currentOv = overrideData?.optJSONObject("override")
        // 状态卡：左列三行（配置/运行时长/内存CPU）与右侧花瓣电源开关
        // 同高 92dp、上下撑满分布，不留空缝；透明毛玻璃底（同其他卡）
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                // 透明毛玻璃：同其他卡 CardColor，无粉底
                .background(CardColor)
                .border(1.dp, GlassBorder, RoundedCornerShape(28.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f).height(92.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
            // 状态已移到顶部标题旁（原 PRE 胶囊），卡里只留配置行
            SegRow("配置", labelWidth = 34.dp) {
                // 免流、不免流同一行，不免流在免流后面；
                // 标签收窄贴近胶囊，两胶囊固定 80dp 等宽、不再撑满
                // （撑满太长），高度仍是运行中胶囊的 20dp
                for (label in listOf("免流", "不免流")) {
                    SegBtn(
                        label,
                        modifier = Modifier.width(80.dp),
                        selected = overrideActive(currentOv) && currentOv?.optString("name") == label,
                        enabled = !overrideBusy,
                        statusPill = true,
                        onEdit = {
                            AppScope.launch {
                                try { overrideData = Api.request("GET", "/api/override") } catch (e: Exception) { }
                                editOverrideLabel = label
                            }
                        },
                    ) { selectBuiltin(label) }
                }
            }
                    // 运行时长：标签用顶部「运行中」那种胶囊
                    // （运行绿底白字、停止灰底灰字，同大小），后面时间加粗
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (state.running) Color(0xFF16A34A) else SoftColor)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                "运行时长",
                                fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = if (state.running) Color.White else TextSub,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            fmtUptime(uptimeSec),
                            color = TextMain, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    }
                    // 内核名/版本已移到顶部 Mihomo Proxy 标题下面，
                    // 状态卡里只留内存/CPU；停止时占位显示 --，三行高度不变不留缝
                    val mem = state.overview?.optLong("mem_mib", 0) ?: 0
                    val cpu = state.overview?.optDouble("cpu", 0.0) ?: 0.0
                    Text(
                        if (state.running) "内存 $mem MB · CPU ${cpu.toInt()}%"
                        else "内存 -- MB · CPU --%",
                        color = TextSub, fontSize = 12.sp, maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
        // 大电源开关：FlClash 仪表盘 Bloom 样式——停止是主题色圆，启动后
        // 展开成 9 瓣花边（cookie9）且外圈变绿（与运行中胶囊同色）+
        // 中间白圆盘，电源图标变绿
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            val bloom by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (state.running) 1f else 0f,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = if (state.running) 540 else 420,
                    easing = androidx.compose.animation.core.CubicBezierEasing(0.3f, 1.25f, 0.5f, 1f),
                ),
                label = "powerBloom",
            )
            Box(
                Modifier
                    .size(92.dp)
                    .clickable(enabled = !busy) { togglePower() },
                contentAlignment = Alignment.Center,
            ) {
                // 96dp 基准：停止圆 0.92 倍，运行花边 1.10 倍、白盘 0.66 倍
                androidx.compose.foundation.Canvas(Modifier.size(92.dp)) {
                    val base = 80.dp.toPx()
                    val cx = size.width / 2
                    val cy = size.height / 2
                    val prog = bloom.coerceIn(0f, 1.15f)
                    val extent = base * (0.92f + (1.10f - 0.92f) * prog)
                    val amp = 0.065f * prog.coerceAtMost(1f)
                    val turn = prog * (2f * Math.PI.toFloat() / 9f)
                    val path = androidx.compose.ui.graphics.Path()
                    val steps = 180
                    for (i in 0..steps) {
                        val a = i.toFloat() / steps * 2f * Math.PI.toFloat()
                        val r = extent / 2f * (1f - amp * kotlin.math.cos(9f * (a - turn)))
                        val x = cx + r * kotlin.math.cos(a)
                        val y = cy + r * kotlin.math.sin(a)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close()
                    // 开启后花瓣外圈变绿，随展开动画从主题色渐变过去
                    drawPath(
                        path,
                        color = androidx.compose.ui.graphics.lerp(
                            Teal, Color(0xFF16A34A), prog.coerceIn(0f, 1f),
                        ),
                    )
                    // 白圆盘延迟 40ms 展开
                    val disc = ((prog * 540f - 40f) / 500f).coerceIn(0f, 1f)
                    if (disc > 0f) {
                        val dr = base * 0.66f / 2f * disc
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.16f),
                            radius = dr,
                            center = androidx.compose.ui.geometry.Offset(cx, cy + 2.dp.toPx() * disc),
                        )
                        drawCircle(
                            color = LiveTheme.palette.card,
                            radius = dr,
                            center = androidx.compose.ui.geometry.Offset(cx, cy),
                        )
                    }
                    if (!busy) {
                        val glyph = androidx.compose.ui.graphics.lerp(
                            Color.White, Color(0xFF16A34A), (disc / 0.6f).coerceIn(0f, 1f),
                        )
                        val gr = base * 0.26f / 2f + 4.dp.toPx()
                        val stroke = 3.5.dp.toPx()
                        drawArc(
                            color = glyph,
                            startAngle = -55f,
                            sweepAngle = 290f,
                            useCenter = false,
                            topLeft = androidx.compose.ui.geometry.Offset(cx - gr, cy - gr + 3.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(gr * 2, gr * 2),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = stroke,
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            ),
                        )
                        drawLine(
                            color = glyph,
                            start = androidx.compose.ui.geometry.Offset(cx, cy - gr - 2.dp.toPx()),
                            end = androidx.compose.ui.geometry.Offset(cx, cy - gr * 0.25f),
                            strokeWidth = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
                if (busy) {
                    CircularProgressIndicator(
                        color = if (state.running) Teal else Color.White,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
        }

        // 灰色框两行：运行模式 / 接管方式(TUN/eBPF/TProxy)；配置行已移到状态卡
        fun switchMode(m: String) {
            if (m == state.mode) return
            AppScope.launch { // 含重启，不随组合取消
                try {
                    Api.request("PATCH", "/api/mihomo/configs", JSONObject().put("mode", m))
                    if (state.running) {
                        try {
                            Api.request("POST", "/api/core/restart", JSONObject())
                        } catch (e: Exception) {
                            // 与旧版一致：重启失败忽略，模式已保存
                        }
                    }
                    Toast.makeText(context, "代理模式已切换为 ${modeLabel(m)}", Toast.LENGTH_SHORT).show()
                    try {
                        state.overview = Api.request("GET", "/api/overview")
                    } catch (e: Exception) {
                        // 轮询会补上
                    }
                } catch (e: Exception) {
                    showErrorToast(context, e)
                }
            }
        }
        fun switchStack(choice: String) {
            // 接管方式三选一：TUN 建 VPN，eBPF/TProxy 不建（需 root）
            if (choice == tunStack) return
            val prev = tunStack
            tunStack = choice // 先高亮，失败回滚
            TakeoverModeStore.setMode(context, choice)
            AppScope.launch {
                try {
                    val res = Api.request("PUT", "/api/tun-stack", JSONObject().put("stack", choice))
                    val stack = res.optString("stack", choice)
                    tunStack = if (stack == "ebpf" || stack == "tproxy") stack else "tun"
                    TakeoverModeStore.setMode(context, tunStack)
                    val label = TakeoverModeStore.label(tunStack)
                    val suffix = if (tunStack == "tun") "" else "（需要 root）"
                    Toast.makeText(context, "接管方式已切换为 $label$suffix", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    tunStack = prev
                    if (prev != null) TakeoverModeStore.setMode(context, prev)
                    showErrorToast(context, e, long = false)
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(CardColor)
                .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SegRow("运行模式") {
                for (m in listOf("rule", "global", "direct")) {
                    SegBtn(modeLabel(m), selected = state.mode == m, modifier = Modifier.weight(1f), statusPill = true, compact = false) {
                        switchMode(m)
                    }
                }
            }
            SegRow("接管方式") {
                for ((choice, label) in listOf("tun" to "TUN", "ebpf" to "eBPF", "tproxy" to "TProxy")) {
                    SegBtn(
                        label,
                        selected = choice == tunStack,
                        modifier = Modifier.weight(1f),
                        statusPill = true,
                        compact = false,
                    ) {
                        switchStack(choice)
                    }
                }
            }
        }

        editOverrideLabel?.let { lbl ->
            OverrideDialog(
                initial = overrideData,
                prefillName = lbl,
                onDismiss = { editOverrideLabel = null },
                onChanged = { fresh -> if (fresh != null) overrideData = fresh },
            )
        }

        // 出口卡：国内=直连出口，国外=代理出口（/api/egress 的 direct/proxied）
        var hideIp by remember { mutableStateOf(false) }
        var egressBusy by remember { mutableStateOf(false) }
        fun exitLine(info: JSONObject?, fallback: String): String {
            val label = info?.optString("label", "") ?: ""
            val ip = info?.optString("ip", "") ?: ""
            if (label.isBlank() && ip.isBlank()) return fallback
            val shownIp = if (hideIp) "•••.•••.•••.•••" else ip
            return listOf(label, if (shownIp.isNotBlank()) "($shownIp)" else "")
                .filter { it.isNotBlank() }.joinToString(" ")
        }
        WhiteCard(contentPadding = 14.dp) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("国内出口", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        exitLine(egress?.optJSONObject("direct"), "获取中…"),
                        fontSize = 13.sp, color = TextSub, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("国外出口", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        exitLine(
                            egress?.optJSONObject("proxied"),
                            if (state.running) "获取中…" else "未启动",
                        ),
                        fontSize = 13.sp, color = TextSub, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Text(
                    if (hideIp) "🙈" else "👁",
                    fontSize = 17.sp, maxLines = 1,
                    modifier = Modifier
                        .clickable { hideIp = !hideIp }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
                if (egressBusy) {
                    CircularProgressIndicator(
                        color = TealDark, modifier = Modifier.size(20.dp).padding(top = 2.dp),
                    )
                } else {
                    Icon(
                        Icons.Filled.Refresh, contentDescription = "刷新出口",
                        tint = TextSub, modifier = Modifier.size(21.dp)
                            .clickable {
                                egressBusy = true
                                AppScope.launch {
                                    try {
                                        egress = Api.request(
                                            "GET", "/api/egress?refresh=1", timeoutMs = 20_000,
                                        )
                                    } catch (e: Exception) {
                                        showErrorToast(context, e, long = false)
                                    } finally {
                                        egressBusy = false
                                    }
                                }
                            }.padding(top = 2.dp),
                    )
                }
            }
        }

        // 实时流量卡：每秒拉 /api/traffic-summary 累计量算速率，折线为下载速率历史
        WhiteCard(contentPadding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("实时流量", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.06f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text("连接 $connCount", fontSize = 12.sp, color = TextSub, maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "↓ " + fmtBytes(downSpeed) + "/s",
                    fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFF1E88E5), maxLines = 1,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    "↑ " + fmtBytes(upSpeed) + "/s",
                    fontSize = 19.sp, fontWeight = FontWeight.Bold,
                    color = TextMain, maxLines = 1,
                )
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.Canvas(
                    Modifier.weight(1f).height(38.dp),
                ) {
                    val hist = speedHist
                    if (hist.size >= 2) {
                        val maxV = (hist.maxOrNull() ?: 1f).coerceAtLeast(1f)
                        val stepX = size.width / (hist.size - 1)
                        val line = androidx.compose.ui.graphics.Path()
                        val fill = androidx.compose.ui.graphics.Path()
                        hist.forEachIndexed { i, v ->
                            val x = i * stepX
                            val y = size.height - (v / maxV) * (size.height - 4.dp.toPx()) - 2.dp.toPx()
                            if (i == 0) {
                                line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y)
                            } else {
                                line.lineTo(x, y); fill.lineTo(x, y)
                            }
                        }
                        fill.lineTo(size.width, size.height)
                        fill.close()
                        drawPath(fill, color = Color(0xFF1E88E5).copy(alpha = 0.14f))
                        drawPath(
                            line, color = Color(0xFF1E88E5),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.8.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                            ),
                        )
                    } else {
                        drawLine(
                            color = Color(0xFF1E88E5),
                            start = androidx.compose.ui.geometry.Offset(0f, size.height - 2.dp.toPx()),
                            end = androidx.compose.ui.geometry.Offset(size.width, size.height - 2.dp.toPx()),
                            strokeWidth = 1.8.dp.toPx(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (chip in listOf(
                    "累计 " + fmtBytes(downTotal + upTotal),
                    "下载 " + fmtBytes(downTotal),
                    "上传 " + fmtBytes(upTotal),
                )) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.06f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(chip, fontSize = 12.sp, color = TextSub, maxLines = 1)
                    }
                }
            }
        }


        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("快捷入口", fontSize = 14.sp, color = TextSub)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 快捷入口全部走原生页面
            listOf(
                Triple("流量监控", "◉", SoftColor to TealDark),
                Triple("自定义 Host", "⚡", Color(0xFFFFF3D6) to Color(0xFFB8860B)),
                Triple("活跃连接", "⇌", Color(0xFFE2F5E9) to Color(0xFF2E7D32)),
                Triple("日志", "☰", Color(0xFFEDE7F6) to Color(0xFF6A4C93)),
            ).forEach { (label, glyph, colors) ->
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .height(88.dp)
                        .clickable { onOpenTool(label) },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = CardColor),
                    border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorder),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.first),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(glyph, color = colors.second, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                        Spacer(Modifier.height(5.dp))
                        Text(label, fontSize = 12.sp, lineHeight = 16.sp, color = TextMain, maxLines = 1)
                    }
                }
            }
        }
    }
    }

}
