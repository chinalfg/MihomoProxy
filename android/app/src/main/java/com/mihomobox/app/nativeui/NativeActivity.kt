package com.mihomobox.app.nativeui

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import com.mihomobox.app.AppGeneralStore
import com.mihomobox.app.AppSettingsBridge
import com.mihomobox.app.TakeoverModeStore
import com.mihomobox.app.VpnController
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 全局当前 palette，由 AppShell 根部从 ThemeStore 同步；颜色常量 getter 读它，
 *  Compose 读取 mutableState 会订阅，改主题各页立即重组生效。 */
object LiveTheme {
    var palette by mutableStateOf(
        ThemePalette(
            dark = false,
            bg = Color(0xFFF4F8F6),
            card = Color.White,
            text = Color(0xFF171D1B),
            sub = Color(0xFF5F6E69),
            border = Color(0xFFE3EBE7),
            primary = Color(0xFF00897B),
            primarySoft = Color(0xFFD3F0EA),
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
/** 旧版 --tile：浅 #E7EFEB / 深 #1B2623，chip 与抽屉关闭钮底色。 */
val TileColor: Color
    get() = if (LiveTheme.palette.dark) Color(0xFF1B2623) else Color(0xFFE7EFEB)

/** 旧版界面 ICONS 同款线性图标（home/proxy/config/gear/globe/bolt/rules），
 *  路径照抄 旧版界面 的 24 网格 SVG，Canvas 描边 1.8、圆头圆角，
 *  不再用文字符号/实心 material 图标。 */
enum class LineIconKind { HOME, PROXY, CONFIG, GEAR, GLOBE, BOLT, RULES, CHIP, FILES }

@Composable
fun LineIcon(kind: LineIconKind, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.minDimension / 24f
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        val stroke = Stroke(width = 1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, pt(x1, y1), pt(x2, y2), strokeWidth = stroke.width, cap = StrokeCap.Round)
        fun circle(cx: Float, cy: Float, r: Float) =
            drawCircle(color, radius = r * u, center = pt(cx, cy), style = stroke)
        fun path(block: Path.() -> Unit) {
            val path = Path()
            path.block()
            drawPath(path, color, style = stroke)
        }
        fun Path.move(x: Float, y: Float) = moveTo(x * u, y * u)
        fun Path.to(x: Float, y: Float) = lineTo(x * u, y * u)
        when (kind) {
            LineIconKind.HOME -> path {
                move(3f, 10.5f); to(12f, 3f); to(21f, 10.5f)
                move(5.5f, 9.5f); to(5.5f, 21f); to(18.5f, 21f); to(18.5f, 9.5f)
                move(9.5f, 21f); to(9.5f, 15f); to(14.5f, 15f); to(14.5f, 21f)
            }
            LineIconKind.PROXY -> {
                circle(6f, 12f, 2.4f); circle(18f, 5.5f, 2.4f); circle(18f, 18.5f, 2.4f)
                line(8.2f, 10.9f, 15.8f, 6.8f)
                line(8.2f, 13.1f, 15.8f, 17.2f)
            }
            LineIconKind.CONFIG -> {
                line(4f, 7f, 11f, 7f); line(17f, 7f, 20f, 7f)
                line(4f, 12f, 7f, 12f); line(11f, 12f, 20f, 12f)
                line(4f, 17f, 11f, 17f); line(17f, 17f, 20f, 17f)
                circle(15f, 7f, 2f); circle(9f, 12f, 2f); circle(15f, 17f, 2f)
            }
            LineIconKind.GEAR -> path {
                // M14.7 6.3a4.5 4.5 0 0 0-6 6L3 18l3 3 5.7-5.7a4.5 4.5 0 0 0 6-6L14 13l-3-3 3.7-3.7z
                move(14.7f, 6.3f)
                arcTo(
                    Rect(pt(12.7607f - 4.5f, 10.3607f - 4.5f), pt(12.7607f + 4.5f, 10.3607f + 4.5f)),
                    startAngleDegrees = -64.47f, sweepAngleDegrees = -141.06f, forceMoveTo = false,
                )
                to(3f, 18f); to(6f, 21f); to(11.7f, 15.3f)
                arcTo(
                    Rect(pt(13.6393f - 4.5f, 11.2393f - 4.5f), pt(13.6393f + 4.5f, 11.2393f + 4.5f)),
                    startAngleDegrees = 115.53f, sweepAngleDegrees = -141.06f, forceMoveTo = false,
                )
                to(14f, 13f); to(11f, 10f); close()
            }
            LineIconKind.GLOBE -> {
                circle(12f, 12f, 9f)
                line(3f, 12f, 21f, 12f)
                path {
                    move(12f, 3f)
                    cubicTo(15.2f * u, 6.2f * u, 15.2f * u, 17.8f * u, 12f * u, 21f * u)
                    move(12f, 3f)
                    cubicTo(8.8f * u, 6.2f * u, 8.8f * u, 17.8f * u, 12f * u, 21f * u)
                }
            }
            LineIconKind.BOLT -> path {
                move(13f, 2f); to(4f, 14f); to(11f, 14f); to(10f, 22f)
                to(19f, 10f); to(12f, 10f); close()
            }
            LineIconKind.RULES -> {
                line(4f, 6f, 20f, 6f)
                line(4f, 12f, 20f, 12f)
                line(4f, 18f, 13f, 18f)
            }
            LineIconKind.CHIP -> {
                path {
                    move(9f, 7f); to(15f, 7f); to(17f, 9f); to(17f, 15f)
                    to(15f, 17f); to(9f, 17f); to(7f, 15f); to(7f, 9f); close()
                }
                listOf(10f, 14f).forEach { x -> line(x, 3f, x, 7f); line(x, 17f, x, 21f) }
                listOf(10f, 14f).forEach { y -> line(3f, y, 7f, y); line(17f, y, 21f, y) }
            }
            LineIconKind.FILES -> {
                // 文档图标：带折角与两行文本线的纸张
                path {
                    move(7f, 3f); to(14f, 3f); to(18f, 7f); to(18f, 21f)
                    to(7f, 21f); close()
                }
                path {
                    move(14f, 3f); to(14f, 7f); to(18f, 7f)
                }
                line(9.5f, 12f, 15.5f, 12f)
                line(9.5f, 16f, 15.5f, 16f)
            }
        }
    }
}
const val LOGO_B64 = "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"
val PageBg: Color
    get() = LiveTheme.palette.let {
        // 有背景图时页面根背景半透明，让根部背景图透出来
        if (it.cardAlpha < 1f) it.bg.copy(alpha = 0.25f) else it.bg
    }
val TextMain: Color get() = LiveTheme.palette.text
val TextSub: Color get() = LiveTheme.palette.sub

/** 通知点击深链：Activity 已在前台/后台复用（singleTask）时 onNewIntent 投递，
 *  AppShell 消费后跳对应页；序号保证重复点同一页也再次触发。 */
object OpenPageBus {
    var request by mutableStateOf<Pair<String, Int>?>(null)
    private var seq = 0
    fun post(page: String) {
        request = page to ++seq
    }
}

/**
 * 原生壳启动 Activity。全部功能走原生页面（旧版界面已删除）。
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
        // 设置 → 常规：从最近任务中隐藏 / 打开应用自动运行（与 旧版界面同口径）
        AppSettingsBridge.applyHideRecents(
            this, AppGeneralStore.get(this, AppGeneralStore.KEY_HIDE_RECENTS)
        )
        maybeAutoRun()
        setContent {
            ThemedRoot { AppShell(intent?.getStringExtra("open_page")) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 流量通知点击：已运行实例直接跳流量监控页，不重建界面
        intent.getStringExtra("open_page")?.let { OpenPageBus.post(it) }
    }

    private fun maybeAutoRun() {
        if (!AppGeneralStore.get(this, AppGeneralStore.KEY_AUTO_RUN)) return
        Thread {
            try {
                if (mobilebox.Mobilebox.running()) return@Thread
                VpnController(application).startVPN()
            } catch (t: Throwable) {
                android.util.Log.e("MihomoBox", "自动运行启动失败", t)
            }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 退出时最小化开：退后台；关：关闭界面（代理照常运行）
        if (AppGeneralStore.get(this, AppGeneralStore.KEY_MINIMIZE)) {
            moveTaskToBack(true)
        } else {
            finish()
        }
    }

    private fun requestVpnPermission() {
        // 通知权限（Android 13+）：不申请前台服务通知不显示
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1003
                )
            }
        } catch (t: Throwable) {
            // 忽略，通知不显示不阻塞界面
        }
        // eBPF/TProxy 不建 VPN，不弹 VPN 授权
        if (TakeoverModeStore.getMode(this) != TakeoverModeStore.MODE_TUN) return
        try {
            val intent = VpnService.prepare(this)
            if (intent != null) {
                @Suppress("DEPRECATION")
                startActivityForResult(intent, VPN_REQUEST)
            }
        } catch (t: Throwable) {
            // 权限弹窗失败不阻塞界面，启动内核时后端会再报错提示。
        }
    }

    companion object {
        private const val VPN_REQUEST = 2001
    }
}

/**
 * 切 tab/子页不丢的页面状态（进程内保留，同 旧版界面 state）：
 * 代理页展开/筛选/延迟、连接展开/全部/自动、日志筛选/暂停。
 * 流量表单含凭据，不在此保留。
 */
object NativePageState {
    var proxyExpanded: Set<String> = emptySet()
    var proxyFilterIdx: Int = -1
    var proxyDelays: Map<String, Int> = emptyMap()
    // 代理组/筛选缓存：进代理页秒开显示，后台刷新替换（同 旧版界面）。
    // 时间戳+写操作代次判新鲜：组 5 秒、筛选 60 秒内且无写操作
    // 不再重复拉（预热与进页 load 以前同数据各拉一遍）。
    var proxyGroupsCache: List<ProxyGroup>? = null
    var proxyGroupsAt: Long = 0L
    var proxyGroupsGen: Long = -1L
    var proxyFiltersCache: List<Pair<String, String>> = emptyList()
    var proxyFiltersAt: Long = 0L
    var proxyFiltersGen: Long = -1L

    fun proxyGroupsFresh(): Boolean =
        !proxyGroupsCache.isNullOrEmpty() && proxyGroupsAt > 0 &&
            System.currentTimeMillis() - proxyGroupsAt < 5_000 &&
            proxyGroupsGen == Api.generation()

    fun proxyFiltersFresh(): Boolean =
        proxyFiltersAt > 0 &&
            System.currentTimeMillis() - proxyFiltersAt < 60_000 &&
            proxyFiltersGen == Api.generation()
    var connExpandedId: String? = null
    var connShowAll: Boolean = false
    var connAuto: Boolean = true
    var logLevelFilter: String = "all"
    var logPaused: Boolean = false
    // 首页出口/延迟手动刷新结果：切 tab 保留上次手动查到的值，不自动重查；
    // 切节点/模式（egressTick 变化）或启停后作废，点刷新圈才重新查。
    var homeEgress: JSONObject? = null
    var homeLatency: JSONObject? = null
    var homeProbeTickSeen: Int = -1
    var homeProbeRunningSeen: Boolean? = null
    // 首页长操作忙碌态放进程级：切 tab 再回来按钮仍禁用，
    // 不会因 remember 重置而重复启停/重复测速（任务在 AppScope 跑）。
    val homePowerBusy = mutableStateOf(false)
    val homeEgressBusy = mutableStateOf(false)
    val homeLatencyBusy = mutableStateOf(false)
    val homeStackBusy = mutableStateOf(false)
    val homeTunStackTypeBusy = mutableStateOf(false)
    // 模式/接管切换序号：只认最后一次点击的结果，旧请求晚回不打回。
    var homeModeSeq: Int = 0
    var homeStackSeq: Int = 0
}

/** 全局共享状态：overview 轮询结果 + 当前节点名。 */
class AppState {
    var overview by mutableStateOf<JSONObject?>(null)
    var nodeName by mutableStateOf("—")
    // 切节点/切模式后递增，首页出口/延迟旧结果作废（手动刷新，不自动查）
    var egressTick by mutableStateOf(0)
    val running: Boolean get() = overview?.optBoolean("running") == true
    // 模式乐观更新：点击立即高亮，不等 overview 轮询回来；失败回滚。
    var modeOverride by mutableStateOf<String?>(null)
    val mode: String
        get() = modeOverride
            ?: overview?.optJSONObject("configs")?.optString("mode", "rule") ?: "rule"
    // 内核名以 overview.core.name 为准（后端 currentCoreInfo），
    // overview 还没拉到时先显示「内核」，不再写死具体内核名
    val coreName: String
        get() = overview?.optJSONObject("core")?.optString("name", "")
            ?.ifBlank { "内核" } ?: "内核"
    val version: String get() = overview?.optString("version", "") ?: ""

}

enum class Tab(val label: String, val icon: LineIconKind) {
    HOME("首页", LineIconKind.HOME),
    PROXIES("代理", LineIconKind.PROXY),
    PROFILES("订阅", LineIconKind.CONFIG),
    SETTINGS("设置", LineIconKind.GEAR),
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

/**
 * 前后台感知（省电）：退后台/息屏时 Activity 走 ON_STOP，全部页面轮询
 * 据此暂停，不在后台打内核控制接口；回前台 ON_START 恢复，
 * LaunchedEffect 重启立即拉一次。组合在后台不销毁，必须靠这个守卫。
 */
@Composable
internal fun rememberAppForeground(): Boolean {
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
    return foreground
}

@Composable
fun AppShell(openPage: String? = null) {
    val state = remember { AppState() }
    var tab by remember { mutableStateOf(Tab.HOME) }
    // 子页面：traffic/kernel:params|dns|sniffer/theme/about 等整页，null 为主 tab 页
    // host/conns/logs 对齐 旧版 底部抽屉（openModal），走 sheetPage 覆盖在当前页上
    var subPage by remember {
        mutableStateOf(openPage?.takeIf { it !in setOf("host", "conns", "logs") })
    }
    var sheetPage by remember {
        mutableStateOf(openPage?.takeIf { it in setOf("host", "conns", "logs") })
    }
    var resProfile by remember { mutableStateOf("") }
    var resExtend by remember { mutableStateOf(false) }
    // 子页返回键回上一级（资源页内部栈由其 BackHandler 先处理），不再直接退后台；
    // 抽屉打开时返回先关抽屉（ToolSheet 内部 BackHandler 处理）
    BackHandler(enabled = subPage != null && sheetPage == null) { subPage = null }
    // 非首页 tab 滑动返回先回首页，不直接退到手机主页；首页才退出。
    // 子页/抽屉/编辑页内部 BackHandler 注册更晚、优先处理本层。
    BackHandler(enabled = tab != Tab.HOME && subPage == null && sheetPage == null) {
        tab = Tab.HOME
    }
    // 通知点击深链（onNewIntent 投递）：流量页整页打开，抽屉页进抽屉
    val openRequest = OpenPageBus.request
    LaunchedEffect(openRequest) {
        val page = openRequest?.first ?: return@LaunchedEffect
        if (page in setOf("host", "conns", "logs")) {
            subPage = null
            sheetPage = page
        } else {
            sheetPage = null
            subPage = page
        }
        OpenPageBus.request = null
    }
    LaunchedEffect(subPage) {
        // 白名单必须与上方 when 的子页路由同步维护：
        // traffic/resources/cores/files，新子页漏加会被守卫瞬间清空、
        // 表现为快捷入口点了没反应（文件管理首次上线就栽在这）。
        if (subPage != null && subPage !in setOf("traffic", "cores", "resources", "files")) {
            subPage = null
        }
    }
    // 使用声明只弹一次：同意后持久保存，之后冷启动/覆盖安装都不再弹；
    // 清除 App 数据或卸载重装后会重新弹。不同意不保存，下次打开仍会弹。
    val complianceContext = LocalContext.current
    var showCompliance by remember {
        mutableStateOf(
            !AppGeneralStore.get(
                complianceContext,
                AppGeneralStore.KEY_COMPLIANCE_AGREED,
            )
        )
    }
    if (showCompliance) {
        val activity = complianceContext as? ComponentActivity
        ComplianceDialog(
            onAgree = {
                AppGeneralStore.set(
                    complianceContext,
                    AppGeneralStore.KEY_COMPLIANCE_AGREED,
                    true,
                )
                showCompliance = false
            },
            onDisagree = { activity?.finish() },
        )
    }

    val foreground = rememberAppForeground()

    // 2 秒轮询 overview 刷新运行状态/内存/CPU；失败静默。
    LaunchedEffect(foreground) {
        if (!foreground) return@LaunchedEffect
        while (true) {
            try {
                val ov = Api.request("GET", "/api/overview")
                state.overview = ov
                // overview 确认乐观模式后清掉，避免乐观值永久压住
                // 之后的外界模式变化。
                if (state.modeOverride != null &&
                    ov.optJSONObject("configs")?.optString("mode") == state.modeOverride
                ) {
                    state.modeOverride = null
                }
            } catch (e: Exception) {
                // 忽略轮询中的临时错误
            }
            delay(2000)
        }
    }
    // 当前节点名来自代理组（与旧版 currentNodeName 同逻辑），15 秒低频刷新，
    // 仅内核运行且在前台时跑。顺手预热代理页缓存：组列表 + 延迟表 +
    // 筛选 chips 一并填好，用户点进代理页首帧即全，不再等延迟/chips 后到。
    LaunchedEffect(foreground, state.running) {
        if (!foreground || !state.running) return@LaunchedEffect
        suspend fun prewarmGroups() {
            // 裁剪接口（后端 SWR 缓存）：过期回旧值带 stale 标记并后台
            // 刷新，见 stale 约 0.8 秒补拉一次，缓存才真正是新值。
            var data = Api.request("GET", "/api/proxy-groups", timeoutMs = 8_000)
            // stale/incomplete（provider 后台填充未补全）有限次续拉，
            // 预热就把缓存填全，进代理页一次显示全。前台才跑（外层守卫）。
            var attempt = 0
            while ((data.optBoolean("stale") || data.optBoolean("incomplete")) && attempt < 3) {
                delay(listOf(800L, 1_500L, 2_500L)[attempt])
                attempt++
                data = Api.request("GET", "/api/proxy-groups", timeoutMs = 8_000)
            }
            // 解析切 Default 后台线程，不在主线程每 15 秒卡一帧
            val (list, delayMap) = withContext(Dispatchers.Default) {
                parseProxyGroups(data, data.optString("mode", state.mode))
            }
            // 缩水只在 stale/incomplete（provider 未补全）时才挡：
            // 完整新结果成员变少是真变化（换小订阅/切回规则模式
            // GLOBAL 消失），必须接受，否则缓存永远停在旧大列表。
            val curMembers = NativePageState.proxyGroupsCache?.sumOf { it.all.size } ?: 0
            val shrinkSuspect = (data.optBoolean("stale") || data.optBoolean("incomplete")) &&
                list.sumOf { it.all.size } < curMembers
            if (list.isNotEmpty() && !shrinkSuspect) {
                NativePageState.proxyGroupsCache = list
                NativePageState.proxyGroupsAt = System.currentTimeMillis()
                NativePageState.proxyGroupsGen = Api.generation()
                // 延迟随组刷新 history；正在测速的 -1 不被旧值覆盖，
                // 其余以新 history 为准（旧本地值不永久压住新结果）。
                NativePageState.proxyDelays = NativePageState.proxyDelays +
                    delayMap.filterKeys { NativePageState.proxyDelays[it] != -1 }
            }
            state.nodeName = pickNodeName(list) ?: state.overview?.optString("active", "未选择")
                ?: "未选择"
        }
        suspend fun prewarmFilters() {
            // 筛选 chips 60 秒内且无写操作不重复拉 resources 全量
            if (NativePageState.proxyFiltersFresh()) return
            val res = Api.request("GET", "/api/resources")
            NativePageState.proxyFiltersCache = withContext(Dispatchers.Default) {
                parseProxyFilters(res)
            }
            NativePageState.proxyFiltersAt = System.currentTimeMillis()
            NativePageState.proxyFiltersGen = Api.generation()
        }
        while (true) {
            // 组与筛选并行预热，任一失败不拖累另一个
            coroutineScope {
                val groupsJob = async {
                    try {
                        prewarmGroups()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 内核未运行时接口不可用，保持上次显示
                    }
                }
                val filtersJob = async {
                    try {
                        prewarmFilters()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 筛选预热失败保持旧 chips，进页 load 会再拉
                    }
                }
                groupsJob.await()
                filtersJob.await()
            }
            delay(15000)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            // 悬浮胶囊底栏（原版同款）：白底大圆角、左右/底部留边距
            // 四项（首页/代理/订阅/设置）严格等宽：按可用宽均分算死每项宽度，选中项与未选同宽居中；
            // 选中项不填浅蓝底，透明底、只有更亮更粗的白边
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(CardColor)
                    .border(1.dp, BorderColor, RoundedCornerShape(24.dp))
                    .padding(8.dp)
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
                            .clip(RoundedCornerShape(16.dp))
                            // 透明底、只有白线：选中项亮白边，未选无底无边
                            .background(Color.Transparent)
                            .then(
                                if (selected) {
                                    Modifier.border(
                                        width = 1.5.dp,
                                        color = Color.White.copy(
                                            alpha = if (LiveTheme.palette.dark) 0.75f else 0.95f
                                        ),
                                        shape = RoundedCornerShape(16.dp),
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .clickable {
                                tab = t; subPage = null; sheetPage = null
                            }
                            .padding(top = 7.dp, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LineIcon(
                            t.icon,
                            color = if (selected) Teal else TextSub,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            t.label,
                            fontSize = 11.sp,
                            color = if (selected) Teal else TextSub,
                            fontWeight = FontWeight.SemiBold,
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
                    sub == "traffic" -> TrafficPage(back)
                    sub == "cores" -> CoreManagerPage(back)
                    sub == "files" -> FilesManagerPage(back)
                    sub == "resources" -> ResourcesPage(resProfile, resExtend, back)
                    // 未知深链页不写状态（组合期写状态会触发重组循环），
                    // 由下方 LaunchedEffect 清掉回主 tab。
                    else -> Unit
                }
            } else when (tab) {
                Tab.HOME -> HomePage(
                    state = state,
                    // 切 tab/进子页时 when 分支互斥、HomePage 离开组合自动停；
                    // 抽屉（sheetPage）只是覆盖、首页组合还活着，靠 visible 停每秒轮询
                    visible = foreground && sheetPage == null && !showCompliance,
                    onOpenProxies = { tab = Tab.PROXIES },
                    onOpenTool = { label ->
                        when (label) {
                            "流量监控" -> subPage = "traffic"
                            "内核管理" -> subPage = "cores"
                            "文件管理" -> subPage = "files"
                            "覆写混淆" -> sheetPage = "host"
                            "活跃连接" -> sheetPage = "conns"
                            "日志" -> sheetPage = "logs"
                            "编辑配置" -> tab = Tab.PROFILES
                            "导入订阅" -> tab = Tab.PROFILES
                            "流量统计" -> subPage = "traffic"
                            "分流规则" -> tab = Tab.PROFILES
                            "设置" -> tab = Tab.SETTINGS
                            else -> Unit // 未知入口不误开日志抽屉
                        }
                    },
                )
                Tab.PROXIES -> ProxiesPage(state)
                Tab.PROFILES -> ProfilesPage(
                    onOpenResources = { profile, extend ->
                        resProfile = profile
                        resExtend = extend
                        subPage = "resources"
                    },
                )
                Tab.SETTINGS -> SettingsPage(state, onOpenCores = { subPage = "cores" })
            }
        }
    }
    // Host / 活跃连接 / 日志：旧版 同款底部抽屉，覆盖底栏，返回/点遮罩/× 先关抽屉
    when (sheetPage) {
        "host" -> ToolSheet("覆写混淆", onClose = { sheetPage = null }) {
            HostPage(state, onBack = { sheetPage = null }, inSheet = true)
        }
        "conns" -> ToolSheet("活跃连接", heightFraction = 0.84f, onClose = { sheetPage = null }) {
            ConnectionsPage(state, onBack = { sheetPage = null }, inSheet = true)
        }
        "logs" -> ToolSheet("日志", heightFraction = 0.84f, onClose = { sheetPage = null }) {
            LogsPage(state, onBack = { sheetPage = null }, inSheet = true)
        }
    }
    }
}

/** 与旧版一致：优先 Selector 组的 now，其次任意组的 now。 */
fun pickNodeName(groups: List<ProxyGroup>): String? {
    var fallback: String? = null
    for (g in groups) {
        if (g.all.isEmpty() || g.now.isBlank()) continue
        if (g.type == "Selector") return g.now
        if (fallback == null) fallback = g.now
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
    return if (i == 0) String.format(java.util.Locale.US, "%.0f %s", v, units[i])
    else String.format(java.util.Locale.US, "%.2f %s", v, units[i])
}

@Composable
fun WhiteCard(modifier: Modifier = Modifier, contentPadding: androidx.compose.ui.unit.Dp = 18.dp, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = CardColor),
        border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.padding(contentPadding)) { content() }
    }
}


/**
 * 主页三合一卡的一行：左标签（定宽对齐）+ 右三胶囊。
 * 规则模式、接管方式与 TUN 栈共用，三行同高（58dp）、同大小。
 * 胶囊不填底色（选中也不用绿底），透明下只有白线；选中靠更亮更粗的
 * 白边 + 主文字色加粗区分，未选是 GlassBorder 细白边 + 次文字色。
 */
@Composable
private fun HomeSegRow(
    rowHeight: androidx.compose.ui.unit.Dp = 58.dp,
    label: String,
    options: List<Pair<String, String>>,
    selected: String?,
    dark: Boolean,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(rowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain,
            maxLines = 1, modifier = Modifier.width(62.dp),
        )
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, text) in options) {
                val isSelected = value == selected
                Box(
                    Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(50))
                        // 选中填充底色只亮一个，未选透明；避免白边在浅色
                        // 背景下看不清、像两个同时选中
                        .background(
                            if (isSelected) {
                                if (dark) Color.White.copy(alpha = 0.18f)
                                else Color.Black.copy(alpha = 0.10f)
                            } else Color.Transparent
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) {
                                Color.White.copy(alpha = if (dark) 0.75f else 0.95f)
                            } else {
                                BorderColor
                            },
                            shape = RoundedCornerShape(50),
                        )
                        .clickable { onSelect(value) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text, fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        color = if (isSelected) TextMain else TextSub,
                    )
                }
            }
        }
    }
}

