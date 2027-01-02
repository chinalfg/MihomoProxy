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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
enum class LineIconKind { HOME, PROXY, CONFIG, GEAR, GLOBE, BOLT, RULES, CHIP, FOLDER }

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
            LineIconKind.FOLDER -> path {
                move(3f, 7f); to(9f, 7f); to(11f, 9.5f); to(21f, 9.5f)
                to(21f, 18f); to(3f, 18f); close()
                move(3f, 7f); to(3f, 18f)
            }
            LineIconKind.CHIP -> {
                path {
                    move(9f, 7f); to(15f, 7f); to(17f, 9f); to(17f, 15f)
                    to(15f, 17f); to(9f, 17f); to(7f, 15f); to(7f, 9f); close()
                }
                listOf(10f, 14f).forEach { x -> line(x, 3f, x, 7f); line(x, 17f, x, 21f) }
                listOf(10f, 14f).forEach { y -> line(3f, y, 7f, y); line(17f, y, 21f, y) }
            }
        }
    }
}

/** 底部图标栏 5 个（截图样式）：编辑框铅笔 / ＋ / 流量柱 / 地球 / 三杠列表（设置）。
 *  纯图标无文字，Canvas 自绘，24 网格。 */
enum class BottomIconKind { EDIT, PLUS, BARS, GLOBE, LIST }

