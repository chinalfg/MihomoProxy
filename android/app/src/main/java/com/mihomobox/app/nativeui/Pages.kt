package com.mihomobox.app.nativeui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- 代理页

private data class ProxyGroup(val name: String, val type: String, val now: String, val all: List<String>)

private val GROUP_TYPES = setOf("Selector", "URLTest", "Fallback", "LoadBalance", "Smart", "Relay")

/** 延迟标签：>0 显示毫秒，-1 测速中，0 超时，未测不显示。 */
@Composable
private fun DelayLabel(delay: Int?) {
    when {
        delay == null -> Unit
        delay > 0 -> Text("${delay}ms", fontSize = 12.sp, color = TealDark, maxLines = 1)
        delay == -1 -> Text("测试中", fontSize = 12.sp, color = TextSub, maxLines = 1)
        else -> Text("超时", fontSize = 12.sp, color = Color(0xFFC62828), maxLines = 1)
    }
}

/** 组头延迟胶囊（旧版 bb-delay：>0 毫秒，-1 测试中，0 超时，未测 —）。 */
@Composable
private fun DelayPill(delay: Int?) {
    val (text, color) = when {
        delay == null -> "—" to TextSub
        delay > 0 -> "$delay ms" to TealDark
        delay == -1 -> "测试中" to TextSub
        else -> "超时" to Color(0xFFC62828)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(SoftColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 11.sp, color = color, maxLines = 1)
    }
}

/** 节点延迟点阵（旧版 mk-dot：<500 绿，>=500 黄，未测/超时灰，当前节点描边放大）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DelayDots(all: List<String>, now: String, delays: Map<String, Int>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        all.forEach { node ->
            val lat = delays[node]
            val color = when {
                lat != null && lat > 0 && lat < 500 -> Color(0xFF35D07F)
                lat != null && lat > 0 -> Color(0xFFF2B544)
                else -> BorderColor
            }
            Box(
                Modifier
                    .size(if (node == now) 8.dp else 6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}

/** 旧版 sortProxyRows：延迟升/降（未测/超时排后）、名称、默认。 */
private fun sortNodes(nodes: List<String>, sort: String, delays: Map<String, Int>): List<String> {
    fun rank(n: String): Int {
        val lat = delays[n]
        return when {
            lat != null && lat > 0 -> lat
            lat == 0 -> 2_000_000
            lat == -1 -> 1_999_999
            else -> 1_999_998
        }
    }
    return when (sort) {
        "lat-asc" -> nodes.sortedBy { rank(it) }
        "lat-desc" -> nodes.sortedWith { a, b ->
            val ha = (delays[a] ?: 0) > 0
            val hb = (delays[b] ?: 0) > 0
            when {
                ha && hb -> (delays[b] ?: 0) - (delays[a] ?: 0)
                ha != hb -> if (ha) -1 else 1
                else -> 0
            }
        }
        "name" -> nodes.sortedWith(
            compareBy(java.text.Collator.getInstance(java.util.Locale.CHINA)) { it }
        )
        else -> nodes
    }
}


/** 节点/组图标：首字头像，样式 default 圆角 / circle 圆形 / square 方形 / none 无。 */
@Composable
private fun NodeIcon(name: String, iconStyle: String, sizeDp: Int, selected: Boolean) {
    if (iconStyle == "none") return
    val shape = when (iconStyle) {
        "circle" -> RoundedCornerShape(999.dp)
        "square" -> RoundedCornerShape(2.dp)
        else -> RoundedCornerShape((sizeDp / 3).dp)
    }
    Box(
        Modifier.size(sizeDp.dp).clip(shape)
            .background(if (selected) Teal else SoftColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "?",
            fontSize = (sizeDp * 0.45f).sp, fontWeight = FontWeight.Bold,
            color = if (selected) Color.White else TealDark, maxLines = 1,
        )
    }
}