/** 刷新圈图标（出口/延迟手动刷新共用）：busy 时变淡且不可点。 */
@Composable
private fun RefreshCircleIcon(
    busy: Boolean,
    color: Color,
    touchSize: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(touchSize).clip(CircleShape)
            .clickable(enabled = !busy) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        val iconColor = if (busy) color.copy(alpha = 0.4f) else color
        androidx.compose.foundation.Canvas(Modifier.size(iconSize)) {
            val sw = 1.6.dp.toPx()
            val r = size.minDimension * 0.36f
            val cx = size.width / 2
            val cy = size.height / 2
            drawArc(
                color = iconColor,
                startAngle = -40f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(cx - r, cy - r),
                size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
            // 箭头：弧线起点（右上）处两短线
            val ax = cx + r * 0.77f
            val ay = cy - r * 0.64f
            drawLine(iconColor, androidx.compose.ui.geometry.Offset(ax, ay), androidx.compose.ui.geometry.Offset(ax - r * 0.55f, ay - r * 0.08f), sw, StrokeCap.Round)
            drawLine(iconColor, androidx.compose.ui.geometry.Offset(ax, ay), androidx.compose.ui.geometry.Offset(ax - r * 0.05f, ay + r * 0.55f), sw, StrokeCap.Round)
        }
    }
}

