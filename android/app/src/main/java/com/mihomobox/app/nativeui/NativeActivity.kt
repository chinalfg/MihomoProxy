package com.mihomobox.app.nativeui

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
val PageBg = Color(0xFFF2F4F8)
val TextMain = Color(0xFF1A1D21)
val TextSub = Color(0xFF7A828E)

/**
 * 原生壳启动 Activity。旧 WebView 界面保留在 MainActivity，
 * 设置页里有「旧版界面」入口可跳过去。
 */
class NativeActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            NavigationBar(containerColor = Color.White) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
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

@Composable
fun WhiteCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun HomePage(state: AppState, onOpenProxies: () -> Unit, onOpenLegacy: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var tunStack by remember { mutableStateOf("gvisor") }

    LaunchedEffect(Unit) {
        try {
            tunStack = Api.request("GET", "/api/tun-stack").optString("stack", "gvisor")
        } catch (e: Exception) {
            // 保持默认显示
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Mihomo Proxy", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.width(8.dp))
            val mem = state.overview?.optLong("mem_mib", 0) ?: 0
            val cpu = state.overview?.optDouble("cpu", 0.0) ?: 0.0
            if (state.running) {
                Text("内存 $mem MB · CPU ${cpu.toInt()}%", fontSize = 12.sp, color = TextSub)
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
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
            )
            Text(" · ${state.coreName}", color = TextSub)
            if (state.version.isNotBlank()) Text(" ${state.version}", color = TextSub)
            Text(" · TUN ", color = TextSub)
            Text(tunStack, color = TealDark, fontWeight = FontWeight.SemiBold)
            Text(" ⇅", color = TextSub)
        }

        // 地球占位：渐变圆 + 大电源开关
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(230.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF4FC3F7), Color(0xFF1565C0), Color(0xFF0D2B52))
                        )
                    )
            )
            Box(
                Modifier
                    .padding(top = 190.dp)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(if (state.running) Color(0xFF00BFA5) else Color(0xFFB0B7C3))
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
                    Icon(
                        Icons.Filled.PowerSettingsNew,
                        contentDescription = "启动/停止内核",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))

        // 当前节点卡：点卡片去代理页，点模式胶囊循环切换模式
        WhiteCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("★", color = Color(0xFFE53935), fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    state.nodeName,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMain,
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
        }

        Text("快捷入口", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 第一版：流量监控/自定义 Host/活跃连接/日志先跳旧版界面对应功能
            listOf("流量监控", "自定义 Host", "活跃连接", "日志").forEach { label ->
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenLegacy() },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        Modifier.padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFE0F2F1)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label.take(1), color = TealDark, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(label, fontSize = 12.sp, color = TextMain)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