/** 单个节点格：风格 card 卡片 / list 列表 / simple 简洁；尺寸 sm/md/lg。 */
@Composable
private fun NodeCell(
    node: String, isNow: Boolean, delay: Int?, testing: Boolean,
    style: String, size: String, iconStyle: String,
    onClick: () -> Unit, onTest: () -> Unit,
) {
    val fontSp = when (size) { "sm" -> 12f; "lg" -> 16f; else -> 14f }
    val iconDp = when (size) { "sm" -> 24; "lg" -> 40; else -> 32 }
    val padV = when (size) { "sm" -> 5; "lg" -> 12; else -> 8 }
    val bg = when {
        isNow -> SoftColor
        style == "card" -> CardColor
        else -> Color.Transparent
    }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(if (style == "card") 12.dp else 8.dp))
            .background(bg)
            .then(
                if (style == "card") Modifier.border(1.dp, GlassBorder, RoundedCornerShape(12.dp))
                else Modifier
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = padV.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NodeIcon(node, iconStyle, iconDp, isNow)
            if (iconStyle != "none") Spacer(Modifier.width(8.dp))
            Text(
                node, color = TextMain, fontSize = fontSp.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (isNow) {
                Icon(
                    Icons.Filled.Check, contentDescription = "当前",
                    tint = Teal, modifier = Modifier.size(16.dp),
                )
            }
        }
        if (style != "simple") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp),
            ) {
                DelayLabel(delay)
                Spacer(Modifier.weight(1f))
                if (node !in setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE")) {
                    Text(
                        if (testing || delay == -1) "测速中" else "⚡测速",
                        fontSize = 12.sp, color = TealDark,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !testing && delay != -1) { onTest() }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        } else {
            DelayLabel(delay)
        }
        if (style == "list") {
            Spacer(Modifier.height(4.dp))
            HorizontalDivider(color = BorderColor)
        }
    }
}