@Composable
private fun HomePage(
    state: AppState,
    visible: Boolean,
    onOpenProxies: () -> Unit,
    onOpenTool: (String) -> Unit,
) {
    val context = LocalContext.current
    var busy by remember { NativePageState.homePowerBusy }
    var tunStack by remember { mutableStateOf<String?>(null) } // 接管方式 tun/ebpf/tproxy，null=未拉到先不亮
    var tunStackType by remember { mutableStateOf<String?>(null) } // TUN 栈 mips/system/mixed，null=未拉到先不亮
    var tunStackTypeBusy by remember { NativePageState.homeTunStackTypeBusy }
    var egress by remember { mutableStateOf(NativePageState.homeEgress) }
    var egressBusy by remember { NativePageState.homeEgressBusy }
    var egressFailed by remember { mutableStateOf(false) }
    // 延迟卡：Baidu/Cloudflare/Google 三站实测（后端 /api/latency），手动刷新
    var latency by remember { mutableStateOf(NativePageState.homeLatency) }
    var latencyBusy by remember { NativePageState.homeLatencyBusy }
    // 实时流量：运行中每秒拉累计量，差值算速率，历史留 40 个点画折线
    var downTotal by remember { mutableStateOf(0.0) }
    var upTotal by remember { mutableStateOf(0.0) }
    var connCount by remember { mutableStateOf(0) }
    var downSpeed by remember { mutableStateOf(0.0) }
    var upSpeed by remember { mutableStateOf(0.0) }
    var speedHist by remember { mutableStateOf<List<Float>>(emptyList()) }
    // QX 风格策略组列表：直接读后台预热缓存（每 15 秒已拉 /api/proxy-groups），
    // 首页每 2 秒刷一次显示，不重复发请求；点击组跳代理页。
    var homeGroups by remember { mutableStateOf(NativePageState.proxyGroupsCache) }
    var homeDelays by remember { mutableStateOf(NativePageState.proxyDelays) }
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        while (true) {
            homeGroups = NativePageState.proxyGroupsCache
            homeDelays = NativePageState.proxyDelays
            delay(2000)
        }
    }
    // 启停才清零（退后台/开抽屉不清历史，回前台折线还在）
    LaunchedEffect(state.running) {
        downSpeed = 0.0; upSpeed = 0.0; speedHist = emptyList()
        if (!state.running) {
            downTotal = 0.0; upTotal = 0.0; connCount = 0
        }
    }
    // 只在前台且首页可见（无抽屉覆盖）时每秒拉；退后台/息屏/开抽屉即停，
    // 回前台重启 effect 立即拉一次。prev 随 effect 重建，不会拿后台
    // 期间的累计差算出假速率尖峰。
    LaunchedEffect(state.running, visible) {
        if (!state.running || !visible) {
            downSpeed = 0.0; upSpeed = 0.0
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
        val seqAtStart = NativePageState.homeStackSeq
        try {
            // 初始高亮跟后端实际接管方式走，并同步本地镜像给 VpnService；
            // 加载期间用户已手动切换则不覆盖新选择。
            val tunData = Api.request("GET", "/api/tun-stack")
            if (seqAtStart != NativePageState.homeStackSeq) return@LaunchedEffect
            val stack = tunData.optString("stack", "tun")
            tunStack = if (stack == "ebpf" || stack == "tproxy") stack else "tun"
            val ts = tunData.optString("tun_stack", "mips")
            tunStackType = when (ts) { "system", "gvisor" -> "system"; "mixed" -> "mixed"; else -> "mips" } // 旧 gvisor 已由 system 替换
            TakeoverModeStore.setMode(context, tunStack)
        } catch (e: Exception) {
            if (seqAtStart == NativePageState.homeStackSeq && tunStack == null) {
                tunStack = TakeoverModeStore.getMode(context) // 拉不到按本地镜像
            }
        }
    }
    // 出口/延迟改手动刷新（省 CPU）：进主页、停留、失败都不自动查，
    // 只点各自的刷新圈才发请求。切节点/模式（egressTick）或启停后
    // 旧结果作废清空，等手动刷新，不再显示旧出口/旧延迟。
    LaunchedEffect(state.egressTick, state.running) {
        val tickSeen = NativePageState.homeProbeTickSeen
        val runningSeen = NativePageState.homeProbeRunningSeen
        if (tickSeen == -1) {
            NativePageState.homeProbeTickSeen = state.egressTick
            NativePageState.homeProbeRunningSeen = state.running
        } else if (tickSeen != state.egressTick || runningSeen != state.running) {
            NativePageState.homeProbeTickSeen = state.egressTick
            NativePageState.homeProbeRunningSeen = state.running
            egress = null
            latency = null
            egressFailed = false
            NativePageState.homeEgress = null
            NativePageState.homeLatency = null
        }
    }

    fun refreshEgress() {
        if (egressBusy) return
        egressBusy = true
        egressFailed = false
        val tickAtStart = state.egressTick
        val runningAtStart = state.running
        AppScope.launch {
            try {
                // 后端 egress 有 5 分钟缓存，手动刷新必须 refresh=1 才不拿旧数据
                val data = Api.request("GET", "/api/egress?refresh=1", timeoutMs = 20_000)
                // 查询期间切了节点/模式/启停：旧出口作废，不回填
                if (tickAtStart != state.egressTick || runningAtStart != state.running) {
                    return@launch
                }
                egress = data
                NativePageState.homeEgress = data
                // 两路都空算失败（停止时国外为空是正常的，国内有值即成功）
                egressFailed = data.optJSONObject("direct") == null &&
                    data.optJSONObject("proxied") == null
            } catch (e: CancellationException) {
                // 取消静默
            } catch (e: Exception) {
                if (tickAtStart == state.egressTick && runningAtStart == state.running) {
                    egress = null
                    NativePageState.homeEgress = null
                    egressFailed = true
                }
            } finally {
                egressBusy = false
            }
        }
    }

    fun refreshLatency() {
        if (latencyBusy) return
        latencyBusy = true
        val tickAtStart = state.egressTick
        val runningAtStart = state.running
        AppScope.launch {
            try {
                // 后端运行中走混合端口按规则分流，没跑直连测；
                // 单站超时回 null 显示「超时」
                val data = Api.request("GET", "/api/latency", timeoutMs = 9_000)
                if (tickAtStart != state.egressTick || runningAtStart != state.running) {
                    return@launch
                }
                latency = data
                NativePageState.homeLatency = data
            } catch (e: CancellationException) {
                // 取消静默
            } catch (e: Exception) {
                if (tickAtStart == state.egressTick && runningAtStart == state.running) {
                    // 整请求失败：三格显示「超时」，不留旧值装作刚测的
                    latency = JSONObject()
                    NativePageState.homeLatency = latency
                }
            } finally {
                latencyBusy = false
            }
        }
    }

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

    fun switchMode(m: String) {
        if (m == state.mode) return
        val prev = state.mode
        val seq = ++NativePageState.homeModeSeq
        state.modeOverride = m // 立即高亮，不等网络
        state.egressTick++
        AppScope.launch {
            try {
                // 后端存档 + 热转发内核 PATCH /configs，dance-rs 支持
                // 运行时切 mode，不再重启内核（重启是切换卡半天的主因）。
                Api.request("PATCH", "/api/mihomo/configs", JSONObject().put("mode", m), 60_000)
                if (seq != NativePageState.homeModeSeq) return@launch
                Toast.makeText(context, "代理模式已切换为 ${modeLabel(m)}", Toast.LENGTH_SHORT).show()
                try {
                    val ov = Api.request("GET", "/api/overview")
                    state.overview = ov
                    // overview 确认新模式才清乐观值，防旧缓存弹回
                    if (ov.optJSONObject("configs")?.optString("mode") == m) {
                        state.modeOverride = null
                    }
                } catch (e: Exception) {
                    // 轮询会补上，乐观值先留着
                }
            } catch (e: Exception) {
                // 只有最后一次点击失败才回滚，旧请求失败不打回新选择
                if (seq == NativePageState.homeModeSeq) {
                    state.modeOverride = prev
                    showErrorToast(context, e)
                }
            }
        }
    }

    fun switchStack(choice: String) {
        // 接管方式三选一：TUN 建 VPN，eBPF/TProxy 不建（需 root）。
        // 切换中（含切 tab 返回）不接受新点击，防并发 PUT 乱序落盘。
        if (choice == tunStack || NativePageState.homeStackBusy.value) return
        val prev = tunStack
        val seq = ++NativePageState.homeStackSeq
        NativePageState.homeStackBusy.value = true
        tunStack = choice // 先高亮，失败回滚
        TakeoverModeStore.setMode(context, choice)
        AppScope.launch {
            try {
                val res = Api.request("PUT", "/api/tun-stack", JSONObject().put("stack", choice), 60_000)
                val stack = res.optString("stack", choice)
                tunStack = if (stack == "ebpf" || stack == "tproxy") stack else "tun"
                TakeoverModeStore.setMode(context, tunStack)
                val label = TakeoverModeStore.label(tunStack)
                val suffix = if (tunStack == "tun") "" else "（需要 root）"
                val rerr = res.optString("restart_error")
                val restartSuffix = if (rerr.isNotEmpty()) "，但重启未生效：$rerr" else if (res.optBoolean("restarted")) "，内核已重启" else ""
                Toast.makeText(context, "接管方式已切换为 $label$suffix$restartSuffix", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                if (seq == NativePageState.homeStackSeq) {
                    tunStack = prev
                    if (prev != null) TakeoverModeStore.setMode(context, prev)
                    showErrorToast(context, e, long = false)
                }
            } finally {
                NativePageState.homeStackBusy.value = false
            }
        }
    }

    fun switchTunStackType(choice: String) {
        // TUN 栈三选一（主页三合一卡第三行）：
        // system TCP 交手机内核终止、UDP 直通；mixed TCP+UDP 都走协议栈；
        // mips TCP 走协议栈、UDP 直通。旧 gvisor 已由 system 替换。
        // 接管方式为 TUN 时生效，切换后后端自动重启内核。
        if (choice == tunStackType || tunStackTypeBusy) return
        val prev = tunStackType
        tunStackType = choice // 先高亮，失败回滚
        tunStackTypeBusy = true
        AppScope.launch {
            try {
                val res = Api.request(
                    "PUT", "/api/tun-stack",
                    JSONObject().put("tun_stack", choice), 60_000,
                )
                tunStackType = res.optString("tun_stack", choice).ifBlank { choice }
                Toast.makeText(
                    context,
                    if (res.optString("restart_error").isNotEmpty()) {
                        "TUN 栈已保存，但重启未生效：" + res.optString("restart_error")
                    } else if (res.optBoolean("restarted")) {
                        "TUN 栈已切换为 $choice，内核已重启"
                    } else {
                        "TUN 栈已切换为 $choice"
                    },
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: Exception) {
                tunStackType = prev
                showErrorToast(context, e, long = false)
            } finally {
                tunStackTypeBusy = false
            }
        }
    }

    fun cycleMode() {
        // 右下角风车：规则 -> 全局 -> 直连 -> 规则 循环切换（复用 switchMode）
        val next = when (state.mode) {
            "global" -> "direct"
            "direct" -> "rule"
            else -> "global"
        }
        switchMode(next)
    }

    val dark = LiveTheme.palette.dark
    val greenMain = Color(0xFF12805C)

    // 运行状态大标题（QX 风格：已连接 / 已停止）
    val statusTitle = if (busy) "处理中…" else if (state.running) "已连接" else "已停止"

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

    val mem = state.overview?.optLong("mem_mib", 0) ?: 0
    val cpu = state.overview?.optDouble("cpu", 0.0) ?: 0.0
    val uptimeSec = state.overview?.optInt("uptime", 0) ?: 0
    val uptimeLabel = when {
        !state.running -> "—"
        uptimeSec >= 3600 -> "${uptimeSec / 3600}小时${(uptimeSec % 3600) / 60}分"
        uptimeSec >= 60 -> "${uptimeSec / 60}分${uptimeSec % 60}秒"
        else -> "${uptimeSec}秒"
    }
    val activeProfile = state.overview?.optString("active", "")?.ifBlank { "—" } ?: "—"
    fun egressLabel(info: JSONObject?): String {
        val label = info?.optString("label", "") ?: ""
        return label.ifBlank {
            when {
                egressBusy -> "正在获取…"
                egressFailed -> "获取失败，点刷新重试"
                else -> "点刷新获取"
            }
        }
    }

    // 策略组色块配色 + 缩写（按组名特征）
    fun groupColor(name: String): Color = when {
        name.contains("香港", true) || name.contains("hk", true) -> Color(0xFF00C2A8)
        name.contains("日本", true) || name.contains("jp", true) -> Color(0xFF5E5CE6)
        name.contains("美国", true) || name.contains("us", true) -> Color(0xFFFF6482)
        name.contains("新加坡", true) || name.contains("sg", true) -> Color(0xFFFF9F0A)
        name.contains("直连", true) || name.contains("direct", true) -> Color(0xFF8E8E93)
        else -> Color(0xFF00897B)
    }
    fun groupTag(name: String): String = when {
        name.contains("香港", true) || name.contains("hk", true) -> "HK"
        name.contains("日本", true) || name.contains("jp", true) -> "JP"
        name.contains("美国", true) || name.contains("us", true) -> "US"
        name.contains("新加坡", true) || name.contains("sg", true) -> "SG"
        name.contains("直连", true) || name.contains("direct", true) -> "➜"
        else -> name.take(2).uppercase()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHome = maxHeight < 780.dp
        val segRowHeight = if (compactHome) 52.dp else 58.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .padding(bottom = 80.dp),
        ) {
            // ===== 顶部：运行状态大标题 + iOS toggle 电源 =====
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        statusTitle, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                        color = TextMain, maxLines = 1,
                    )
                    Text(
                        coreLabel, fontSize = 12.sp, color = TextSub, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .width(58.dp).height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (state.running) Color(0xFF34C759) else Color(0xFF9CA3AF))
                        .clickable(enabled = !busy) { togglePower() }
                        .padding(2.dp),
                ) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .align(if (state.running) Alignment.CenterEnd else Alignment.CenterStart)
                            .clip(CircleShape)
                            .background(Color.White),
                    )
                }
            }

            // ===== 4 彩色渐变卡片（快捷入口）=====
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    Triple("流量监控", LineIconKind.GLOBE, listOf(Color(0xFF00C2A8), Color(0xFF34C759))),
                    Triple("覆写混淆", LineIconKind.BOLT, listOf(Color(0xFFE4B45C), Color(0xFFC8860B))),
                    Triple("文件管理", LineIconKind.FILES, listOf(Color(0xFF1AA6B7), Color(0xFF12836F))),
                    Triple("日志", LineIconKind.RULES, listOf(Color(0xFF7B61F0), Color(0xFF5E5CE6))),
                ).forEach { (label, kind, colors) ->
                    Column(
                        Modifier
                            .weight(1f).height(82.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(androidx.compose.ui.graphics.Brush.linearGradient(colors))
                            .clickable { onOpenTool(label) }
                            .padding(horizontal = 11.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.Start,
                    ) {
                        LineIcon(kind, color = Color.White, modifier = Modifier.size(22.dp))
                        Text(
                            label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            color = Color.White, maxLines = 1,
                        )
                    }
                }
            }

            // ===== GEO 卡：当前节点 + 配置 + 延迟 =====
            Row(
                Modifier
                    .fillMaxWidth().padding(top = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(Color(0xFF00C2A8), Color(0xFF34C759))
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        groupTag(state.nodeName), fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, color = Color.White,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        state.nodeName, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = TextMain, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(
                        if (state.running) activeProfile else "未运行",
                        fontSize = 12.sp, color = TextSub, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                val nd = homeDelays[state.nodeName]
                if (nd != null && nd > 0) {
                    Box(
                        Modifier
                            .size(8.dp).clip(CircleShape)
                            .background(
                                if (nd < 100) Color(0xFF34C759)
                                else if (nd < 180) Color(0xFFFF9500)
                                else Color(0xFFFF3B30)
                            )
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("$nd ms", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = greenMain)
                }
            }

            // ===== 策略组列表 =====
            Text(
                "策略组", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSub,
                modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 7.dp),
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp)),
            ) {
                val groups = homeGroups.orEmpty()
                val shown = groups.take(8)
                if (shown.isEmpty()) {
                    Text(
                        "暂无策略组", fontSize = 13.sp, color = TextSub,
                        modifier = Modifier.padding(18.dp),
                    )
                } else {
                    shown.forEachIndexed { i, g ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenProxies() }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(38.dp).clip(RoundedCornerShape(10.dp))
                                    .background(groupColor(g.name)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    groupTag(g.name), fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold, color = Color.White,
                                )
                            }
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    g.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    color = TextMain, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                                Text(
                                    g.now.ifBlank { "未选择" }, fontSize = 12.sp, color = TextSub,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                            val gd = homeDelays[g.now]
                            if (gd != null && gd > 0) {
                                Box(
                                    Modifier
                                        .size(8.dp).clip(CircleShape)
                                        .background(
                                            if (gd < 100) Color(0xFF34C759)
                                            else if (gd < 180) Color(0xFFFF9500)
                                            else Color(0xFFFF3B30)
                                        )
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("$gd ms", fontSize = 12.sp, color = TextSub)
                            }
                        }
                        if (i < shown.size - 1) {
                            Box(
                                Modifier
                                    .fillMaxWidth().padding(horizontal = 14.dp)
                                    .height(1.dp).background(BorderColor)
                            )
                        }
                    }
                }
            }

            // ===== 实时流量卡（折线改固定高度）=====
            Column(
                Modifier
                    .fillMaxWidth().padding(top = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("实时流量", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .border(
                                width = 1.5.dp,
                                color = Color.White.copy(alpha = if (dark) 0.75f else 0.95f),
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { onOpenTool("活跃连接") }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "连接 $connCount ›", fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, color = TextMain, maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(72.dp)) {
                    val data = if (speedHist.size > 1) speedHist else listOf(0f, 0f)
                    val maxV = maxOf(data.maxOrNull() ?: 0f, 1024f)
                    val stepX = size.width / (data.size - 1)
                    val line = Path()
                    data.forEachIndexed { i, v ->
                        val x = i * stepX
                        val y = size.height - (v / maxV) * size.height * 0.8f -
                            size.height * 0.0625f
                        if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                    }
                    val fill = Path()
                    fill.addPath(line)
                    fill.lineTo(size.width, size.height)
                    fill.lineTo(0f, size.height)
                    fill.close()
                    drawPath(
                        fill,
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(greenMain.copy(alpha = 0.26f), greenMain.copy(alpha = 0f)),
                            startY = 0f,
                            endY = size.height,
                        ),
                    )
                    drawPath(
                        line, color = greenMain,
                        style = Stroke(
                            width = 1.7.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
                    val cells = listOf(
                        Triple("↓ 下载", fmtBytes(downSpeed) + "/s", greenMain),
                        Triple("↑ 上传", fmtBytes(upSpeed) + "/s", Color(0xFF2563EB)),
                        Triple("累计", fmtBytes(downTotal + upTotal), TextMain),
                    )
                    cells.forEachIndexed { i, (label, value, color) ->
                        if (i > 0) {
                            Box(
                                Modifier.padding(horizontal = 10.dp).width(1.dp).height(34.dp)
                                    .background(BorderColor)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 12.sp, color = TextSub, maxLines = 1)
                            Text(
                                value, fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                                color = color, maxLines = 1,
                            )
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp)
                        .background(BorderColor)
                )
                Row(
                    Modifier.fillMaxWidth().height(segRowHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.width(62.dp)) {
                        Text(
                            "延迟", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = TextMain, maxLines = 1,
                        )
                        Row(Modifier.padding(top = 2.dp)) {
                            RefreshCircleIcon(
                                busy = latencyBusy,
                                color = TextSub,
                                touchSize = 24.dp,
                                iconSize = 17.dp,
                                onClick = { refreshLatency() },
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        val sites = listOf("Baidu" to "baidu", "Cloudflare" to "cloudflare", "Google" to "google")
                        sites.forEachIndexed { i, (label, key) ->
                            if (i > 0) {
                                Box(
                                    Modifier.padding(horizontal = 6.dp).width(1.dp).height(36.dp)
                                        .background(BorderColor)
                                )
                            }
                            val data = latency
                            val ms = if (data == null || data.isNull(key)) 0L else data.optLong(key, 0)
                            val (value, color) = when {
                                data == null && latencyBusy -> "测速中" to TextSub
                                data == null -> "—" to TextSub
                                ms <= 0 -> "超时" to Color(0xFFE5484D)
                                ms >= 500 -> "$ms ms" to Color(0xFFE5484D)
                                else -> "$ms ms" to Color(0xFF2563EB)
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(label, fontSize = 11.5.sp, color = TextSub, maxLines = 1)
                                Text(
                                    value, fontSize = 15.5.sp, fontWeight = FontWeight.Bold,
                                    color = color, maxLines = 1,
                                    modifier = Modifier.padding(top = 1.dp),
                                )
                            }
                        }
                    }
                }
            }

            // ===== 三合一卡（接管方式 / TUN 栈，规则模式已由风车替代）=====
            Column(
                Modifier
                    .fillMaxWidth().padding(top = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                HomeSegRow(
                    rowHeight = segRowHeight,
                    label = "接管方式",
                    options = listOf("tun" to "TUN", "ebpf" to "eBPF", "tproxy" to "TProxy"),
                    selected = tunStack,
                    dark = dark,
                    onSelect = { switchStack(it) },
                )
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(BorderColor)
                )
                HomeSegRow(
                    rowHeight = segRowHeight,
                    label = "TUN 栈",
                    options = listOf("mips" to "mips", "system" to "system", "mixed" to "mixed"),
                    selected = tunStackType,
                    dark = dark,
                    onSelect = { switchTunStackType(it) },
                )
            }

            // ===== 状态卡（运行时长 / 内存 / CPU / 国内外出口）=====
            Column(
                Modifier
                    .fillMaxWidth().padding(top = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardColor)
                    .border(1.dp, GlassBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Top) {
                    val cells = listOf(
                        "运行时长" to uptimeLabel,
                        "内存" to if (state.running) "$mem MB" else "—",
                        "CPU" to if (state.running) {
                            String.format(java.util.Locale.US, "%.1f", cpu) + "%"
                        } else "—",
                    )
                    cells.forEachIndexed { i, (label, value) ->
                        if (i > 0) {
                            Box(
                                Modifier.padding(horizontal = 10.dp).width(1.dp).height(34.dp)
                                    .background(BorderColor)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 12.sp, color = TextSub, maxLines = 1)
                            Text(
                                value, fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                                color = TextMain, maxLines = 1,
                            )
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp)
                        .background(BorderColor)
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("国内 ", fontSize = 12.sp, color = TextSub, maxLines = 1)
                            Text(
                                egressLabel(egress?.optJSONObject("direct")),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = greenMain,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            Modifier.padding(top = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("国外 ", fontSize = 12.sp, color = TextSub, maxLines = 1)
                            Text(
                                egressLabel(egress?.optJSONObject("proxied")),
                                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = greenMain,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    RefreshCircleIcon(
                        busy = egressBusy,
                        color = TextSub,
                        touchSize = 32.dp,
                        iconSize = 19.dp,
                        onClick = { refreshEgress() },
                    )
                }
            }
        }

        // ===== 底部工具条（固定，6 入口）=====
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(CardColor)
                .border(1.dp, GlassBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                Triple("编辑配置", LineIconKind.CONFIG, "编辑配置"),
                Triple("导入订阅", LineIconKind.CONFIG, "导入订阅"),
                Triple("流量统计", LineIconKind.GLOBE, "流量统计"),
                Triple("活跃连接", LineIconKind.PROXY, "活跃连接"),
                Triple("分流规则", LineIconKind.RULES, "分流规则"),
                Triple("设置", LineIconKind.GEAR, "设置"),
            ).forEach { (label, kind, target) ->
                Column(
                    Modifier.weight(1f).clickable { onOpenTool(target) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LineIcon(kind, color = TextSub, modifier = Modifier.size(21.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(label, fontSize = 10.sp, color = TextSub, maxLines = 1)
                }
            }
        }

        // ===== 右下角风车（切换模式）=====
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 70.dp)
                .size(58.dp)
                .clip(CircleShape)
                .background(CardColor)
                .border(1.dp, GlassBorder, CircleShape)
                .clickable { cycleMode() },
            contentAlignment = Alignment.Center,
        ) {
            PinwheelIcon(mode = state.mode, iconSize = 40.dp)
        }
    }
}


/** QX 风车：三叶扇形，颜色随运行模式（规则=三色 / 全局=蓝 / 直连=黄）。 */
@Composable
private fun PinwheelIcon(mode: String, iconSize: androidx.compose.ui.unit.Dp) {
    val colors = when (mode) {
        "global" -> listOf(Color(0xFF0A84FF), Color(0xFF64D2FF), Color(0xFF0A84FF))
        "direct" -> listOf(Color(0xFFFFCC00), Color(0xFFFFD60A), Color(0xFFFFCC00))
        else -> listOf(Color(0xFFFF453A), Color(0xFFFFCC00), Color(0xFF30D158))
    }
    androidx.compose.foundation.Canvas(Modifier.size(iconSize)) {
        val r = size.minDimension / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val starts = listOf(-90f, 30f, 150f)
        colors.forEachIndexed { i, c ->
            drawArc(
                color = c,
                startAngle = starts[i],
                sweepAngle = 120f,
                useCenter = true,
                topLeft = Offset(cx - r, cy - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
            )
        }
        drawCircle(Color.White, radius = r * 0.22f, center = Offset(cx, cy))
    }
}
