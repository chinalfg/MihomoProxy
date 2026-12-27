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
private fun SegRow(label: String, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 15.sp, color = TextMain, maxLines = 1, modifier = Modifier.width(64.dp))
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
    onEdit: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val dark = LiveTheme.palette.dark
    Row(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    selected -> LiveTheme.palette.card.copy(alpha = 0.9f)
                    dark -> Color.White.copy(alpha = 0.08f)
                    else -> Color.White.copy(alpha = 0.35f)
                },
            )
            .border(1.dp, if (selected) GlassBorder else GlassBorder.copy(alpha = 0.6f), RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            label, fontSize = 15.sp, maxLines = 1,
            color = if (selected) TealDark else TextMain,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
        if (onEdit != null) {
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .clickable(enabled = enabled, onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit, contentDescription = "编辑配置",
                    tint = if (selected) TealDark else TextSub,
                    modifier = Modifier.size(13.dp),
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
            // 头像：旧版 web APP_LOGO 同一张图，base64 内嵌
            val logo = remember {
                try {
                    // 头像 base64 内嵌（推送通道不支持二进制文件，不能放 assets）
                    val bytes = android.util.Base64.decode(LOGO_B64, android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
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
                    .background(SoftColor)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("PRE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TealDark)
            }
            Spacer(Modifier.weight(1f))
            if (state.running) {
                val mem = state.overview?.optLong("mem_mib", 0) ?: 0
                val cpu = state.overview?.optDouble("cpu", 0.0) ?: 0.0
                Text("内存 $mem MB · CPU ${cpu.toInt()}%", fontSize = 12.sp, color = TextSub, maxLines = 1)
            }
        }

        // FlClash 仪表盘整张状态卡：状态胶囊 + 国旗/IP/标签 +
        // 运行时长/组织 + 右侧花瓣电源开关，透明毛玻璃底（同其他卡）
        val egressInfo = egress?.optJSONObject(if (state.running) "proxied" else "direct")
        val exitIp = egressInfo?.optString("ip", "")?.ifBlank { "—" } ?: "—"
        val exitOrg = egressInfo?.optString("org", "")?.ifBlank { "—" } ?: "—"
        val ipType = egressInfo?.optString("ip_type", "") ?: ""
        val latencyMs = egressInfo?.optLong("latency_ms", 0L) ?: 0L
        val quality = when {
            latencyMs in 1..1000 -> "优"
            latencyMs in 1001..2500 -> "良"
            else -> ""
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                // 透明毛玻璃：同其他卡 CardColor，无粉底
                .background(CardColor)
                .border(1.dp, GlassBorder, RoundedCornerShape(28.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 状态图标：波形线（照 FlClash 仪表盘）
                androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
                    val stroke = 1.8.dp.toPx()
                    drawRoundRect(
                        color = TextSub,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                    )
                    val pts = listOf(
                        0.18f to 0.55f, 0.38f to 0.55f, 0.48f to 0.30f,
                        0.60f to 0.72f, 0.70f to 0.55f, 0.84f to 0.55f,
                    )
                    for (i in 0 until pts.size - 1) {
                        drawLine(
                            color = TextMain,
                            start = androidx.compose.ui.geometry.Offset(
                                pts[i].first * size.width, pts[i].second * size.height,
                            ),
                            end = androidx.compose.ui.geometry.Offset(
                                pts[i + 1].first * size.width, pts[i + 1].second * size.height,
                            ),
                            strokeWidth = stroke,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text("状态", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (state.running) Color(0xFF16A34A) else Color(0xFF9AA3AF),
                        )
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                ) {
                    Text(
                        if (state.running) "● 运行中" else "● 已停止",
                        color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1,
                    )
                }
                Spacer(Modifier.weight(1f))
                // 内核名保留在卡顶右侧（TUN 栈切换已进灰色框）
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
                Text(
                    coreName + if (versionLabel.isNotBlank()) " $versionLabel" else "",
                    color = TextSub, fontSize = 12.sp, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                flagEmoji(egressInfo?.optString("country_code", "") ?: ""),
                                fontSize = 30.sp, maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                exitIp,
                                fontSize = if (exitIp.length > 15) 16.sp else 23.sp,
                                fontWeight = FontWeight.Bold, color = TextMain,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            // 标签行恒占高，无标签时也不塌，卡高稳定
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.height(24.dp)) {
                            if (ipType.isNotBlank() || quality.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (ipType.isNotBlank()) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color.Black.copy(alpha = 0.07f))
                                                .padding(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text(ipType, fontSize = 13.sp, color = TextSub, maxLines = 1)
                                        }
                                    }
                                    if (quality.isNotBlank()) {
                                        Box(
                                            Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(Color(0xFF16A34A))
                                                .padding(horizontal = 14.dp, vertical = 4.dp),
                                        ) {
                                            Text(
                                                quality, fontSize = 13.sp, color = Color.White,
                                                fontWeight = FontWeight.SemiBold, maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row {
                        Column {
                            Text("运行时长", fontSize = 13.sp, color = TextSub, maxLines = 1)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                fmtUptime(uptimeSec),
                                fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                color = TextMain, maxLines = 1,
                            )
                        }
                        Spacer(Modifier.width(28.dp))
                        Column(Modifier.weight(1f)) {
                            Text("组织", fontSize = 13.sp, color = TextSub, maxLines = 1)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                exitOrg,
                                fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                                color = TextMain, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
        // 大电源开关：FlClash 仪表盘 Bloom 样式——停止是主题色圆，启动后
        // 展开成 9 瓣花边（cookie9）+ 中间白圆盘，电源图标变主题色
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
                    drawPath(path, color = Teal)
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
                            Color.White, Teal, (disc / 0.6f).coerceIn(0f, 1f),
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
        // 灰色框三行：运行模式 / 接管方式(TUN/eBPF/TProxy) / 配置(免流/不免流)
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
        val currentOv = overrideData?.optJSONObject("override")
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
                    SegBtn(modeLabel(m), selected = state.mode == m, modifier = Modifier.weight(1f)) {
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
                    ) {
                        switchStack(choice)
                    }
                }
            }
            SegRow("配置") {
                for (label in listOf("免流", "不免流")) {
                    SegBtn(
                        label,
                        selected = overrideActive(currentOv) && currentOv?.optString("name") == label,
                        modifier = Modifier.weight(1f),
                        enabled = !overrideBusy,
                        onEdit = {
                            // 先拉最新覆写数据再打开编辑页，保证预填的是当前内容
                            AppScope.launch {
                                try { overrideData = Api.request("GET", "/api/override") } catch (e: Exception) { }
                                editOverrideLabel = label
                            }
                        },
                    ) { selectBuiltin(label) }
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