@Composable
fun BottomBarIcon(kind: BottomIconKind, modifier: Modifier = Modifier) {
    val ink = TextMain
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.minDimension / 24f
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        val w = 1.9f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, c: Color = ink, width: Float = w) =
            drawLine(c, pt(x1, y1), pt(x2, y2), strokeWidth = width, cap = StrokeCap.Round)
        fun path(c: Color = ink, fill: Boolean = false, block: Path.() -> Unit) {
            val path = Path(); path.block()
            if (fill) drawPath(path, c) else drawPath(path, c, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        fun Path.move(x: Float, y: Float) = moveTo(x * u, y * u)
        fun Path.to(x: Float, y: Float) = lineTo(x * u, y * u)
        when (kind) {
            BottomIconKind.EDIT -> {
                // 方框（右上开口）+ 斜铅笔
                path {
                    move(20f, 13f); to(20f, 19f)
                    quadraticTo(20f * u, 20f * u, 19f * u, 20f * u)
                    to(5f, 20f)
                    quadraticTo(4f * u, 20f * u, 4f * u, 19f * u)
                    to(4f, 5f)
                    quadraticTo(4f * u, 4f * u, 5f * u, 4f * u)
                    to(11f, 4f)
                }
                line(9.5f, 15.5f, 17.8f, 7.2f)
                line(15.6f, 5.8f, 18.6f, 8.8f)
                path(fill = true) { move(8.6f, 17.6f); to(9.2f, 14.8f); to(11.6f, 17.2f); close() }
            }
            BottomIconKind.PLUS -> {
                line(12f, 4.5f, 12f, 19.5f, width = 2.1f * u)
                line(4.5f, 12f, 19.5f, 12f, width = 2.1f * u)
            }
            BottomIconKind.BARS -> {
                // 实心流量柱：矮高高中
                val bars = listOf(4.5f to 10f, 8.7f to 5f, 12.9f to 7f, 17.1f to 11f)
                bars.forEach { (x, top) ->
                    drawRoundRect(
                        ink,
                        topLeft = pt(x, top),
                        size = androidx.compose.ui.geometry.Size(2.6f * u, (20f - top) * u),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.7f * u, 0.7f * u),
                    )
                }
            }
            BottomIconKind.GLOBE -> {
                drawCircle(ink, radius = 8.6f * u, center = pt(12f, 12f),
                    style = Stroke(width = 1.7f * u))
                line(3.4f, 12f, 20.6f, 12f, width = 1.5f * u)
                path {
                    move(12f, 3.4f)
                    cubicTo(15f * u, 6.4f * u, 15f * u, 17.6f * u, 12f * u, 20.6f * u)
                    move(12f, 3.4f)
                    cubicTo(9f * u, 6.4f * u, 9f * u, 17.6f * u, 12f * u, 20.6f * u)
                }
                // 纬线弧
                path {
                    move(4.6f, 8.2f)
                    quadraticTo(12f * u, 10.4f * u, 19.4f * u, 8.2f * u)
                    move(4.6f, 15.8f)
                    quadraticTo(12f * u, 13.6f * u, 19.4f * u, 15.8f * u)
                }
            }
            BottomIconKind.LIST -> {
                // 三杠列表 + 右下小箭头（之前截图样式）
                line(4f, 6.5f, 20f, 6.5f, width = 2f * u)
                line(4f, 12f, 20f, 12f, width = 2f * u)
                line(4f, 17.5f, 14.5f, 17.5f, width = 2f * u)
                path(fill = true) { move(16f, 14.8f); to(16f, 20.2f); to(20.5f, 17.5f); close() }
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
    // 模式切换序号：只认最后一次点击的结果，旧请求晚回不打回。
    var homeModeSeq: Int = 0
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
    // 模式设置抽屉状态上提：底部图标栏菱形与首页彩色圆共用
    var showModeSheet by remember { mutableStateOf(false) }
    // 模式设置抽屉状态上提：底部图标栏菱形与首页彩色圆共用
    // 新 UI 面板：磁贴/底部图标/深链全部在新 UI 内展开，不跳旧子页
    var panel by remember {
        mutableStateOf(
            when (openPage) {
                "traffic", "host", "conns", "logs", "files", "cores", "live" -> openPage
                else -> null
            }
        )
    }
    // 非首页 tab 滑动返回先回首页，不直接退到手机主页；首页才退出。
    // 面板打开时返回先关面板（NewPanelHost 内部 BackHandler 处理）。
    BackHandler(enabled = tab != Tab.HOME && panel == null) {
        tab = Tab.HOME
    }
    // 通知点击深链（onNewIntent 投递）：直接开新 UI 面板
    val openRequest = OpenPageBus.request
    LaunchedEffect(openRequest) {
        val page = openRequest?.first ?: return@LaunchedEffect
        panel = when (page) {
            "traffic", "host", "conns", "logs", "files", "cores" -> page
            else -> panel
        }
        OpenPageBus.request = null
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
            // 底部导航只留上面那排图标栏 5 个（编辑/添加/实时流量/活跃/设置，与磁贴/策略组不重复），
            // 最底原 UI 四页底栏已删；点按在新 UI 内开对应面板，关面板回首页。
            // 截图样式：白底大圆角悬浮条，纯图标无文字
            // 编辑框铅笔 / ＋ / 流量柱 / 地球 / 三杠列表（设置）
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .shadow(8.dp, RoundedCornerShape(40.dp))
                    .clip(RoundedCornerShape(40.dp)).background(CardColor)
                    .padding(horizontal = 12.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val items = listOf(
                    Triple(BottomIconKind.EDIT, "编辑配置") { tab = Tab.HOME; panel = "profiles-form" },
                    Triple(BottomIconKind.PLUS, "添加订阅") { tab = Tab.HOME; panel = "profiles-add" },
                    Triple(BottomIconKind.BARS, "实时流量") { tab = Tab.HOME; panel = "live" },
                    Triple(BottomIconKind.GLOBE, "活跃连接") { tab = Tab.HOME; panel = "conns" },
                    Triple(BottomIconKind.LIST, "设置") { tab = Tab.HOME; panel = "settings" },
                )
                items.forEach { (icon, label, action) ->
                    Box(
                        Modifier.clip(CircleShape).clickable { action() }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        BottomBarIcon(icon, Modifier.size(32.dp))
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
                    showModeSheet = showModeSheet,
                    onShowModeSheetChange = { showModeSheet = it },
                    visible = foreground && panel == null && !showCompliance,
                    onOpenProxies = { panel = "proxies" },
                    onOpenTool = { label ->
                        panel = when (label) {
                            "流量监控" -> "traffic"
                            "文件管理" -> "files"
                            "自定义 Host" -> "host"
                            "活跃连接" -> "conns"
                            "日志" -> "logs"
                            "编辑配置" -> "profiles-form"
                            "添加订阅" -> "profiles-add"
                            "设置" -> "settings"
                            else -> panel
                        }
                    },
                )
                Tab.PROXIES -> NewTabShell("代理", "策略组与节点") {
                    NewProxiesContent(state)
                }
                Tab.PROFILES -> NewTabShell("编辑配置", "配置列表 · 表单 · YAML") {
                    NewProfilesContent(initialAdd = false)
                }
                Tab.SETTINGS -> NewTabShell("设置", "内核与常用功能") {
                    NewSettingsContent(state) { panel = it }
                }
            }
        }
    }
    // 新 UI 面板层：底部上滑弹出，关闭下滑退出回原位，不跳旧页面
    NewPanelHost(
        panel = panel,
        state = state,
        onClose = { panel = null },
        onOpenPanel = { panel = it },
    )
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

@OptIn(ExperimentalFoundationApi::class)

/** 策略组头像：配置 icon 链接加载图片（PNG/JPG/WebP/GIF + SVG），
 *  没写 icon / 加载失败回退原文字头像（DIRECT 灰底箭头、其余青底组名前两字）。
 *  内存缓存按链接存，失败链接本进程不再重试，免得列表重组反复打网络。 */
private val groupIconCache = mutableMapOf<String, androidx.compose.ui.graphics.ImageBitmap>()
private val groupIconFailed = mutableSetOf<String>()

private fun loadGroupIcon(url: String): androidx.compose.ui.graphics.ImageBitmap? {
    if (!url.startsWith("http://") && !url.startsWith("https://")) return null
    var conn: java.net.HttpURLConnection? = null
    return try {
        conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MihomoProxy")
        }
        if (conn.responseCode !in 200..299) return null
        val bytes = conn.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > 1024 * 1024) return null // 图标超过 1MB 不加载
            }
            out.toByteArray()
        }
        val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.UTF_8)
        if (url.substringBefore('?').endsWith(".svg", ignoreCase = true) || head.contains("<svg")) {
            val svg = com.caverock.androidsvg.SVG.getFromString(String(bytes, Charsets.UTF_8))
            val picture = svg.renderToPicture(144, 144)
            val bitmap = android.graphics.Bitmap.createBitmap(
                144, 144, android.graphics.Bitmap.Config.ARGB_8888,
            )
            android.graphics.Canvas(bitmap).drawPicture(picture)
            bitmap.asImageBitmap()
        } else {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 144 && bounds.outHeight / (sample * 2) >= 144) {
                sample *= 2
            }
            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
        }
    } catch (e: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}