@Composable
fun ProxiesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<ProxyGroup>?>(null) }
    // 延迟：>0 毫秒，-1 测速中，0 超时/失败（与旧版 latency 约定一致）
    var delays by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var testingGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var testingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 筛选 chips（旧版 proxyRes.filters + state.proxyFilter，-1=全部）
    var filters by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var filterIdx by remember { mutableStateOf(-1) }
    // 排序（旧版 proxyView.sort，存 SharedPreferences）
    var sortMode by remember { mutableStateOf(ThemeStore.proxySort()) }
    // 右上角菜单视图设置（持久化）
    var viewStyle by remember { mutableStateOf(ThemeStore.proxyView("style", "card")) }
    var viewLayout by remember { mutableStateOf(ThemeStore.proxyView("layout", "1")) }
    var viewSize by remember { mutableStateOf(ThemeStore.proxyView("size", "md")) }
    var viewIcon by remember { mutableStateOf(ThemeStore.proxyView("icon", "default")) }
    var hideTimeout by remember { mutableStateOf(ThemeStore.proxyHideTimeout()) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf<String?>(null) }
    // 测速完成后按延迟排序重排一次的触发计数
    var sortTick by remember { mutableStateOf(0) }

    suspend fun load() {
        try {
            // GLOBAL 只在全局模式显示（全局流量走它的选中项），其余模式藏起来。
            val mode = try {
                Api.request("GET", "/api/overview").optJSONObject("configs")?.optString("mode", "rule") ?: "rule"
            } catch (e: Exception) { "rule" }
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
                // 空组也显示（provider 后台加载中/未拉到时地区组暂时 0 节点，
                // 跳过会让中国/香港等组整组消失）；hidden 的组才藏。
                if (p.optBoolean("hidden", false)) continue
                val type = p.optString("type")
                if (type !in GROUP_TYPES) continue
                if (name == "GLOBAL" && mode != "global") continue
                list.add(
                    ProxyGroup(
                        name = name,
                        type = type,
                        now = p.optString("now", ""),
                        all = (0 until all.length()).map { all.optString(it) },
                    )
                )
            }
            groups = list.sortedBy { if (it.name == "GLOBAL") 0 else 1 }
            try {
                val res = Api.request("GET", "/api/resources")
                val arr = res.optJSONObject("resources")?.optJSONArray("filters")
                filters = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull {
                    val f = arr.optJSONObject(it) ?: return@mapNotNull null
                    f.optString("label") to f.optString("regex")
                }
            } catch (e: Exception) {
                // 筛选拿不到就不显示 chips，不影响代理列表
            }
            // 保留本次测速结果（含超时 0），history 只补没有测过的值
            delays = delayMap + delays
            error = null
        } catch (e: Exception) {
            error = friendlyError(e)
            if (groups == null) groups = emptyList()
        }
    }

    // 与旧版 testGroup 一致：逐节点 GET delay，timeout 读设置页延迟超时（默认 5000ms），
    // 测速地址 https://www.gstatic.com/generate_204，4 并发，跳过内置策略。
    suspend fun testNode(node: String): Int {
        delays = delays + (node to -1)
        val timeoutMs = ThemeStore.delayTimeoutMs()
        val delay = try {
            val out = Api.request(
                "GET",
                "/api/mihomo/proxies/" + Api.enc(node) +
                    "/delay?timeout=" + timeoutMs + "&url=" +
                    Api.enc("https://www.gstatic.com/generate_204"),
                timeoutMs = timeoutMs + 3_000,
            )
            out.optInt("delay", 0)
        } catch (e: Exception) {
            0
        }
        delays = delays + (node to delay)
        return delay
    }

    fun testGroup(g: ProxyGroup) {
        if (g.name in testingGroups) return
        val skip = setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE")
        val nodes = g.all.filter { it !in skip }
        if (nodes.isEmpty()) {
            Toast.makeText(context, "没有可测试的节点", Toast.LENGTH_SHORT).show()
            return
        }
        testingGroups = testingGroups + g.name
        expanded = expanded + g.name
        scope.launch {
            try {
                val semaphore = Semaphore(4)
                coroutineScope {
                    nodes.map { node ->
                        async { semaphore.withPermit { testNode(node) } }
                    }.awaitAll()
                }
                if (sortMode == "lat-asc" || sortMode == "lat-desc") sortTick++
                Toast.makeText(context, "测速完成", Toast.LENGTH_SHORT).show()
            } finally {
                testingGroups = testingGroups - g.name
            }
        }
    }

    fun testSingle(node: String) {
        if (node in testingNodes) return
        testingNodes = testingNodes + node
        scope.launch {
            try {
                val delay = testNode(node)
                if (delay <= 0) {
                    Toast.makeText(context, "「$node」测速超时", Toast.LENGTH_SHORT).show()
                }
            } finally {
                testingNodes = testingNodes - node
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("代理", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { scope.launch { load() } }) { Text("刷新", color = TealDark) }
            Box {
                Text(
                    "⋮", fontSize = 22.sp, color = TextMain,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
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
                        "layout" -> viewLayout; "size" -> viewSize; else -> viewIcon
                    }
                    fun apply(key: String, value: String) {
                        when (key) {
                            "style" -> { viewStyle = value; ThemeStore.setProxyView("style", value) }
                            "sort" -> { sortMode = value; ThemeStore.setProxySort(value); sortTick++ }
                            "layout" -> { viewLayout = value; ThemeStore.setProxyView("layout", value) }
                            "size" -> { viewSize = value; ThemeStore.setProxyView("size", value) }
                            "icon" -> { viewIcon = value; ThemeStore.setProxyView("icon", value) }
                        }
                    }
                    val page = pages.firstOrNull { it.first == menuPage }
                    if (page == null) {
                        pages.forEach { (key, label, _) ->
                            DropdownMenuItem(
                                text = { Text(label, color = TextMain) },
                                trailingIcon = { Text("›", color = TextSub) },
                                onClick = { menuPage = key },
                            )
                        }
                        HorizontalDivider(color = BorderColor)
                        DropdownMenuItem(
                            text = { Text("⊘  隐藏超时代理", color = TextMain) },
                            trailingIcon = {
                                if (hideTimeout) {
                                    Icon(
                                        Icons.Filled.Check, contentDescription = "已开启",
                                        tint = Teal, modifier = Modifier.size(18.dp),
                                    )
                                }
                            },
                            onClick = {
                                hideTimeout = !hideTimeout
                                ThemeStore.setProxyHideTimeout(hideTimeout)
                            },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("‹  返回", color = TextSub) },
                            onClick = { menuPage = null },
                        )
                        HorizontalDivider(color = BorderColor)
                        page.third.forEach { (value, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = TextMain) },
                                trailingIcon = {
                                    if (current(page.first) == value) {
                                        Icon(
                                            Icons.Filled.Check, contentDescription = "当前",
                                            tint = Teal, modifier = Modifier.size(18.dp),
                                        )
                                    }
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
        Spacer(Modifier.height(10.dp))
        // 筛选 chips（旧版 bb-filter-bar：全部 + filters 标签）
        if (filters.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val labels = listOf("全部") + filters.map { it.first }
                labels.forEachIndexed { i, label ->
                    val selected = filterIdx == i - 1
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) Teal else CardColor)
                            .clickable { filterIdx = i - 1 }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            label, fontSize = 13.sp, maxLines = 1,
                            color = if (selected) Color.White else TextMain,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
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
                            NodeIcon(g.name, viewIcon, 40, false)
                            if (viewIcon != "none") Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    g.name, fontWeight = FontWeight.SemiBold, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${g.type.uppercase()} · ${g.all.size} 个节点", fontSize = 12.sp, color = TextSub,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            DelayPill(delays[g.now])
                            Spacer(Modifier.width(4.dp))
                            TextButton(
                                enabled = g.name !in testingGroups,
                                onClick = { testGroup(g) },
                            ) {
                                Text(
                                    if (g.name in testingGroups) "测速中…" else "⚡测速",
                                    fontSize = 13.sp,
                                    color = if (g.name in testingGroups) TextSub else TealDark,
                                )
                            }
                            Text(
                                if (g.name in expanded || filterIdx >= 0) "▾" else "›",
                                color = TextSub,
                            )
                        }
                        if (g.name !in expanded && filterIdx < 0) {
                            // 折叠态：当前节点 + 延迟点阵（旧版 bb-group-current）
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Teal)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    g.now.ifBlank { "未选择" }, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(10.dp))
                                DelayDots(g.all, g.now, delays)
                            }
                        }
                        if (g.name in expanded || filterIdx >= 0) {
                            Spacer(Modifier.height(8.dp))
                            val activeRegex = if (filterIdx >= 0) {
                                try {
                                    Regex(filters.getOrNull(filterIdx)?.second ?: "", RegexOption.IGNORE_CASE)
                                } catch (e: Exception) {
                                    null
                                }
                            } else {
                                null
                            }
                            val visibleNodes = remember(g.name, sortMode, sortTick, filterIdx, g.all, hideTimeout, delays) {
                                val filtered = if (activeRegex != null) {
                                    g.all.filter { activeRegex.containsMatchIn(it) }
                                } else {
                                    g.all
                                }
                                val shown = if (hideTimeout) {
                                    filtered.filter { it == g.now || delays[it] != 0 }
                                } else {
                                    filtered
                                }
                                sortNodes(shown, sortMode, delays)
                            }
                            if (visibleNodes.isEmpty()) {
                                Text("没有匹配的节点", color = TextSub, fontSize = 13.sp)
                            }
                            val cols = viewLayout.toIntOrNull()?.coerceIn(1, 3) ?: 1
                            visibleNodes.chunked(cols).forEach { rowNodes ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowNodes.forEach { node ->
                                        Box(Modifier.weight(1f)) {
                                            NodeCell(
                                                node = node,
                                                isNow = node == g.now,
                                                delay = delays[node],
                                                testing = node in testingNodes,
                                                style = viewStyle,
                                                size = viewSize,
                                                iconStyle = viewIcon,
                                                onClick = {
                                                    scope.launch {
                                                        try {
                                                            Api.request(
                                                                "PUT",
                                                                "/api/mihomo/proxies/" + Api.enc(g.name),
                                                                JSONObject().put("name", node),
                                                            )
                                                            Toast.makeText(
                                                                context, "已切换到 $node",
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                            load()
                                                        } catch (e: Exception) {
                                                            showErrorToast(context, e)
                                                        }
                                                    }
                                                },
                                                onTest = { testSingle(node) },
                                            )
                                        }
                                    }
                                    repeat(cols - rowNodes.size) {
                                        Spacer(Modifier.weight(1f))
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
    // 配额随条目下发（导入时存的 subscription-userinfo / 手动值），
    // 直接显示在该条订阅里，不单独成框；total=0 表示没获取到。
    val quotaUsed: Long = 0L,
    val quotaTotal: Long = 0L,
    val quotaExpire: Long = 0L,
    val quotaFrom: String = "",
)

@Composable
fun ProfilesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<Profile>?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var busyName by remember { mutableStateOf<String?>(null) }
    // 通用流量配额：条目自带（导入即存）直接显示在订阅里；/api/quota
    // 只作当前启用配置的兜底（provider 配额）与刷新/手动设置。
    var quota by remember { mutableStateOf<JSONObject?>(null) }
    var quotaBusy by remember { mutableStateOf(false) }
    var showQuotaManual by remember { mutableStateOf(false) }
    var manualUsed by remember { mutableStateOf("") }
    var manualTotal by remember { mutableStateOf("") }
    var manualExpire by remember { mutableStateOf("") }

    suspend fun loadQuota() {
        try {
            quota = Api.request("GET", "/api/quota")
        } catch (e: Exception) {
            // 配额读不到不打扰订阅列表，卡片显示未获取到
            if (quota == null) quota = JSONObject()
        }
    }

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
                            quotaUsed = p.optLong("quota_used"),
                            quotaTotal = p.optLong("quota_total"),
                            quotaExpire = p.optLong("quota_expire"),
                            quotaFrom = p.optString("quota_from", ""),
                        )
                    )
                }
            }
            profiles = list
        } catch (e: Exception) {
            showErrorToast(context, e)
            if (profiles == null) profiles = emptyList()
        }
        loadQuota()
    }

    val configPicker = rememberConfigFilePicker { scope.launch { load() } }

    /**
     * 逐条导入（链接对话框与剪贴板共用）：http(s) 链接走 url 并按文件名
     * 生成不重名的配置名，其余（节点链接/base64）走 content。
     * 返回 (成功条数, 首个错误)。
     */
    suspend fun importLines(lines: List<String>): Pair<Int, String?> {
        var ok = 0
        var firstErr: String? = null
        val existing = (profiles ?: emptyList()).map { it.name }.toMutableList()
        for (line in lines) {
            try {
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
        return ok to firstErr
    }

    // 从剪贴板导入（照旧版 importProfileFromClipboard）：全是 http(s) 链接
    // 时逐条批量导入；否则整段文本作为 content 一次导入（YAML/base64 不能逐行拆）。
    fun importFromClipboard() {
        if (importing) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip
            ?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            .orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(context, "剪贴板为空", Toast.LENGTH_SHORT).show()
            return
        }
        val lines = text.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        importing = true
        scope.launch {
            try {
                if (lines.isNotEmpty() &&
                    lines.all { it.startsWith("http://") || it.startsWith("https://") }
                ) {
                    val (ok, firstErr) = importLines(lines)
                    Toast.makeText(
                        context,
                        "已从剪贴板导入 $ok 条订阅" +
                            (firstErr?.let { "，失败：$it" } ?: ""),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    Api.request(
                        "POST", "/api/profiles/import",
                        JSONObject().put("content", text), 60_000,
                    )
                    Toast.makeText(context, "已从剪贴板导入", Toast.LENGTH_SHORT).show()
                }
                load()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                importing = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { if (busyName == null) deleting = null },
            title = { Text("删除订阅") },
            text = { Text("确定删除配置「${p.name}」吗？", color = TextSub) },
            confirmButton = {
                TextButton(
                    enabled = busyName == null,
                    onClick = {
                        busyName = p.name
                        scope.launch {
                            try {
                                Api.request("DELETE", "/api/profiles/" + Api.enc(p.name))
                                Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                                deleting = null
                                load()
                            } catch (e: Exception) {
                                showErrorToast(context, e)
                            } finally {
                                busyName = null
                            }
                        }
                    },
                ) {
                    Text(
                        if (busyName == p.name) "删除中…" else "删除",
                        color = Color(0xFFC62828),
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = busyName == null, onClick = { deleting = null }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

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
                            val (ok, firstErr) = importLines(lines)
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

    if (showQuotaManual) {
        AlertDialog(
            onDismissRequest = { if (!quotaBusy) showQuotaManual = false },
            title = { Text("手动设置配额") },
            text = {
                Column {
                    OutlinedTextField(
                        value = manualUsed,
                        onValueChange = { manualUsed = it },
                        label = { Text("已用流量 (GB)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualTotal,
                        onValueChange = { manualTotal = it },
                        label = { Text("总流量 (GB)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manualExpire,
                        onValueChange = { manualExpire = it },
                        label = { Text("到期日期 (yyyy-MM-dd，可空)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (quota?.optString("from") == "manual") {
                        TextButton(
                            enabled = !quotaBusy,
                            onClick = {
                                quotaBusy = true
                                scope.launch {
                                    try {
                                        Api.request(
                                            "POST", "/api/quota/manual",
                                            JSONObject().put("clear", true),
                                        )
                                        showQuotaManual = false
                                        load()
                                    } catch (e: Exception) {
                                        showErrorToast(context, e)
                                    } finally {
                                        quotaBusy = false
                                    }
                                }
                            },
                        ) { Text("清除手动配额", color = Color(0xFFC62828)) }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !quotaBusy,
                    onClick = {
                        val usedGb = manualUsed.trim().toDoubleOrNull() ?: 0.0
                        val totalGb = manualTotal.trim().toDoubleOrNull() ?: 0.0
                        if (totalGb <= 0) {
                            Toast.makeText(context, "总流量必须大于 0", Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        var expireSec = 0L
                        val expireText = manualExpire.trim()
                        if (expireText.isNotEmpty()) {
                            try {
                                val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                fmt.isLenient = false
                                expireSec = (fmt.parse(expireText)?.time ?: 0L) / 1000
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context, "到期日期格式不对（yyyy-MM-dd）", Toast.LENGTH_SHORT,
                                ).show()
                                return@TextButton
                            }
                        }
                        quotaBusy = true
                        scope.launch {
                            try {
                                val gb = 1024.0 * 1024.0 * 1024.0
                                Api.request(
                                    "POST", "/api/quota/manual",
                                    JSONObject()
                                        .put("used", usedGb * gb)
                                        .put("total", totalGb * gb)
                                        .put("expire", expireSec),
                                )
                                showQuotaManual = false
                                load()
                            } catch (e: Exception) {
                                showErrorToast(context, e)
                            } finally {
                                quotaBusy = false
                            }
                        }
                    },
                ) { Text(if (quotaBusy) "保存中…" else "保存", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !quotaBusy, onClick = { showQuotaManual = false }) {
                    Text("取消", color = TextSub)
                }
            },
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { configPicker() }) {
                Text("⬆ 上传配置", color = TealDark, maxLines = 1)
            }
            IconButton(onClick = { showImport = true }) {
                Icon(Icons.Filled.Add, contentDescription = "导入订阅", tint = TealDark)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                enabled = !importing,
                onClick = { importFromClipboard() },
            ) {
                Text(
                    if (importing) "导入中…" else "从剪贴板导入",
                    color = TealDark, maxLines = 1,
                )
            }
            Text(
                "自动识别订阅链接或 YAML 内容",
                fontSize = 12.sp, color = TextSub, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(6.dp))
        when {
            profiles == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            profiles!!.isEmpty() -> WhiteCard {
                Text("还没有订阅，点右上角 + 从链接导入，或从剪贴板导入。", color = TextSub)
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(profiles!!) { p ->
                    WhiteCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.name, fontWeight = FontWeight.SemiBold, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                val sub = listOf(p.updatedAt, p.sourceUrl)
                                    .filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(
                                        sub, fontSize = 12.sp, color = TextSub, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (p.active) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(SoftColor)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("使用中", fontSize = 12.sp, color = TealDark)
                                }
                            }
                        }
                        // 配额直接显示在本条订阅里（导入后即有），不单独成框；
                        // 条目没存到时，启用中的用 /api/quota 兜底（provider）。
                        val qFallback = if (p.active &&
                            quota?.optBoolean("available") == true
                        ) quota else null
                        val qTotal = if (p.quotaTotal > 0) p.quotaTotal
                            else qFallback?.optLong("total") ?: 0L
                        val qUsed = if (p.quotaTotal > 0) p.quotaUsed
                            else qFallback?.optLong("used") ?: 0L
                        val qExpire = if (p.quotaTotal > 0) p.quotaExpire
                            else qFallback?.optLong("expire") ?: 0L
                        Spacer(Modifier.height(10.dp))
                        if (qTotal > 0) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    fmtBytes(qUsed), fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold, color = TextMain,
                                )
                                Text(
                                    " / " + fmtBytes(qTotal),
                                    fontSize = 13.sp, color = TextSub,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    String.format(
                                        Locale.US, "已用 %.1f%%",
                                        qUsed.toDouble() * 100.0 / qTotal.toDouble(),
                                    ),
                                    fontSize = 12.sp, color = TextSub,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(
                                Modifier.fillMaxWidth().height(6.dp)
                                    .clip(RoundedCornerShape(50)).background(SoftColor)
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(
                                            (qUsed.toFloat() / qTotal.toFloat())
                                                .coerceIn(0f, 1f)
                                        )
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Teal)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val qParts = mutableListOf(
                                "剩余 " + fmtBytes((qTotal - qUsed).coerceAtLeast(0L))
                            )
                            if (qExpire > 0) {
                                qParts.add(
                                    "到期 " + SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                        .format(Date(qExpire * 1000))
                                )
                            }
                            if (p.quotaFrom == "manual") qParts.add("手动设置")
                            Text(
                                qParts.joinToString(" · "),
                                fontSize = 12.sp, color = TextSub,
                            )
                        } else if (p.sourceUrl.isNotBlank() || p.active) {
                            Text(
                                if (p.active) "未获取到配额，可刷新或手动设置"
                                else "未获取到配额，更新订阅后显示",
                                fontSize = 12.sp, color = TextSub,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!p.active) {
                                Button(
                                    enabled = busyName == null,
                                    onClick = {
                                        busyName = p.name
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
                                                showErrorToast(context, e)
                                            } finally {
                                                busyName = null
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                ) { Text(if (busyName == p.name) "处理中…" else "启动") }
                            }
                            if (p.sourceUrl.isNotBlank()) {
                                TextButton(
                                    enabled = busyName == null,
                                    onClick = {
                                        busyName = p.name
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
                                                showErrorToast(context, e)
                                            } finally {
                                                busyName = null
                                            }
                                        }
                                    },
                                ) { Text("更新订阅", color = TealDark) }
                            }
                            if (p.active) {
                                TextButton(
                                    enabled = !quotaBusy,
                                    onClick = {
                                        quotaBusy = true
                                        scope.launch {
                                            try {
                                                Api.request(
                                                    "POST", "/api/quota/refresh",
                                                    JSONObject(), 30_000,
                                                )
                                                Toast.makeText(
                                                    context, "配额已刷新",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            } catch (e: Exception) {
                                                showErrorToast(context, e)
                                            } finally {
                                                quotaBusy = false
                                                load()
                                            }
                                        }
                                    },
                                ) {
                                    Text(
                                        if (quotaBusy) "刷新中…" else "刷新配额",
                                        color = TealDark,
                                    )
                                }
                                TextButton(
                                    enabled = !quotaBusy,
                                    onClick = {
                                        val gb = 1024.0 * 1024.0 * 1024.0
                                        manualUsed = if (qTotal > 0)
                                            String.format(Locale.US, "%.2f", qUsed / gb)
                                        else ""
                                        manualTotal = if (qTotal > 0)
                                            String.format(Locale.US, "%.2f", qTotal / gb)
                                        else ""
                                        manualExpire = if (qExpire > 0)
                                            SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                                .format(Date(qExpire * 1000))
                                        else ""
                                        showQuotaManual = true
                                    },
                                ) { Text("手动设置", color = TealDark) }
                            }
                        }
                            if (!p.active) {
                                TextButton(
                                    enabled = busyName == null,
                                    onClick = { deleting = p },
                                ) { Text("删除", color = Color(0xFFC62828)) }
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
fun SettingsPage(state: AppState, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cores by remember { mutableStateOf<List<CoreEntry>?>(null) }
    var currentCore by remember { mutableStateOf("") }
    var importingCore by remember { mutableStateOf(false) }
    var importedCore by remember { mutableStateOf<CoreEntry?>(null) }
    var deletingCore by remember { mutableStateOf<CoreEntry?>(null) }
    var coreDeleteBusy by remember { mutableStateOf(false) }
    // TUN 栈（设置-通用）：mips / gvisor，null=未拉到先不亮
    var tunStackType by remember { mutableStateOf<String?>(null) }
    var tunStackBusy by remember { mutableStateOf(false) }
    var tunStackOpen by remember { mutableStateOf(false) } // TUN 栈折叠，默认收起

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
            showErrorToast(context, e)
            if (cores == null) cores = emptyList()
        }
    }

    LaunchedEffect(Unit) {
        loadCores()
        try {
            val ts = Api.request("GET", "/api/tun-stack").optString("tun_stack", "mips")
            tunStackType = if (ts == "gvisor") "gvisor" else "mips"
        } catch (e: Exception) {
            // 保持未知显示，点选时仍可保存
        }
    }

    val corePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importingCore = true
        // AppScope：切页/组合离开不取消导入；旧版 rememberCoroutineScope
        // 一离开设置页就静默取消，看着像导入没反应。流式上传不全量读内存，
        // 旧版主线程 readBytes 几十 MB 会卡死/OOM。
        AppScope.launch {
            try {
                val name = queryFileName(context, uri) ?: "core"
                val size = queryFileSize(context, uri)
                if (size > 160L * 1024 * 1024) {
                    throw Api.ApiException("文件过大（上限 160 MB）")
                }
                val res = Api.uploadStream(
                    "/api/cores/import?name=" + Api.enc(name),
                    open = { context.contentResolver.openInputStream(uri) },
                    size = size,
                )
                val c = res.optJSONObject("core")
                val entry = CoreEntry(
                    id = c?.optString("id") ?: "",
                    name = c?.optString("name", name) ?: name,
                    version = c?.optString("version", "") ?: "",
                    arch = c?.optString("arch", "") ?: "",
                    size = c?.optLong("size", 0) ?: 0,
                    preset = false,
                )
                loadCores()
                // 导入只进列表、不自动切换，旧版无提示，用户以为没生效；
                // 现在弹确认，点「立即切换」才换内核并重启。
                if (entry.id.isNotBlank() && entry.id != currentCore) {
                    importedCore = entry
                } else {
                    Toast.makeText(context, "内核已导入：${entry.name}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                importingCore = false
            }
        }
    }

    // 删除内核确认（仅非预置内核有入口；后端 DELETE /api/cores/{id}
    // 对预置内核也会拒绝，删当前内核时自动切回预置并重启）
    deletingCore?.let { c ->
        AlertDialog(
            onDismissRequest = { if (!coreDeleteBusy) deletingCore = null },
            title = { Text("删除内核") },
            text = {
                Text(
                    if (c.id == currentCore) {
                        "确定删除当前内核「${c.name}」吗？删除后将切回预置内核并重启。"
                    } else {
                        "确定删除内核「${c.name}」吗？"
                    },
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !coreDeleteBusy,
                    onClick = {
                        coreDeleteBusy = true
                        scope.launch {
                            try {
                                val res = Api.request(
                                    "DELETE", "/api/cores/" + Api.enc(c.id),
                                )
                                Toast.makeText(
                                    context,
                                    if (res.optBoolean("restarting")) {
                                        "已删除内核，正在重启…"
                                    } else {
                                        "已删除内核"
                                    },
                                    Toast.LENGTH_SHORT,
                                ).show()
                                deletingCore = null
                                loadCores()
                            } catch (e: Exception) {
                                showErrorToast(context, e)
                            } finally {
                                coreDeleteBusy = false
                            }
                        }
                    },
                ) {
                    Text(
                        if (coreDeleteBusy) "删除中…" else "删除",
                        color = Color(0xFFC62828),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !coreDeleteBusy,
                    onClick = { deletingCore = null },
                ) { Text("取消", color = TextSub) }
            },
        )
    }

    importedCore?.let { c ->
        AlertDialog(
            onDismissRequest = { importedCore = null },
            title = { Text("内核已导入") },
            text = {
                Text(
                    "「${c.name}」${if (c.version.isNotBlank()) "（${c.version}）" else ""}已导入，立即切换到这个内核吗？切换后将重启。",
                    color = TextSub,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        importedCore = null
                        AppScope.launch {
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
                                showErrorToast(context, e)
                            }
                        }
                    },
                ) { Text("立即切换", color = TealDark) }
            },
            dismissButton = {
                TextButton(onClick = { importedCore = null }) {
                    Text("稍后", color = TextSub)
                }
            },
        )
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
                                        if (c.id == currentCore) SoftColor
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
                                                showErrorToast(context, e)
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
                                if (!c.preset) {
                                    IconButton(
                                        enabled = !coreDeleteBusy,
                                        onClick = { deletingCore = c },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "删除内核 ${c.name}",
                                            tint = Color(0xFFC62828),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // 导入入口常显：旧版只在列表非空时显示，列表读取失败/为空
                // 时整个入口消失，看着像导入功能没了。
                Spacer(Modifier.height(10.dp))
                Button(
                    enabled = !importingCore,
                    onClick = {
                        try {
                            corePicker.launch(arrayOf("*/*"))
                        } catch (e: Exception) {
                            showErrorToast(context, e)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                ) {
                    Text(if (importingCore) "导入中…" else "导入内核文件")
                }
                Text(
                    "支持裸内核、.gz、.tar.gz、.zip（arm64）",
                    fontSize = 12.sp,
                    color = TextSub,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item {
            Text("通用", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        }
        item {
            WhiteCard {
                // 运行参数/DNS/嗅探均走原生页面；主题/关于放 TUN 栈下面
                listOf(
                    "运行参数" to "端口、局域网、IPv6、日志与 TUN 栈",
                    "DNS 设置" to "Fake-IP、上游 DNS、域名策略",
                    "域名嗅探" to "从连接中嗅探 TLS / HTTP / QUIC 域名",
                    "分应用代理" to "选应用走 / 不走代理",
                ).forEach { (title, desc) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(title) }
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
                HorizontalDivider(color = SoftColor, modifier = Modifier.padding(vertical = 6.dp))
                // TUN 栈折叠行：点行展开/收起，收起时右侧显示当前栈
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { tunStackOpen = !tunStackOpen }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("TUN 栈", color = TextMain)
                        Text("接管方式为 TUN 时生效，切换后重启内核", fontSize = 12.sp, color = TextSub)
                    }
                    Text(tunStackType ?: "--", fontSize = 13.sp, color = TextSub)
                    Text(
                        if (tunStackOpen) "▾" else "›",
                        color = TextSub,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                if (tunStackOpen) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(Modifier.weight(1f))
                        listOf("mips", "gvisor").forEach { opt ->
                            val selected = tunStackType == opt
                            Box(
                                Modifier
                                    .padding(start = 8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) Teal else SoftColor)
                                    .clickable(enabled = !tunStackBusy && !selected) {
                                        tunStackBusy = true
                                        scope.launch {
                                            try {
                                                val res = Api.request(
                                                    "PUT", "/api/tun-stack",
                                                    JSONObject().put("tun_stack", opt),
                                                )
                                                tunStackType =
                                                    res.optString("tun_stack", opt).ifBlank { opt }
                                                Toast.makeText(
                                                    context,
                                                    if (res.optBoolean("restarted")) {
                                                        "TUN 栈已切换为 $opt，内核重启中"
                                                    } else {
                                                        "TUN 栈已切换为 $opt"
                                                    },
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            } catch (e: Exception) {
                                                showErrorToast(context, e)
                                            } finally {
                                                tunStackBusy = false
                                            }
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    opt,
                                    fontSize = 13.sp,
                                    color = if (selected) Color.White else TextMain,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = SoftColor, modifier = Modifier.padding(vertical = 6.dp))
                // 主题/关于放通用卡最下面（TUN 栈之下，与 web 壳顺序一致）
                listOf(
                    "主题" to "背景图、透明度、深浅色",
                    "关于" to "版本与免责声明",
                ).forEach { (title, desc) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(title) }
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

private fun queryFileSize(context: android.content.Context, uri: Uri): Long {
    return try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) {
                cursor.getLong(idx)
            } else {
                0L
            }
        } ?: 0L
    } catch (e: Exception) {
        0L
    }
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