@Composable
internal fun GroupAvatar(g: ProxyGroup, sizeDp: Int = 48, iconStyle: String = "default") {
    if (iconStyle == "none") return
    var bitmap by remember(g.icon) { mutableStateOf(groupIconCache[g.icon]) }
    LaunchedEffect(g.icon) {
        val url = g.icon.trim()
        if (url.isEmpty() || bitmap != null || groupIconFailed.contains(url)) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { loadGroupIcon(url) }
        if (loaded != null) {
            if (groupIconCache.size > 64) groupIconCache.clear()
            groupIconCache[url] = loaded
            bitmap = loaded
        } else {
            groupIconFailed.add(url)
        }
    }
    Box(
        Modifier.size(sizeDp.dp).clip(when (iconStyle) { "circle" -> RoundedCornerShape(999.dp); "square" -> RoundedCornerShape(2.dp); else -> RoundedCornerShape(13.dp) })
            .background(
                when {
                    bitmap != null -> Color(0xFFF2F4F3)
                    g.now == "DIRECT" -> Color(0xFF8A8F8D)
                    else -> Color(0xFF0F766E)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
        } else {
            Text(
                if (g.now == "DIRECT") "→" else g.name.take(2),
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun HomePage(
    state: AppState,
    showModeSheet: Boolean,
    onShowModeSheetChange: (Boolean) -> Unit,
    visible: Boolean,
    onOpenProxies: () -> Unit,
    onOpenTool: (String) -> Unit,
) {
    val context = LocalContext.current
    var busy by remember { NativePageState.homePowerBusy }
    // 默认且只用 TUN + mips：其他接管方式/TUN 栈先不显示（风车只留
    // 全局/规则/直连）。旧保存值若是 eBPF/TProxy/system/mixed，首页
    // 加载时自动纠正回 TUN+mips 并同步本地镜像，免得隐藏了还在跑；
    // 后端 PUT 在内核运行时会自动重启生效。
    LaunchedEffect(Unit) {
        try {
            val tunData = Api.request("GET", "/api/tun-stack")
            if (tunData.optString("stack", "tun") != "tun" ||
                tunData.optString("tun_stack", "mips") != "mips"
            ) {
                Api.request(
                    "PUT", "/api/tun-stack",
                    JSONObject().put("stack", "tun").put("tun_stack", "mips"), 60_000,
                )
            }
        } catch (e: Exception) {
            // 拉不到不拦首页，本地镜像按默认 TUN
        }
        TakeoverModeStore.setMode(context, TakeoverModeStore.MODE_TUN)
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

    val dark = LiveTheme.palette.dark
    // 写死黑字只适合浅色：深色跟主题主文字，浅色保持纯黑（用户定的黑色）
    val ink = if (dark) TextMain else Color.Black
    var sheetGroup by remember { mutableStateOf<String?>(null) }
    var lastSheetGroup by remember { mutableStateOf<String?>(null) }
    var switching by remember { mutableStateOf<String?>(null) }
    var testingAll by remember { mutableStateOf(false) }
    // 策略组竖三点菜单：原版代理页全部选项（风格/排序/布局/尺寸/图标/隐藏超时），复用旧偏好
    var viewStyle by remember { mutableStateOf(ThemeStore.proxyView("style", "card")) }
    var sortMode by remember { mutableStateOf(ThemeStore.proxySort()) }
    var nodeCols by remember {
        mutableStateOf(ThemeStore.proxyView("layout", "1").toIntOrNull()?.coerceIn(1, 3) ?: 1)
    }
    var viewSize by remember { mutableStateOf(ThemeStore.proxyView("size", "md")) }
    var viewIcon by remember { mutableStateOf(ThemeStore.proxyView("icon", "default")) }
    var hideTimeout by remember { mutableStateOf(ThemeStore.proxyHideTimeout()) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf<String?>(null) }
    var testingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var delayTick by remember { mutableStateOf(0) }
    // overview 每2秒轮询触发重组，这里直读预热缓存，组/选中随之刷新
    val groups = NativePageState.proxyGroupsCache ?: emptyList()
    val delays = remember(delayTick) { NativePageState.proxyDelays }
    val coreLabel = state.coreName + if (state.version.isNotBlank()) " " + state.version.substringAfterLast(' ') else ""

    fun selectNode(group: ProxyGroup, node: String) {
        if (node == group.now || switching != null) return
        switching = node
        AppScope.launch {
            try {
                Api.request("PUT", "/api/mihomo/proxies/" + Api.enc(group.name), JSONObject().put("name", node))
                state.egressTick++; state.nodeName = node
                NativePageState.proxyGroupsCache = groups.map {
                    if (it.name == group.name) it.copy(now = node) else it
                }
                Toast.makeText(context, "已切换到 $node", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { switching = null }
        }
    }

    fun testAll() {
        if (testingAll) return
        if (groups.isEmpty()) {
            Toast.makeText(context, "没有可测试的节点", Toast.LENGTH_SHORT).show()
            return
        }
        testingAll = true
        AppScope.launch {
            try {
                var n = 0
                for (g in groups) { n += speedTestGroup(g, groups); delayTick++ }
                if (n == 0) Toast.makeText(context, "没有可测试的节点", Toast.LENGTH_SHORT).show()
                else Toast.makeText(context, "测速完成", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { showErrorToast(context, e) }
            finally { testingAll = false; delayTick++ }
        }
    }

    // 开启时标题显示国外节点（截图样式：国家大字 + ★运营商小字）：
    // 先显当前国外节点名，出口查询回来换国家英文名/运营商；切节点/模式重查。
    var egressInfo by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(state.running, state.egressTick, state.mode) {
        if (!state.running || state.mode == "direct") { egressInfo = null; return@LaunchedEffect }
        try {
            val res = Api.request("GET", "/api/egress?refresh=1", timeoutMs = 15_000)
            egressInfo = res.optJSONObject("proxied")
        } catch (_: Exception) { /* 查不到保留节点名显示 */ }
    }
    val foreignNode = (groups.firstOrNull { it.name.contains("国外") }
        ?: groups.firstOrNull { it.all.size > 1 })?.now.orEmpty()
    val egressCountry = egressInfo?.optString("country_en", "").orEmpty()
        .ifBlank { egressInfo?.optString("country", "").orEmpty() }
    val egressOrg = egressInfo?.optString("org", "").orEmpty()
        .ifBlank { egressInfo?.optString("isp", "").orEmpty() }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp).padding(bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            busy -> "处理中…"
                            !state.running -> "已停止"
                            state.mode == "direct" -> "已连接"
                            egressCountry.isNotBlank() -> egressCountry
                            foreignNode.isNotBlank() -> foreignNode
                            else -> "已连接"
                        },
                        fontSize = 34.sp, fontWeight = FontWeight.Bold, color = TextMain, maxLines = 1,
                    )
                    Text(
                        if (state.running && state.mode != "direct" && egressOrg.isNotBlank())
                            "★ " + egressOrg.uppercase()
                        else coreLabel,
                        fontSize = 13.sp, color = TextSub, maxLines = 1,
                    )
                }
                // 开关：绿开灰关，点按启停内核
                Box(
                    Modifier.width(64.dp).height(36.dp).clip(RoundedCornerShape(50))
                        .background(if (state.running) Color(0xFF22C55E) else Color(0xFFCBD5D1))
                        .clickable(enabled = !busy) { togglePower() }
                        .padding(3.dp),
                    contentAlignment = if (state.running) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White))
                }
            }
            // 4 彩色磁贴：青/紫/粉/橙渐变，左上带白、右下饱和
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple("流量监控", LineIconKind.GLOBE, listOf(Color(0xFF67E8D9), Color(0xFF14B8A6), Color(0xFF0F766E))),
                    Triple("覆写混淆", LineIconKind.BOLT, listOf(Color(0xFFA78BFA), Color(0xFF7C3AED), Color(0xFF5B21B6))),
                    Triple("文件管理", LineIconKind.FOLDER, listOf(Color(0xFFF9A8D4), Color(0xFFEC4899), Color(0xFFBE185D))),
                    Triple("日志", LineIconKind.RULES, listOf(Color(0xFFFDBA74), Color(0xFFF97316), Color(0xFFC2410C))),
                ).forEach { (label, kind, colors) ->
                    Column(
                        Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(colors))
                            .clickable {
                                onOpenTool(if (label == "覆写混淆") "自定义 Host" else label)
                            }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LineIcon(kind, color = Color.White, modifier = Modifier.size(24.dp))
                        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "策略组", fontSize = 14.sp, color = ink,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                )
                // 测速：纯文字，无图标无底色
                Text(
                    if (testingAll) "测速中…" else "测速",
                    fontSize = 12.sp, color = ink, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !testingAll) { testAll() }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
                Spacer(Modifier.width(8.dp))
                // 竖着三个点（测速后面）：原版代理页选项菜单（风格/排序/布局/尺寸/图标样式/隐藏超时代理）
                Box {
                    Text(
                        "⋮",
                        fontSize = 20.sp, color = ink, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable { menuPage = null; menuOpen = true }
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false; menuPage = null },
                    ) {
                        val pages = listOf(
                            Triple("style", "≡  风格", listOf("card" to "卡片", "list" to "列表", "simple" to "简洁")),
                            Triple("sort", "↕  排序", listOf(
                                "default" to "默认", "lat-asc" to "延迟从低到高",
                                "lat-desc" to "延迟从高到低", "name" to "按名称",
                            )),
                            Triple("layout", "▦  布局", listOf("1" to "单列", "2" to "双列", "3" to "三列")),
                            Triple("size", "Tt  尺寸", listOf("sm" to "小", "md" to "中", "lg" to "大")),
                            Triple("icon", "◧  图标样式", listOf(
                                "default" to "圆角", "circle" to "圆形",
                                "square" to "方形", "none" to "无图标",
                            )),
                        )
                        fun current(key: String): String = when (key) {
                            "style" -> viewStyle; "sort" -> sortMode
                            "layout" -> nodeCols.toString(); "size" -> viewSize; else -> viewIcon
                        }
                        fun apply(key: String, value: String) {
                            when (key) {
                                "style" -> { viewStyle = value; ThemeStore.setProxyView("style", value) }
                                "sort" -> { sortMode = value; ThemeStore.setProxySort(value) }
                                "layout" -> { nodeCols = value.toInt(); ThemeStore.setProxyView("layout", value) }
                                "size" -> { viewSize = value; ThemeStore.setProxyView("size", value) }
                                "icon" -> { viewIcon = value; ThemeStore.setProxyView("icon", value) }
                            }
                        }
                        val page = pages.firstOrNull { it.first == menuPage }
                        if (page == null) {
                            pages.forEach { (key, label, _) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = ink) },
                                    trailingIcon = { Text("›", color = ink) },
                                    onClick = { menuPage = key },
                                )
                            }
                            HorizontalDivider(color = BorderColor)
                            DropdownMenuItem(
                                text = { Text("⊘  隐藏超时代理", color = ink) },
                                trailingIcon = {
                                    if (hideTimeout) Icon(
                                        Icons.Filled.Check, contentDescription = "已开启",
                                        tint = ink, modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    hideTimeout = !hideTimeout
                                    ThemeStore.setProxyHideTimeout(hideTimeout)
                                },
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("‹  返回", color = ink) },
                                onClick = { menuPage = null },
                            )
                            HorizontalDivider(color = BorderColor)
                            page.third.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label, color = ink) },
                                    trailingIcon = {
                                        if (current(page.first) == value) Icon(
                                            Icons.Filled.Check, contentDescription = "当前",
                                            tint = ink, modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    onClick = {
                                        apply(page.first, value)
                                        menuOpen = false; menuPage = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
            // 策略组不套外白框：行直接落在页面底色上
            Column(Modifier.fillMaxWidth()) {
                if (groups.isEmpty()) {
                    Text(
                        if (state.running) "节点加载中…" else "内核未运行，启动后显示策略组",
                        color = TextSub, fontSize = 14.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
                groups.forEachIndexed { idx, g ->
                    if (idx > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            lastSheetGroup = g.name; sheetGroup = g.name
                        }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 策略组前面图标始终显示（菜单无图标只管展开节点），
                        // 免得旧偏好 none 把组图标也藏了
                        GroupAvatar(g, iconStyle = if (viewIcon == "none") "default" else viewIcon)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = TextMain, maxLines = 1)
                            Text(g.now.ifBlank { "未选择" }, fontSize = 13.sp, color = TextSub, maxLines = 1)
                        }
                        delays[g.now]?.takeIf { it > 0 }?.let { d ->
                            Text(
                                "● $d ms", fontSize = 13.sp,
                                color = if (d >= 500) Color(0xFFE5484D) else Color(0xFF12805C),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("›", color = TextSub, fontSize = 18.sp)
                    }
                }
            }
        }
        // 右下风车：点按轮切规则→全局→直连，长按弹出弧形菜单
        // （只留全局/规则/直连）
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp)
                .size(62.dp).shadow(8.dp, CircleShape, clip = false).clip(CircleShape)
                .background(Color.White)
                .combinedClickable(
                    onClick = {
                        switchMode(
                            when (state.mode) {
                                "rule" -> "global"
                                "global" -> "direct"
                                else -> "rule"
                            }
                        )
                    },
                    onLongClick = { onShowModeSheetChange(true) },
                )
                .padding(7.dp),
            contentAlignment = Alignment.Center,
        ) {
            // 三色旋叶风车：规则=绿红黄三叶 全局=全红 直连=全黄
            val modeColors = when (state.mode) {
                "global" -> listOf(Color(0xFFEF4444), Color(0xFFF87171), Color(0xFFDC2626))
                "direct" -> listOf(Color(0xFFFACC15), Color(0xFFFDE047), Color(0xFFEAB308))
                else -> listOf(Color(0xFF22C55E), Color(0xFFEF4444), Color(0xFFFACC15))
            }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val cx = size.width / 2; val cy = size.height / 2
                for (i in 0 until 3) {
                    val a = Math.toRadians((i * 120 - 90).toDouble())
                    val tipX = cx + (r * 0.92f * kotlin.math.cos(a)).toFloat()
                    val tipY = cy + (r * 0.92f * kotlin.math.sin(a)).toFloat()
                    val sideA = a + Math.toRadians(52.0)
                    val sideX = cx + (r * 0.62f * kotlin.math.cos(sideA)).toFloat()
                    val sideY = cy + (r * 0.62f * kotlin.math.sin(sideA)).toFloat()
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy); quadraticBezierTo(sideX, sideY, tipX, tipY)
                        quadraticBezierTo(cx + (r * 0.28f * kotlin.math.cos(a + 0.5)).toFloat(), cy + (r * 0.28f * kotlin.math.sin(a + 0.5)).toFloat(), cx, cy); close()
                    }
                    drawPath(path, modeColors[i])
                }
                drawCircle(Color.White, radius = r * 0.20f)
            }
        }
    }
    BackHandler(enabled = showModeSheet) { onShowModeSheetChange(false) }
    // 长按风车弧形菜单：右下四分之一弧，以风车为圆心只留一圈
    // 直连/规则/全局（西→西北→北，半径 78dp，圆径统一 66dp、
    // 字号统一 14sp）；接管方式/TUN 栈已删（默认 TUN+mips，不显示）。
    // 选中深色圆白字加粗，
    // 未选白圆深字；点选项直接切换，菜单不关，点空白/返回关闭。
    // 点按风车仍轮切模式。
    AnimatedVisibility(
        visible = showModeSheet,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(180)),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().background(if (dark) Color.Black.copy(alpha = 0.45f) else Color(0xFFF4F8F6).copy(alpha = 0.55f))
                    .clickable { onShowModeSheetChange(false) }
            )
            // (半径dp, 角度° 0=西 45=西北 90=北, 标签, 是否选中, 点击)
            val arcItems: List<Triple<Float, Float, Triple<String, Boolean, () -> Unit>>> = listOf(
                Triple(78f, 0f, Triple("直连", state.mode == "direct") { switchMode("direct") }),
                Triple(78f, 45f, Triple("规则", state.mode == "rule") { switchMode("rule") }),
                Triple(78f, 90f, Triple("全局", state.mode == "global") { switchMode("global") }),
            )
            arcItems.forEach { (radius, pos, item) ->
                val (label, selected, action) = item
                // 圆径统一 66dp，字号统一 14sp
                val itemSize = 66f
                val itemFont = 14
                val rad = Math.toRadians(pos.toDouble())
                val dx = (radius * kotlin.math.cos(rad)).toFloat()
                val dy = (radius * kotlin.math.sin(rad)).toFloat()
                AnimatedVisibility(
                    visible = showModeSheet,
                    // 圆心对齐风车圆心（右下各 49dp）：按各圈圆径补齐偏移，
                    // 使圆心落在风车圆心向西 dx、向北 dy 处
                    modifier = Modifier.align(Alignment.BottomEnd)
                        .offset(x = (-(dx + 49f - itemSize / 2)).dp, y = (-(dy + 49f - itemSize / 2)).dp),
                    enter = scaleIn(tween(260), transformOrigin = TransformOrigin(1f, 1f)) + fadeIn(tween(200)),
                    exit = scaleOut(tween(180), transformOrigin = TransformOrigin(1f, 1f)) + fadeOut(tween(150)),
                ) {
                    Box(
                        Modifier.size(itemSize.dp)
                            .shadow(6.dp, CircleShape, clip = false)
                            .clip(CircleShape)
                            .background(if (selected) Color(0xFF3A4656) else Color.White)
                            .clickable { action() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            fontSize = itemFont.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else Color(0xFF2B3431),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    // 策略组底部弹窗选节点（截图样式）：点组从底部上滑圆角弹窗（底色跟主题：浅色白、深色深卡色，免得深色浅字落在白底上），
    // 标题组名+右上×，节点单列行（当前青字加粗+✓，右侧延迟色点+ms），
    // 点节点切换并关弹窗，点遮罩/×/返回关闭；排序/隐藏超时/布局仍生效
    // （布局双/三列时弹窗内分列 NodeCell）。
    BackHandler(enabled = sheetGroup != null) { sheetGroup = null }
    AnimatedVisibility(
        visible = sheetGroup != null,
        enter = fadeIn(tween(200)), exit = fadeOut(tween(180)),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .clickable { sheetGroup = null })
    }
    AnimatedVisibility(
        visible = sheetGroup != null,
        enter = slideInVertically(tween(300)) { it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(150)),
    ) {
        Box(Modifier.fillMaxSize()) {
            val g = groups.firstOrNull { it.name == lastSheetGroup }
            if (g != null) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .heightIn(max = 620.dp)
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(if (dark) LiveTheme.palette.card else Color.White)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(g.name, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            color = ink, modifier = Modifier.weight(1f), maxLines = 1)
                        Box(
                            Modifier.size(38.dp).clip(CircleShape)
                                .background(TileColor)
                                .clickable { sheetGroup = null },
                            contentAlignment = Alignment.Center,
                        ) { Text("×", fontSize = 20.sp, color = ink) }
                    }
                    Spacer(Modifier.height(8.dp))
                    val shownNodes = sortNodes(
                        if (hideTimeout) g.all.filter { it == g.now || delays[it] != 0 } else g.all,
                        sortMode, delays,
                    )
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (shownNodes.isEmpty()) {
                            Text("没有匹配的节点", color = TextSub, fontSize = 14.sp,
                                modifier = Modifier.padding(vertical = 16.dp))
                        }
                        if (nodeCols <= 1) {
                            shownNodes.take(60).forEach { node ->
                                val isNow = node == g.now
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clickable { selectNode(g, node); sheetGroup = null }
                                        .padding(vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        node, fontSize = 17.sp, maxLines = 1,
                                        fontWeight = if (isNow) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isNow) TealDark else ink,
                                        modifier = Modifier.weight(1f),
                                    )
                                    delays[node]?.takeIf { it > 0 }?.let { d ->
                                        Text("●", fontSize = 10.sp, color = when {
                                            d < 100 -> Color(0xFF22C55E)
                                            d < 200 -> Color(0xFFF59E0B)
                                            else -> Color(0xFFE5484D)
                                        })
                                        Spacer(Modifier.width(6.dp))
                                        Text("$d" + "ms", fontSize = 14.sp, color = TextSub)
                                    }
                                    if (delays[node] == 0) {
                                        Text("超时", fontSize = 14.sp, color = Color(0xFFE5484D))
                                    }
                                    if (isNow) {
                                        Spacer(Modifier.width(10.dp))
                                        Icon(Icons.Filled.Check, contentDescription = "当前",
                                            tint = TealDark, modifier = Modifier.size(22.dp))
                                    }
                                }
                            }
                        } else {
                            shownNodes.take(60).chunked(nodeCols).forEach { rowNodes ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowNodes.forEach { node ->
                                        Box(Modifier.weight(1f)) {
                                            NodeCell(
                                                node = node, isNow = node == g.now,
                                                delay = delays[node],
                                                testing = node in testingNodes,
                                                style = viewStyle, size = viewSize,
                                                iconStyle = viewIcon,
                                                onClick = { selectNode(g, node); sheetGroup = null },
                                                onTest = {
                                                    if (node !in testingNodes) {
                                                        testingNodes = testingNodes + node
                                                        AppScope.launch {
                                                            try { speedTestNode(node) }
                                                            finally {
                                                                testingNodes = testingNodes - node
                                                                delayTick++
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                    repeat(nodeCols - rowNodes.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        if (shownNodes.size > 60) {
                            Text(
                                "查看全部节点（共 ${shownNodes.size} 个）›",
                                color = TealDark, fontSize = 14.sp,
                                modifier = Modifier.clickable {
                                    sheetGroup = null; onOpenProxies()
                                }.padding(vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
