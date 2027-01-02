package com.mihomobox.app.nativeui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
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

data class ProxyGroup(val name: String, val type: String, val now: String, val all: List<String>, val icon: String = "")

/**
 * 解析后端裁剪接口 /api/proxy-groups 的响应（组列表 + 延迟表）。
 * GLOBAL 只在全局模式显示，其余模式藏起来（与旧版一致）。
 */
fun parseProxyGroups(data: JSONObject, mode: String): Pair<List<ProxyGroup>, Map<String, Int>> {
    val arr = data.optJSONArray("groups") ?: JSONArray()
    val list = mutableListOf<ProxyGroup>()
    for (i in 0 until arr.length()) {
        val g = arr.optJSONObject(i) ?: continue
        val name = g.optString("name")
        if (name == "GLOBAL" && mode != "global") continue
        val all = g.optJSONArray("all") ?: JSONArray()
        list.add(
            ProxyGroup(
                name = name,
                type = g.optString("type"),
                now = g.optString("now", ""),
                all = (0 until all.length()).map { all.optString(it) },
                icon = g.optString("icon", ""),
            )
        )
    }
    val delays = mutableMapOf<String, Int>()
    val dObj = data.optJSONObject("delays")
    if (dObj != null) {
        val keys = dObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val d = dObj.optInt(k, 0)
            if (d > 0) delays[k] = d
        }
    }
    return list to delays
}

/** 解析 /api/resources 的筛选 chips（label to regex），代理页与预热共用。 */
fun parseProxyFilters(res: JSONObject): List<Pair<String, String>> {
    val arr = res.optJSONObject("resources")?.optJSONArray("filters") ?: return emptyList()
    return (0 until arr.length()).mapNotNull {
        val f = arr.optJSONObject(it) ?: return@mapNotNull null
        f.optString("label") to f.optString("regex")
    }
}

/** 延迟标签：>0 显示毫秒，-1 测速中，0 超时，未测不显示。 */
@Composable
private fun DelayLabel(delay: Int?) {
    when {
        delay == null -> Unit
        delay > 0 -> Text("$delay ms", fontSize = 12.sp, color = TealDark, maxLines = 1)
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
        // 大组节点成百上千时圆点全画会拖慢首帧，封顶 40 个（纯装饰，
        // 每组少一半 Box 组合；点阵只表意延迟分布，不逐节点对应）
        all.take(40).forEach { node ->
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
internal fun sortNodes(nodes: List<String>, sort: String, delays: Map<String, Int>): List<String> {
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
internal fun NodeCell(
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


/** 新 UI 共用测速：单节点 delay，-1 测速中，0 超时，结果写共享延迟表。 */
suspend fun speedTestNode(node: String): Int {
    NativePageState.proxyDelays = NativePageState.proxyDelays + (node to -1)
    val timeoutMs = ThemeStore.delayTimeoutMs()
    val delay = try {
        Api.request(
            "GET",
            "/api/mihomo/proxies/" + Api.enc(node) + "/delay?timeout=" + timeoutMs +
                "&url=" + Api.enc("https://www.gstatic.com/generate_204"),
            timeoutMs = timeoutMs + 3_000,
        ).optInt("delay", 0)
    } catch (e: kotlinx.coroutines.CancellationException) {
        NativePageState.proxyDelays = NativePageState.proxyDelays - node
        throw e
    } catch (e: Exception) { 0 }
    NativePageState.proxyDelays = NativePageState.proxyDelays + (node to delay)
    return delay
}

/** 组测速：先内核批量 /group/{name}/delay，失败回退逐节点 4 并发。返回可测节点数。 */
suspend fun speedTestGroup(g: ProxyGroup, allGroups: List<ProxyGroup>): Int {
    val skip = setOf("DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE")
    val nodes = g.all.filter { it !in skip }
    if (nodes.isEmpty()) return 0
    val timeoutMs = ThemeStore.delayTimeoutMs()
    val out = try {
        Api.request(
            "GET",
            "/api/mihomo/group/" + Api.enc(g.name) + "/delay?timeout=" + timeoutMs +
                "&url=" + Api.enc("https://www.gstatic.com/generate_204"),
            timeoutMs = timeoutMs + 10_000,
        )
    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (e: Exception) { null }
    var got = 0
    if (out != null && out.length() > 0 && !(out.length() == 1 && out.has("message"))) {
        val tested = mutableSetOf<String>()
        val keys = out.keys()
        var map = NativePageState.proxyDelays
        while (keys.hasNext()) {
            val k = keys.next()
            if (k !in nodes) continue
            val d = out.optInt(k, 0)
            map = map + (k to if (d > 0) d else 0); tested.add(k); got++
        }
        if (got > 0) {
            val groupNames = allGroups.map { it.name }.toSet()
            nodes.forEach { if (it !in groupNames && it !in tested) map = map + (it to 0) }
            NativePageState.proxyDelays = map
            return nodes.size
        }
    }
    val semaphore = Semaphore(4)
    coroutineScope {
        nodes.map { node -> async { semaphore.withPermit { speedTestNode(node) } } }.awaitAll()
    }
    return nodes.size
}

@Composable
fun ProxiesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 缓存秒开（同 旧版界面 state.proxies）：切走再回来先显示上次的组，
    // 后台刷新替换，不再每次进页转圈等接口。
    var groups by remember { mutableStateOf(NativePageState.proxyGroupsCache) }
    // 延迟：>0 毫秒，-1 测速中，0 超时/失败（与旧版 latency 约定一致）
    val delays = remember { mutableStateMapOf<String, Int>().apply { putAll(NativePageState.proxyDelays) } }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(NativePageState.proxyExpanded) }
    var testingGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var testingNodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 筛选 chips（旧版 proxyRes.filters + state.proxyFilter，-1=全部）
    var filters by remember { mutableStateOf(NativePageState.proxyFiltersCache) }
    var filterIdx by remember { mutableStateOf(NativePageState.proxyFilterIdx) }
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
    var loadSeq by remember { mutableStateOf(0) }
    var switchingNode by remember { mutableStateOf<String?>(null) }
    val groupVisibleCount = remember { mutableStateMapOf<String, Int>() }
    androidx.compose.runtime.SideEffect {
        NativePageState.proxyExpanded = expanded
        NativePageState.proxyFilterIdx = filterIdx
    }

    // 自动续拉：后端 stale（SWR 回旧值）/incomplete（provider 还在后台
    // 填充、组未补全）/空结果/失败时，按 0.8/1.5/2.5/4 秒退避最多续拉
    // 4 次，进页一次显示全，不用手动刷新好几次。页面离开即取消
    // （协程随组合销毁），后台不续拉、省电。续拉期间保住已显示的更全
    // 数据，缩水结果不覆盖。
    suspend fun load(attempt: Int = 0, force: Boolean = false, seq: Int = ++loadSeq) {
        // 新一轮 load（手动刷新/切节点）作废旧轮的续拉链，
        // 防多条退避链并发重复拉、旧结果晚回覆盖新结果。
        if (seq != loadSeq) return
        // 预热刚填的缓存还新鲜（5 秒内无写操作）：进页直接显示，
        // 不再与预热同数据各拉一遍；手动刷新 force 真拉。
        if (attempt == 0 && !force && NativePageState.proxyGroupsFresh()) {
            groups = NativePageState.proxyGroupsCache
            filters = NativePageState.proxyFiltersCache
            return
        }
        // 筛选 chips 与代理组并行拉，不再串行排队；筛选拿不到不影响列表。
        // 筛选 60 秒内且无写操作用缓存，不重复拉 resources 全量。
        val filtersJob = scope.async {
            if (!force && NativePageState.proxyFiltersFresh()) {
                NativePageState.proxyFiltersCache
            } else try {
                parseProxyFilters(Api.request("GET", "/api/resources"))
            } catch (e: Exception) {
                null
            }
        }
        var needFollowUp = false
        try {
            val data = Api.request("GET", "/api/proxy-groups", timeoutMs = 8_000)
            val mode = data.optString("mode", state.mode)
            val (list, delayMap) = withContext(Dispatchers.Default) {
                parseProxyGroups(data, mode)
            }
            val runningResp = data.optBoolean("running")
            val incomplete = data.optBoolean("incomplete") ||
                list.any { it.all.isEmpty() }
            val curMembers = groups?.sumOf { it.all.size } ?: 0
            val newMembers = list.sumOf { it.all.size }
            // 缩水只在 stale/incomplete 时疑似未补全；完整结果
            // 成员变少是真变化（换小订阅/模式变化），必须接受。
            val shrink = list.isNotEmpty() && curMembers > 0 && newMembers < curMembers &&
                (data.optBoolean("stale") || incomplete)
            if (list.isNotEmpty() && !shrink) {
                groups = list
                NativePageState.proxyGroupsCache = list
                NativePageState.proxyGroupsAt = System.currentTimeMillis()
                NativePageState.proxyGroupsGen = Api.generation()
                // 新 history 覆盖旧本地值（正在测速的 -1 除外），
                // 否则一次超时 0 会永久压住后续真实延迟。
                delayMap.forEach { (k, v) -> if (delays[k] != -1) delays[k] = v }
                NativePageState.proxyDelays = delays.toMap()
                error = null
            } else if (list.isEmpty()) {
                val hasCache = !groups.isNullOrEmpty() ||
                    !NativePageState.proxyGroupsCache.isNullOrEmpty()
                if (!hasCache || attempt >= 4) {
                    if (groups != null || attempt >= 4 || !state.running) {
                        groups = emptyList()
                    }
                    if (runningResp && attempt >= 4) {
                        NativePageState.proxyGroupsCache = emptyList()
                    }
                    error = null
                }
            }
            // stale/incomplete/缩水/空且内核在运行：续拉等 provider 补全。
            needFollowUp = attempt < 4 && (state.running || runningResp) &&
                (data.optBoolean("stale") || incomplete || shrink || list.isEmpty())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (groups == null && (attempt >= 4 || !state.running)) {
                error = friendlyError(e)
                groups = emptyList()
            }
            needFollowUp = attempt < 4 && state.running && groups.isNullOrEmpty()
        }
        filtersJob.await()?.let {
            filters = it
            // 筛选列表变短后旧下标越界：回「全部」，不强制全组展开
            if (filterIdx >= it.size) filterIdx = -1
            NativePageState.proxyFiltersCache = it
            NativePageState.proxyFiltersAt = System.currentTimeMillis()
            NativePageState.proxyFiltersGen = Api.generation()
        }
        if (needFollowUp && seq == loadSeq) {
            delay(listOf(800L, 1_500L, 2_500L, 4_000L)[attempt])
            load(attempt + 1, seq = seq)
        }
    }

    // 与旧版 testGroup 一致：逐节点 GET delay，timeout 读设置页延迟超时（默认 5000ms），
    // 测速地址占位（后端按节点名分派国内外地址后转发内核），4 并发，跳过内置策略。
    suspend fun testNode(node: String): Int {
        delays[node] = -1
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
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 离开页面取消测速：清掉「测速中」标记并原样抛出，
            // 不能吞成超时 0 继续把整组剩余节点全标超时。
            delays.remove(node)
            NativePageState.proxyDelays = delays.toMap()
            throw e
        } catch (e: Exception) {
            0
        }
        delays[node] = delay
        NativePageState.proxyDelays = delays.toMap()
        return delay
    }

    /**
     * 内核批量测速：GET /api/mihomo/group/{name}/delay，响应为
     * {节点: 毫秒}（只含测通的节点）。成功返回 true 并把结果写进
     * delays；失败（接口不存在/错误响应/请求异常）返回 false 走回退。
     * 响应没出现且不是子组的成员按超时 0 处理（内核只测代理节点，
     * 不测嵌套组，子组保留旧值）。
     */
    suspend fun runGroupBatchTest(g: ProxyGroup, nodes: List<String>): Boolean {
        val timeoutMs = ThemeStore.delayTimeoutMs()
        val out = try {
            Api.request(
                "GET",
                "/api/mihomo/group/" + Api.enc(g.name) +
                    "/delay?timeout=" + timeoutMs + "&url=" +
                    Api.enc("https://www.gstatic.com/generate_204"),
                timeoutMs = timeoutMs + 10_000,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        if (out.length() == 0) return false
        if (out.length() == 1 && out.has("message")) return false // 错误响应
        val groupNames = groups?.map { it.name }?.toSet() ?: emptySet()
        var got = 0
        val tested = mutableSetOf<String>()
        val keys = out.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k !in nodes) continue
            val d = out.optInt(k, 0)
            delays[k] = if (d > 0) d else 0
            tested.add(k)
            got++
        }
        if (got == 0) return false
        nodes.forEach { if (it !in groupNames && it !in tested) delays[it] = 0 }
        NativePageState.proxyDelays = delays.toMap()
        return true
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
                // 先走内核批量接口 /group/{name}/delay：单次请求、内核内部
                // 高并发测全组，百节点组秒级出结果（旧逐节点 4 并发要
                // 两三分钟）。内核不支持该接口（404/错误响应）再回退
                // 逐节点 4 并发。
                if (!runGroupBatchTest(g, nodes)) {
                    val semaphore = Semaphore(4)
                    coroutineScope {
                        nodes.map { node ->
                            async { semaphore.withPermit { testNode(node) } }
                        }.awaitAll()
                    }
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
            TextButton(onClick = { scope.launch { load(force = true) } }) { Text("刷新", color = TealDark) }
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
                items(groups!!, key = { it.name }) { g ->
                    // 展开节点列表（后台过滤+排序的结果）：状态放 item 层，
                    // 折叠再展开保留上次列表，不闪空重算
                    var visibleNodes by remember(g.name) {
                        mutableStateOf<List<String>?>(null)
                    }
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
                            // 过滤+排序移出组合期到 Default 后台算：大组排序
                            // （尤其名称 Collator）不再卡主线程首帧；计算期间
                            // 保留上次列表不闪空，首次为 null 只占位不报空。
                            val filterRegex = if (filterIdx >= 0) {
                                filters.getOrNull(filterIdx)?.second ?: ""
                            } else {
                                null
                            }
                            LaunchedEffect(
                                g.name, sortMode, sortTick, filterIdx, filterRegex,
                                g.all, g.now, hideTimeout,
                            ) {
                                visibleNodes = withContext(Dispatchers.Default) {
                                    val activeRegex = filterRegex?.let {
                                        try {
                                            Regex(it, RegexOption.IGNORE_CASE)
                                        } catch (e: Exception) {
                                            null
                                        }
                                    }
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
                            }
                            val nodes = visibleNodes
                            if (nodes != null && nodes.isEmpty()) {
                                Text("没有匹配的节点", color = TextSub, fontSize = 13.sp)
                            }
                            val cols = viewLayout.toIntOrNull()?.coerceIn(1, 3) ?: 1
                            // 大组展开时几百个节点格塞同一 Lazy item 一次全
                            // 组合会冻住页面：首显封顶 100 个，筛选时全组
                            // 同时展开、每组再压到 50，点「显示全部」展开其余。
                            val cap = groupVisibleCount[g.name]
                                ?: if (filterIdx >= 0) 30 else 60
                            val cappedNodes = nodes?.take(cap) ?: emptyList()
                            cappedNodes.chunked(cols).forEach { rowNodes ->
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
                                                    if (node == g.now || switchingNode != null) {
                                                        return@NodeCell
                                                    }
                                                    switchingNode = node
                                                    AppScope.launch {
                                                        try {
                                                            Api.request(
                                                                "PUT",
                                                                "/api/mihomo/proxies/" + Api.enc(g.name),
                                                                JSONObject().put("name", node),
                                                            )
                                                            state.egressTick++
                                                            state.nodeName = node
                                                            Toast.makeText(
                                                                context, "已切换到 $node",
                                                                Toast.LENGTH_SHORT,
                                                            ).show()
                                                            load()
                                                        } catch (e: Exception) {
                                                            showErrorToast(context, e)
                                                        } finally {
                                                            switchingNode = null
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
                            if (nodes != null && nodes.size > cappedNodes.size) {
                                TextButton(onClick = {
                                    groupVisibleCount[g.name] = cap + 60
                                }) {
                                    Text(
                                        "显示更多（${cappedNodes.size}/${nodes.size}）",
                                        color = TealDark, fontSize = 13.sp,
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


// ---------------------------------------------------------------- 旧版 对齐小组件
// 线性图标：照 旧版界面 ICONS 的 24 网格描边路径用 Canvas 自绘，
// 替代设置行/长按菜单里的文字符号（⚙ ◎ ▽ 等各机型字形不一致）。
@Composable
internal fun LineIcon(kind: String, tint: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val stroke = Stroke(width = 1.8f * u, cap = StrokeCap.Round)
        fun pt(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, pt(x1, y1), pt(x2, y2), strokeWidth = 1.8f * u, cap = StrokeCap.Round)
        fun poly(vararg pts: Pair<Float, Float>, close: Boolean = false) {
            val path = androidx.compose.ui.graphics.Path()
            pts.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * u, y * u) else path.lineTo(x * u, y * u)
            }
            if (close) path.close()
            drawPath(path, tint, style = stroke)
        }
        fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
            if (filled) drawCircle(tint, r * u, pt(cx, cy))
            else drawCircle(tint, r * u, pt(cx, cy), style = stroke)
        }
        fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(
                tint, topLeft = pt(x, y), size = Size(w * u, h * u),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * u, r * u),
                style = stroke,
            )
        fun sliders() {
            line(4f, 7f, 11f, 7f); line(17f, 7f, 20f, 7f)
            line(4f, 12f, 7f, 12f); line(11f, 12f, 20f, 12f)
            line(4f, 17f, 11f, 17f); line(17f, 17f, 20f, 17f)
            circle(15f, 7f, 2f); circle(9f, 12f, 2f); circle(15f, 17f, 2f)
        }
        when (kind) {
            "tune", "config" -> sliders()
            "globe" -> {
                circle(12f, 12f, 9f); line(3f, 12f, 21f, 12f)
                drawOval(tint, topLeft = pt(6.5f, 3f), size = Size(11f * u, 18f * u), style = stroke)
            }
            "filter" -> poly(4f to 6f, 20f to 6f, 13.8f to 13.2f, 13.8f to 20f, 10.2f to 18f, 10.2f to 13.2f, close = true)
            "providers" -> {
                rrect(3f, 5f, 18f, 6f, 2f); rrect(3f, 13f, 18f, 6f, 2f)
                line(7f, 8f, 9f, 8f); line(7f, 16f, 9f, 16f)
            }
            "chip" -> {
                rrect(7f, 7f, 10f, 10f, 2f)
                listOf(10f, 14f).forEach { x -> line(x, 3f, x, 7f); line(x, 17f, x, 21f) }
                listOf(10f, 14f).forEach { y -> line(3f, y, 7f, y); line(17f, y, 21f, y) }
            }
            "gear" -> {
                circle(12f, 12f, 3.2f)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    line(
                        (12 + 5.6 * kotlin.math.cos(a)).toFloat(),
                        (12 + 5.6 * kotlin.math.sin(a)).toFloat(),
                        (12 + 8.2 * kotlin.math.cos(a)).toFloat(),
                        (12 + 8.2 * kotlin.math.sin(a)).toFloat(),
                    )
                }
            }
            "moon" -> {
                val path = androidx.compose.ui.graphics.Path()
                path.moveTo(20f * u, 14.5f * u)
                path.cubicTo(18.5f * u, 18f * u, 15f * u, 20.5f * u, 11.5f * u, 20.5f * u)
                path.cubicTo(6.8f * u, 20.5f * u, 3.5f * u, 16.7f * u, 3.5f * u, 12f * u)
                path.cubicTo(3.5f * u, 7.3f * u, 6.8f * u, 3.5f * u, 11.5f * u, 3.5f * u)
                path.cubicTo(10f * u, 6f * u, 10.5f * u, 9.5f * u, 12.5f * u, 11.5f * u)
                path.cubicTo(14.5f * u, 13.5f * u, 17.5f * u, 14.5f * u, 20f * u, 14.5f * u)
                path.close()
                drawPath(path, tint, style = stroke)
            }
            "info" -> { circle(12f, 12f, 9f); line(12f, 11f, 12f, 17f); circle(12f, 7.5f, 0.9f, filled = true) }
            "chev" -> poly(9f to 6f, 15f to 12f, 9f to 18f)
            "chevDown" -> poly(6f to 9f, 12f to 15f, 18f to 9f)
            "back" -> poly(14.5f to 5f, 7.5f to 12f, 14.5f to 19f)
            "edit" -> { poly(4f to 20f, 4f to 16f, 16f to 4f, 20f to 8f, 8f to 20f, close = true); line(13.5f, 6.5f, 17.5f, 10.5f) }
            "resource" -> { rrect(3f, 6f, 18f, 14f, 3f); line(3f, 10f, 21f, 10f); line(8f, 14f, 16f, 14f) }
            "refresh" -> {
                drawArc(tint, startAngle = -40f, sweepAngle = 250f, useCenter = false,
                    topLeft = pt(4.5f, 4.5f), size = Size(15f * u, 15f * u), style = stroke)
                poly(20f to 4.5f, 20f to 8f, 16.5f to 8f)
                poly(4f to 19.5f, 4f to 16f, 7.5f to 16f)
            }
            "more" -> {
                circle(12f, 12f, 9f)
                listOf(8f, 12f, 16f).forEach { circle(it, 12f, 1f, filled = true) }
            }
            "trash" -> { line(4f, 7f, 20f, 7f); poly(9f to 7f, 9f to 4f, 15f to 4f, 15f to 7f); poly(6.5f to 7f, 7.5f to 20f, 16.5f to 20f, 17.5f to 7f) }
            "power" -> {
                line(12f, 3f, 12f, 12f)
                drawArc(tint, startAngle = -55f, sweepAngle = 290f, useCenter = false,
                    topLeft = pt(4f, 5f), size = Size(16f * u, 16f * u), style = stroke)
            }
            "code" -> { poly(8f to 8f, 4f to 12f, 8f to 16f); poly(16f to 8f, 20f to 12f, 16f to 16f); line(13.5f, 5.5f, 10.5f, 18.5f) }
            "copy" -> { rrect(9f, 9f, 11f, 11f, 2.5f); poly(5f to 15f, 5f to 6f, 16f to 6f) }
            "diag" -> poly(3f to 12f, 7f to 12f, 9.5f to 6f, 13.5f to 18f, 16f to 12f, 21f to 12f)
            "upload" -> { line(12f, 16f, 12f, 4f); poly(7.5f to 8.5f, 12f to 4f, 16.5f to 8.5f); poly(4f to 16f, 4f to 19f, 20f to 19f, 20f to 16f) }
            "file" -> {
                poly(6.5f to 3f, 14f to 3f, 18f to 7f, 18f to 21f, 6.5f to 21f, close = true)
                poly(14f to 3f, 14f to 7f, 18f to 7f)
                line(9f, 12f, 15.5f, 12f); line(9f, 16f, 15.5f, 16f)
            }
            else -> circle(12f, 12f, 8f)
        }
    }
}

/** 旧版界面 .switch：44x26 轨道、20 白圆钮、开=主题色。 */
@Composable
internal fun WebSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(width = 44.dp, height = 26.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) Teal else BorderColor)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) { onChange(it) },
    ) {
        Box(
            Modifier.offset(x = if (checked) 21.dp else 3.dp, y = 3.dp)
                .size(20.dp)
                .shadow(2.dp, androidx.compose.foundation.shape.CircleShape)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(Color.White)
        )
    }
}

// ---------------------------------------------------------------- 订阅页

internal data class Profile(
    val name: String,
    val active: Boolean,
    val sourceUrl: String,
    val updatedAt: String,
    // 列表展示字段与本地修改状态（GET /api/profiles 下发）
    val userAgent: String = "",
    val updateIntervalMin: Int = 0,
    val hasLocalEdits: Boolean = false,
    val structureWarning: String = "",
    // 配额随条目下发（导入时存的 subscription-userinfo / 手动值），
    // 直接显示在该条订阅里，不单独成框；total=0 表示没获取到。
    val quotaUsed: Long = 0L,
    val quotaTotal: Long = 0L,
    val quotaExpire: Long = 0L,
    val quotaFrom: String = "",
    val size: Long = 0L,
)

// 订阅列表缓存：进程内切 tab 秒开 + 磁盘冷启动秒显，后台刷新替换
// （stale-while-revalidate）。30 秒内且期间无写操作（Api 代次没变）
// 进页直接用缓存，不再四请求各拉一遍；保存/更新/切换后代次变化
// 自动失效重拉，不用手动刷新。磁盘版不存订阅链接（sourceUrl 置空，
// 后台刷新回来补全），只存展示字段与配额。
internal object ProfilesCache {
    var profiles: List<Profile>? = null
    var quota: JSONObject? = null
    var hostOverride: JSONObject? = null
    var overrideLite: JSONObject? = null
    var loadedAt: Long = 0L
    var loadedGen: Long = -1L

    fun fresh(): Boolean =
        profiles != null && loadedAt > 0 &&
            System.currentTimeMillis() - loadedAt < 30_000 &&
            loadedGen == Api.generation()

    fun loadDisk(context: Context) {
        if (profiles != null) return
        try {
            val prefs = context.getSharedPreferences("ui-cache", Context.MODE_PRIVATE)
            val raw = prefs.getString("profiles", null) ?: return
            val arr = JSONArray(raw)
            val list = mutableListOf<Profile>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                list.add(
                    Profile(
                        name = p.optString("name"),
                        active = p.optBoolean("active"),
                        sourceUrl = "",
                        updatedAt = p.optString("updated_at", ""),
                        userAgent = p.optString("user_agent", ""),
                        updateIntervalMin = p.optInt("update_interval_min", 0),
                        hasLocalEdits = p.optBoolean("has_local_edits"),
                        structureWarning = p.optString("structure_warning", ""),
                        quotaUsed = p.optLong("quota_used"),
                        quotaTotal = p.optLong("quota_total"),
                        quotaExpire = p.optLong("quota_expire"),
                        quotaFrom = p.optString("quota_from", ""),
                        size = p.optLong("size", 0L),
                    )
                )
            }
            if (list.isNotEmpty()) profiles = list
            prefs.getString("quota", null)?.let { quota = JSONObject(it) }
        } catch (e: Exception) {
            // 磁盘缓存坏了就当没有，后台 load 会重拉
        }
    }

    fun saveDisk(context: Context) {
        val list = profiles ?: return
        try {
            val arr = JSONArray()
            for (p in list) {
                arr.put(
                    JSONObject()
                        .put("name", p.name)
                        .put("active", p.active)
                        .put("updated_at", p.updatedAt)
                        .put("user_agent", p.userAgent)
                        .put("update_interval_min", p.updateIntervalMin)
                        .put("has_local_edits", p.hasLocalEdits)
                        .put("structure_warning", p.structureWarning)
                        .put("quota_used", p.quotaUsed)
                        .put("quota_total", p.quotaTotal)
                        .put("quota_expire", p.quotaExpire)
                        .put("quota_from", p.quotaFrom)
                        .put("size", p.size)
                )
            }
            context.getSharedPreferences("ui-cache", Context.MODE_PRIVATE)
                .edit()
                .putString("profiles", arr.toString())
                .putString("quota", quota?.toString())
                .apply()
        } catch (e: Exception) {
            // 写盘失败不影响页面，进程缓存还在
        }
    }
}

@Composable
fun ProfilesPage(
    onOpenResources: (String, Boolean) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 冷启动先显磁盘缓存（订阅链接后台刷新补全），不再白屏等接口
    var profiles by remember {
        ProfilesCache.loadDisk(context)
        mutableStateOf(ProfilesCache.profiles)
    }
    // 首次加载失败的错误态（与「还没有订阅」的空态分开，可重试）；
    // 已有列表时刷新失败只弹提示、保留旧列表。
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadBusy by remember { mutableStateOf(false) }
    var loadPending by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var busyName by remember { mutableStateOf<String?>(null) }
    // 通用流量配额：条目自带（导入即存）直接显示在订阅里；/api/quota
    // 只作当前启用配置的兜底（provider 配额）与刷新/手动设置。
    var quota by remember { mutableStateOf(ProfilesCache.quota) }
    var quotaBusy by remember { mutableStateOf(false) }
    var hostOverride by remember { mutableStateOf(ProfilesCache.hostOverride) }
    var overrideLite by remember { mutableStateOf(ProfilesCache.overrideLite) }
    var showImportChoices by remember { mutableStateOf(false) }
    var showDiagnose by remember { mutableStateOf(false) }
    var diagnoseBusy by remember { mutableStateOf(false) }
    var diagnoseVerdict by remember { mutableStateOf("") }
    var diagnoseText by remember { mutableStateOf("") }
    var menuProfile by remember { mutableStateOf<Profile?>(null) }
    // 长按手指在窗口中的坐标（px），浮动菜单按此定位，同 旧版界面 ctxMenu。
    var menuAnchor by remember { mutableStateOf(IntOffset.Zero) }
    var editYamlProfile by remember { mutableStateOf<Profile?>(null) }
    var yamlText by remember { mutableStateOf("") }
    var yamlBusy by remember { mutableStateOf(false) }
    // YAML 弹窗：打开时原文作 dirty 基准；校验失败 errors 逐条留在
    // 弹窗里、草稿保留；取消有改动先确认；保存成功 notes/warnings
    // 逐条展示，并递增 epoch 通知编辑页刷新 structure。
    var yamlOriginalText by remember { mutableStateOf("") }
    var yamlErrors by remember { mutableStateOf<List<String>>(emptyList()) }
    var yamlResultLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var confirmDiscardYaml by remember { mutableStateOf(false) }
    var yamlSavedEpoch by remember { mutableIntStateOf(0) }
    // 编辑整页（配置表单十区，订阅链接在代理集合条目 url），非空时整页替换订阅列表
    var editingProfile by remember { mutableStateOf<Profile?>(null) }
    var infoProfile by remember { mutableStateOf<Profile?>(null) }
    val clipboard = LocalClipboardManager.current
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
        // 30 秒内且期间无写操作：缓存就是新值，进页不再四请求重拉。
        // 保存/更新/切换后 Api 代次变化，这里自动失效重拉。
        if (ProfilesCache.fresh()) {
            profiles = ProfilesCache.profiles
            quota = ProfilesCache.quota
            hostOverride = ProfilesCache.hostOverride
            overrideLite = ProfilesCache.overrideLite
            return
        }
        if (loadBusy) {
            // 已有 load 在途：记待重跑（写操作后调 load 不能丢），
            // 本轮结束再拉一轮，不并发互相覆盖。
            loadPending = true
            return
        }
        loadBusy = true
        var profilesOk = false
        // 四请求并行：以前串行等 profiles→quota→host→override，
        // 任一慢整页跟着慢；列表先到先显，其余后台补。
        coroutineScope {
            val quotaSkipped = profiles?.any {
                it.active && (it.quotaTotal > 0 || it.quotaExpire > 0)
            } == true
            val quotaJob = async { if (!quotaSkipped) loadQuota() }
            val hostJob = async {
                try {
                    hostOverride = Api.request("GET", "/api/host-override")
                    ProfilesCache.hostOverride = hostOverride
                } catch (e: Exception) { /* Host 行读不到就不显示 */ }
            }
            val overrideJob = async {
                try {
                    overrideLite = Api.request("GET", "/api/override?lite=1")
                    ProfilesCache.overrideLite = overrideLite
                } catch (e: Exception) { /* 覆写提示读不到就不显示 */ }
            }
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
                                userAgent = p.optString("user_agent", ""),
                                updateIntervalMin = p.optInt("update_interval_min", 0),
                                hasLocalEdits = p.optBoolean("has_local_edits"),
                                structureWarning = p.optString("structure_warning", ""),
                                quotaUsed = p.optLong("quota_used"),
                                quotaTotal = p.optLong("quota_total"),
                                quotaExpire = p.optLong("quota_expire"),
                                quotaFrom = p.optString("quota_from", ""),
                                size = p.optLong("size", 0L),
                            )
                        )
                    }
                }
                profiles = list
                ProfilesCache.profiles = list
                loadError = null
                profilesOk = true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (profiles == null) loadError = friendlyError(e) else showErrorToast(context, e)
            }
            quotaJob.await(); hostJob.await(); overrideJob.await()
            // 旧缓存有配额跳过了 quota 拉取、但新列表启用项没配额
            // （刚切换/导入）：补拉一次兜底，不显示「未获取到」。
            if (quotaSkipped && profilesOk &&
                profiles?.any {
                    it.active && it.quotaTotal <= 0 && it.quotaExpire <= 0
                } == true
            ) {
                loadQuota()
            }
            ProfilesCache.quota = quota
            // 只有本轮 profiles 真拉成功才标新鲜；失败时保留旧缓存
            // 但不刷新时间戳，下次进页还会重试。
            if (profilesOk && profiles != null) {
                ProfilesCache.loadedAt = System.currentTimeMillis()
                ProfilesCache.loadedGen = Api.generation()
                ProfilesCache.saveDisk(context)
            }
        }
        loadBusy = false
        if (loadPending) {
            loadPending = false
            load()
        }
    }

    fun openDiagnose() {
        showDiagnose = true
        diagnoseBusy = true
        diagnoseVerdict = ""
        diagnoseText = ""
        scope.launch {
            try {
                val d = Api.request("GET", "/api/diagnose", timeoutMs = 15_000)
                val px = d.optJSONObject("proxies") ?: JSONObject()
                val pv = d.optJSONObject("providers") ?: JSONObject()
                val cfg = d.optJSONObject("config") ?: JSONObject()
                val lines = mutableListOf<String>()
                lines.add(
                    "内核：" + (if (d.optBoolean("running")) "运行中" else "未运行") +
                        " · 当前配置：" + d.optString("active", "").ifBlank { "无" } +
                        (d.optString("override", "").let { if (it.isBlank()) "" else " · 覆写：$it" })
                )
                lines.add("代理组 ${px.optInt("groups")} · 节点 ${px.optInt("nodes")} · 未匹配 ${px.optInt("unmatched")}")
                lines.add("/proxies 键数量: ${px.optInt("keys")}（ok=${px.optBoolean("ok")} HTTP ${px.optInt("status")} 响应字节=${px.optInt("bytes")}）")
                if (px.optString("error").isNotBlank()) lines.add("/proxies 错误: " + px.optString("error"))
                lines.add("provider: ok=${pv.optBoolean("ok")} 订阅数=${pv.optInt("count")} 索引节点=${pv.optInt("indexed")} 响应字节=${pv.optInt("bytes")}")
                if (pv.optString("error").isNotBlank()) {
                    lines.add("provider 错误: 请求 /providers/proxies | HTTP ${pv.optInt("status")} | 返回 ${pv.optInt("bytes")} 字节 | " + pv.optString("error"))
                }
                val items = pv.optJSONArray("items")
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val it = items.optJSONObject(i) ?: continue
                        lines.add(
                            "  · " + it.optString("name") + "（" +
                                it.optString("vehicle_type", "?") + "）节点 " + it.optInt("proxies") +
                                (it.optString("updated_at").let { u -> if (u.isBlank()) "" else " · 更新 $u" })
                        )
                    }
                }
                val emptyGroups = px.optJSONArray("empty_groups")
                if (emptyGroups != null && emptyGroups.length() > 0) {
                    lines.add("空代理组: " + (0 until emptyGroups.length()).joinToString("、") { emptyGroups.optString(it) })
                }
                val unmatched = px.optJSONArray("unmatched_names")
                if (unmatched != null && unmatched.length() > 0) {
                    lines.add("未匹配名字: " + (0 until unmatched.length()).joinToString("、") { unmatched.optString(it) })
                }
                lines.add(
                    "生效配置声明: 节点 ${cfg.optInt("proxies")} · 代理组 ${cfg.optInt("proxy_groups")}" +
                        " · proxy-providers ${cfg.optInt("proxy_providers")} · rule-providers ${cfg.optInt("rule_providers")}" +
                        " · 规则 ${cfg.optInt("rules")}"
                )
                if (cfg.optString("error").isNotBlank()) lines.add("生效配置错误: " + cfg.optString("error"))
                diagnoseVerdict = when {
                    !d.optBoolean("running") -> "内核没运行，先启动再诊断。"
                    !px.optBoolean("ok") -> "内核控制接口 /proxies 报错（见上），代理页读不到组和节点。"
                    !pv.optBoolean("ok") -> "/providers/proxies 报错，订阅节点索引取不到，provider 节点不会显示。"
                    px.optInt("nodes") == 0 && pv.optInt("indexed") == 0 ->
                        "内核里一个节点都没有：provider 没拉到或配置里没节点，看空组和生效配置声明。"
                    emptyGroups != null && emptyGroups.length() > 0 ->
                        "有空代理组，选到空组就没网；多半是对应 provider 还没拉下来。"
                    else -> "组和节点都正常。"
                }
                diagnoseText = lines.joinToString("\n")
            } catch (e: Exception) {
                diagnoseVerdict = "诊断失败：" + friendlyError(e)
            } finally {
                diagnoseBusy = false
            }
        }
    }

    fun openEditYaml(profile: Profile) {
        editYamlProfile = profile
        yamlText = ""
        yamlOriginalText = ""
        yamlErrors = emptyList()
        confirmDiscardYaml = false
        yamlBusy = true
        scope.launch {
            try {
                val data = Api.request("GET", "/api/profiles/" + Api.enc(profile.name) + "/raw")
                yamlText = data.optString("content", "")
                yamlOriginalText = yamlText
            } catch (e: Exception) {
                showErrorToast(context, e)
                editYamlProfile = null
            } finally {
                yamlBusy = false
            }
        }
    }

    val configPicker = rememberConfigFilePicker { scope.launch { load() } }

    /**
     * 逐条导入（链接对话框与剪贴板共用）：http(s) 链接走 url 并按文件名
     * 生成不重名的配置名，其余（节点链接/base64）走 content。
     * 返回 (成功条数, 首个错误)。
     */
    suspend fun importLines(lines: List<String>): Triple<Int, Int, String?> {
        var ok = 0
        var fail = 0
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
                fail++
                if (firstErr == null) firstErr = friendlyError(e)
            }
        }
        return Triple(ok, fail, firstErr)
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
                    val (ok, fail, firstErr) = importLines(lines)
                    Toast.makeText(
                        context,
                        "已从剪贴板导入 $ok 条订阅" +
                            (if (fail > 0) "，失败 $fail 条：$firstErr" else ""),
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
                                StructureCache.invalidate(p.name)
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

    if (showImportChoices) {
        AlertDialog(
            onDismissRequest = { if (!importing) showImportChoices = false },
            title = { Text("导入订阅") },
            text = {
                Column {
                    @Composable
                    fun choiceRow(label: String, act: () -> Unit) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !importing) { act() }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                        ) {
                            Text(label, fontSize = 15.sp, color = TextMain)
                        }
                    }
                    choiceRow("从文件导入") {
                        showImportChoices = false
                        configPicker()
                    }
                    choiceRow("从链接导入") {
                        showImportChoices = false
                        showImport = true
                    }
                    choiceRow("从剪贴板导入") {
                        showImportChoices = false
                        importFromClipboard()
                    }
                    choiceRow("新建空白配置") {
                        showImportChoices = false
                        if (!importing) {
                            importing = true
                            scope.launch {
                                try {
                                    val existing = (profiles ?: emptyList()).map { it.name }
                                    var name = "空白配置"
                                    var n = 2
                                    while (name in existing) {
                                        name = "空白配置 ($n)"
                                        n++
                                    }
                                    Api.request(
                                        "POST", "/api/profiles/import",
                                        JSONObject().put("name", name).put(
                                            "content",
                                            "mixed-port: 7890\nmode: rule\nproxies: []\n" +
                                                "proxy-groups: []\nrules:\n  - MATCH,DIRECT\n",
                                        ),
                                        60_000,
                                    )
                                    Toast.makeText(context, "已新建「$name」", Toast.LENGTH_SHORT).show()
                                    load()
                                } catch (e: Exception) {
                                    showErrorToast(context, e)
                                } finally {
                                    importing = false
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(enabled = !importing, onClick = { showImportChoices = false }) {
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
                            val (ok, fail, firstErr) = importLines(lines)
                            importing = false
                            // 全失败保留链接文本可改后重试，不关窗清掉
                            if (ok > 0) {
                                showImport = false
                                importText = ""
                            }
                            Toast.makeText(
                                context,
                                "已导入 $ok 条订阅" + (if (fail > 0) "，失败 $fail 条：$firstErr" else ""),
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
                                        Toast.makeText(context, "已清除手动配额", Toast.LENGTH_SHORT).show()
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
                                val parsed = fmt.parse(expireText)
                                    ?: throw IllegalArgumentException("bad date")
                                // 同 旧版界面：到期日按当天 23:59:59，不是零点。
                                val cal = java.util.Calendar.getInstance()
                                cal.time = parsed
                                cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
                                cal.set(java.util.Calendar.MINUTE, 59)
                                cal.set(java.util.Calendar.SECOND, 59)
                                cal.set(java.util.Calendar.MILLISECOND, 0)
                                expireSec = cal.timeInMillis / 1000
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
                                Toast.makeText(context, "配额已保存", Toast.LENGTH_SHORT).show()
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

    if (showDiagnose) {
        AlertDialog(
            onDismissRequest = { showDiagnose = false },
            title = { Text("配置节点诊断") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (diagnoseBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("正在诊断…", color = TextSub)
                        }
                    } else {
                        Text(diagnoseVerdict, fontSize = 13.sp, color = TextMain)
                        if (diagnoseText.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                diagnoseText, fontSize = 12.5.sp, color = TextSub,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !diagnoseBusy && diagnoseText.isNotBlank(),
                    onClick = {
                        clipboard.setText(AnnotatedString(diagnoseText))
                        // 文案按实际复制内容：旧版界面 copyText 共用提示，
                        // 诊断复制也误报「已复制订阅链接」，这里不学、写正确文案。
                        Toast.makeText(context, "已复制诊断结果", Toast.LENGTH_SHORT).show()
                    },
                ) { Text("复制结果", color = TealDark) }
            },
            dismissButton = {
                Row {
                    TextButton(enabled = !diagnoseBusy, onClick = { openDiagnose() }) {
                        Text("重新诊断", color = TextSub)
                    }
                    TextButton(onClick = { showDiagnose = false }) {
                        Text("关闭", color = TextSub)
                    }
                }
            },
        )
    }

    editYamlProfile?.let { p ->
        val hh = hostOverride
        val hostVal = hh?.optString("host", "") ?: ""
        val yamlDirty = yamlText != yamlOriginalText
        fun closeYaml() {
            editYamlProfile = null
            yamlErrors = emptyList()
            confirmDiscardYaml = false
        }
        fun requestCloseYaml() {
            if (yamlBusy) return
            if (yamlDirty) confirmDiscardYaml = true else closeYaml()
        }
        AlertDialog(
            onDismissRequest = { requestCloseYaml() },
            title = { Text("编辑配置 · ${p.name}") },
            text = {
                Column {
                    if (hostVal.isNotBlank()) {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SoftColor)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                "覆写混淆 $hostVal " + if (hh?.optBoolean("enabled") == true) {
                                    "已启用，已写入本订阅原文（下方节点里能看到；更新订阅后自动重新写入）"
                                } else {
                                    "已保存，未启用"
                                },
                                fontSize = 13.sp, color = TextMain,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (yamlErrors.isNotEmpty()) {
                        Box(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SoftColor)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "保存失败，未写入（草稿已保留，修正后重新保存）：",
                                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFC62828),
                                )
                                yamlErrors.forEach { err ->
                                    Text("· $err", fontSize = 13.sp, color = TextMain)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (yamlBusy && yamlText.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("正在读取…", color = TextSub)
                        }
                    } else {
                        OutlinedTextField(
                            value = yamlText,
                            onValueChange = { yamlText = it },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 420.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                            ),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !yamlBusy,
                    onClick = {
                        yamlBusy = true
                        yamlErrors = emptyList()
                        scope.launch {
                            try {
                                val out = Api.request(
                                    "PUT",
                                    "/api/profiles/" + Api.enc(p.name) + "/raw",
                                    JSONObject().put("content", yamlText),
                                    // 后端等内核重启完成才回报，超时给足
                                    60_000,
                                )
                                // notes（配额等提示）+ warnings 逐条展示，
                                // 疑似链接替换掉、不进提示。
                                val lines = mutableListOf<String>()
                                for (key in listOf("notes", "warnings")) {
                                    val arr = out.optJSONArray(key)
                                    if (arr != null) {
                                        for (i in 0 until arr.length()) {
                                            val line = arr.optString(i).trim()
                                            if (line.isNotBlank()) lines.add(line)
                                        }
                                    }
                                }
                                yamlResultLines = lines
                                    .map { it.replace(Regex("""https?://\S+"""), "「订阅链接」") }
                                    .distinct()
                                closeYaml()
                                // 通知编辑页刷新 structure（不整页重建）
                                yamlSavedEpoch++
                                Toast.makeText(
                                    context,
                                    if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                load()
                            } catch (e: Exception) {
                                // 校验失败逐条留在弹窗，草稿保留不关窗
                                val errs = (e as? Api.ApiException)?.errors ?: emptyList()
                                yamlErrors = errs.ifEmpty {
                                    listOf(friendlyError(e).ifBlank { "保存失败，请稍后重试" })
                                }
                            } finally {
                                yamlBusy = false
                            }
                        }
                    },
                ) { Text(if (yamlBusy) "保存中…" else "保存并应用", color = TealDark) }
            },
            dismissButton = {
                TextButton(enabled = !yamlBusy, onClick = { requestCloseYaml() }) {
                    Text("取消", color = TextSub)
                }
            },
        )
        if (confirmDiscardYaml) {
            AlertDialog(
                onDismissRequest = { confirmDiscardYaml = false },
                title = { Text("放弃 YAML 改动？") },
                text = { Text("草稿还没保存，放弃后本次粘贴/编辑内容会丢失。") },
                confirmButton = {
                    TextButton(onClick = { closeYaml() }) {
                        Text("放弃改动", color = Color(0xFFC62828))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDiscardYaml = false }) {
                        Text("继续编辑", color = TealDark)
                    }
                },
            )
        }
    }

    if (yamlResultLines.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { yamlResultLines = emptyList() },
            title = { Text("YAML 已保存") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    yamlResultLines.forEach { line ->
                        Text("· $line", fontSize = 13.sp, color = TextMain)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { yamlResultLines = emptyList() }) {
                    Text("知道了", color = TealDark)
                }
            },
        )
    }

    menuProfile?.let { p ->
        // 长按浮动菜单（同 旧版界面 ctxMenu）：按手指坐标定位，横向以手指为
        // 中心并夹在屏内 12dp，纵向在手指下方 12dp、放不下翻到上方；
        // 点菜单外关闭。功能项与原对话框菜单一致，只是换成浮动定位。
        val anchor = menuAnchor
        val density = androidx.compose.ui.platform.LocalDensity.current
        val marginPx = with(density) { 12.dp.roundToPx() }
        Popup(
            popupPositionProvider = remember(anchor, marginPx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val margin = marginPx // 旧版 同为 12 边距
                        val gap = marginPx
                        var left = anchor.x - popupContentSize.width / 2
                        left = left.coerceIn(
                            margin,
                            (windowSize.width - popupContentSize.width - margin)
                                .coerceAtLeast(margin),
                        )
                        var top = anchor.y + gap
                        if (top + popupContentSize.height > windowSize.height - margin) {
                            top = (anchor.y - popupContentSize.height - gap)
                                .coerceAtLeast(margin)
                        }
                        return IntOffset(left, top)
                    }
                }
            },
            onDismissRequest = { menuProfile = null; },
            properties = PopupProperties(focusable = true),
        ) {
            Column(
                Modifier.width(212.dp)
                    .shadow(18.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(CardColor)
                    .border(1.dp, BorderColor, RoundedCornerShape(24.dp))
                    .padding(8.dp)
            ) {
                @Composable
                fun menuRow(
                    icon: String,
                    label: String,
                    danger: Boolean = false,
                    enabled: Boolean = true,
                    chev: Boolean = false,
                    muted: Boolean = false,
                    act: () -> Unit,
                ) {
                    val tint = when {
                        !enabled -> TextSub.copy(alpha = 0.4f)
                        danger -> Color(0xFFC62828)
                        muted -> TextSub
                        else -> TextMain
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(15.dp))
                            .clickable(enabled = enabled) { act() }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LineIcon(icon, tint, 19.dp)
                        Spacer(Modifier.width(13.dp))
                        Text(
                            label,
                            fontSize = if (muted) 13.sp else 15.sp,
                            color = tint,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        if (chev) LineIcon("chev", TextSub, 16.dp)
                    }
                }
                if (p.sourceUrl.isNotBlank()) {
                    menuRow("refresh", "刷新配额") {
                        menuProfile = null
                        quotaBusy = true
                        scope.launch {
                            try {
                                Api.request("POST", "/api/profiles/" + Api.enc(p.name) + "/quota/refresh", JSONObject(), 30_000)
                                Toast.makeText(context, "配额已刷新", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                showErrorToast(context, e)
                            } finally {
                                quotaBusy = false
                                load()
                            }
                        }
                    }
                }
                if (p.active) {
                    menuRow("edit", "手动设置配额") {
                        menuProfile = null
                        val gb = 1024.0 * 1024.0 * 1024.0
                        val qTotal = if (p.quotaTotal > 0) p.quotaTotal
                            else quota?.optLong("total") ?: 0L
                        val qUsed = if (p.quotaTotal > 0) p.quotaUsed
                            else quota?.optLong("used") ?: 0L
                        val qExpire = if (p.quotaTotal > 0) p.quotaExpire
                            else quota?.optLong("expire") ?: 0L
                        manualUsed = if (qTotal > 0) String.format(Locale.US, "%.2f", qUsed / gb) else ""
                        manualTotal = if (qTotal > 0) String.format(Locale.US, "%.2f", qTotal / gb) else ""
                        manualExpire = if (qExpire > 0) {
                            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(qExpire * 1000))
                        } else {
                            ""
                        }
                        showQuotaManual = true
                    }
                }
                menuRow("copy", "复制订阅链接", enabled = p.sourceUrl.isNotBlank()) {
                    menuProfile = null
                    clipboard.setText(AnnotatedString(p.sourceUrl))
                    Toast.makeText(context, "已复制订阅链接", Toast.LENGTH_SHORT).show()
                }
                menuRow("info", "配置详情") {
                    menuProfile = null
                    infoProfile = p
                }
            }
        }
    }

    infoProfile?.let { p ->
        AlertDialog(
            onDismissRequest = { infoProfile = null },
            title = { Text("配置详情") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((k, v) in listOf(
                        "配置名称" to p.name,
                        "状态" to if (p.active) "使用中" else "未启用",
                        "大小" to fmtBytes(p.size),
                        "更新时间" to p.updatedAt.ifBlank { "—" },
                        "订阅链接" to p.sourceUrl.ifBlank { "手动配置" },
                    )) {
                        Row {
                            Text(k, fontSize = 13.sp, color = TextSub, modifier = Modifier.width(72.dp))
                            Text(v, fontSize = 13.sp, color = TextMain, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { infoProfile = null }) { Text("关闭", color = TealDark) }
            },
        )
    }

    // 编辑整页（子页路由）：覆盖订阅列表，返回时刷新列表
    editingProfile?.let { p ->
        ProfileEditPage(
            profile = p,
            onBack = {
                editingProfile = null
                scope.launch { load() }
            },
            onOpenYaml = { openEditYaml(it) },
            onOpenResources = onOpenResources,
            yamlSavedEpoch = yamlSavedEpoch,
        )
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        // 页头：标题 + 右上只留 诊断 / 导入+（覆写、全部更新已迁配置表单）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            @Composable
            fun headRound(icon: String, desc: String, act: () -> Unit) {
                Box(
                    Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(SoftColor.copy(alpha = 0.55f))
                        .clickable { act() },
                    contentAlignment = Alignment.Center,
                ) {
                    LineIcon(icon, TextMain, 18.dp)
                }
                Spacer(Modifier.width(8.dp))
            }
            headRound("diag", "配置节点诊断") { openDiagnose() }
            Box(
                Modifier.size(38.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(SoftColor.copy(alpha = 0.55f))
                    .clickable { showImportChoices = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = "导入订阅", tint = TextMain, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        // 覆写横幅/关闭覆写已迁配置表单顶部，列表页不显示
        // 覆写混淆 行（保存后订阅页能看到，同 旧版界面）
        val hh = hostOverride
        val hostVal = hh?.optString("host", "") ?: ""
        if (hostVal.isNotBlank()) {
            val hostOn = hh?.optBoolean("enabled") == true
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SoftColor)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "覆写混淆 $hostVal", fontSize = 13.sp, color = TextMain,
                    )
                    Text(
                        if (hostOn) {
                            "已启用" + (if (hh.optBoolean("sync_sni", true) != false) " · 同步 SNI" else "") +
                                " · 已写入订阅原文"
                        } else {
                            "已保存，未启用"
                        },
                        fontSize = 12.sp, color = TextSub,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            profiles == null && loadError != null -> WhiteCard {
                Text("订阅加载失败", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                Text(
                    loadError ?: "", fontSize = 13.sp, color = TextSub,
                    modifier = Modifier.padding(top = 6.dp),
                )
                TextButton(
                    enabled = !loadBusy,
                    onClick = { scope.launch { load() } },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                ) {
                    Text(
                        if (loadBusy) "重试中…" else "重试",
                        color = TealDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            profiles == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            profiles!!.isEmpty() -> WhiteCard {
                Text("还没有订阅，点右上角 + 从链接导入，或从剪贴板导入。", color = TextSub)
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(profiles!!, key = { it.name }, contentType = { "profile" }) { p ->
                    // 长按坐标：Initial 通道只记录落指位置不消费事件，
                    // 不影响卡内按钮；卡片窗口坐标 + 卡内落点 = 手指坐标。
                    var cardWindowPos by remember(p.name) { mutableStateOf(Offset.Zero) }
                    var touchInCard by remember(p.name) { mutableStateOf(Offset.Zero) }
                    @OptIn(ExperimentalFoundationApi::class)
                    WhiteCard(
                        modifier = Modifier
                            .onGloballyPositioned { cardWindowPos = it.positionInWindow() }
                            .pointerInput(p.name) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        event.changes.firstOrNull { it.pressed }?.let {
                                            touchInCard = it.position
                                        }
                                    }
                                }
                            }
                            .combinedClickable(
                                onClick = {
                                    // Mishka 版式：点卡启用，使用中点击无操作；
                                    // 卡内图标钮各自 clickable 消费事件，不穿透。
                                    if (!p.active && busyName == null) {
                                        busyName = p.name
                                        scope.launch {
                                            try {
                                                val out = Api.request(
                                                    "POST",
                                                    "/api/profiles/" + Api.enc(p.name) + "/activate",
                                                    JSONObject(), 60_000,
                                                )
                                                Toast.makeText(
                                                    context,
                                                    if (out.optBoolean("restarted"))
                                                        "已启用 ${p.name}，内核已重启"
                                                    else "已启用 ${p.name}",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                                load()
                                            } catch (e: Exception) {
                                                showErrorToast(context, e)
                                            } finally {
                                                busyName = null
                                            }
                                        }
                                    }
                                },
                                onLongClick = {
                                    menuAnchor = IntOffset(
                                        (cardWindowPos.x + touchInCard.x).toInt(),
                                        (cardWindowPos.y + touchInCard.y).toInt(),
                                    )
                                    menuProfile = p; 
                                },
                            )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    p.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextMain,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                // 订阅链接不在卡片显示，在代理集合条目 url 里看
                            }
                            @Composable
                            fun cardBadge(text: String, warn: Boolean = false) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (warn) Color(0xFFB26A00).copy(alpha = 0.14f)
                                            else SoftColor
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text, fontSize = 12.sp,
                                        color = if (warn) Color(0xFFB26A00) else TealDark,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                            }
                            // 完整配置标签（同 旧版界面：覆写 kind=full 且来源是本条）
                            val ovFull = overrideLite?.optJSONObject("override")
                            if (ovFull != null && ovFull.optBoolean("enabled") &&
                                (ovFull.optBoolean("has_content") ||
                                    ovFull.optString("content").isNotBlank()) &&
                                ovFull.optString("kind") == "full" &&
                                ovFull.optString("source") == "profile:" + p.name
                            ) {
                                cardBadge("完整配置")
                            }
                            if (p.hasLocalEdits) {
                                cardBadge("本地修改", warn = true)
                            }
                            if (p.active) {
                                cardBadge("使用中")
                            }
                        }
                        if (p.structureWarning.isNotBlank()) {
                            Text(
                                p.structureWarning,
                                fontSize = 12.sp, color = Color(0xFFC62828),
                                modifier = Modifier.padding(top = 8.dp),
                            )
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
                                        (qUsed.toDouble() * 100.0 / qTotal.toDouble())
                                            .coerceIn(0.0, 100.0),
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
                        } else if (qExpire > 0) {
                            Text(
                                "到期 " + SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                    .format(Date(qExpire * 1000)),
                                fontSize = 12.sp, color = TextSub,
                            )
                        } else if (p.sourceUrl.isNotBlank() || p.active) {
                            Text(
                                if (p.active) "未获取到配额，可刷新或手动设置"
                                else "未获取到配额，更新订阅后显示",
                                fontSize = 12.sp, color = TextSub,
                            )
                        }
                        // Mishka 底行：更新时间（左）+ 三图标钮（编辑/更新/删除）；
                        // 点卡启用，编辑 YAML/配额等在长按菜单与编辑整页里。
                        Row(
                            Modifier.padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                if (p.updatedAt.isNotBlank()) {
                                    Text(
                                        "更新于 " + p.updatedAt,
                                        fontSize = 12.sp, color = TextSub,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (p.updateIntervalMin > 0) {
                                    Text(
                                        "自动更新：每 " + p.updateIntervalMin + " 分钟",
                                        fontSize = 12.sp, color = TextSub,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (busyName == p.name) {
                                    Text(
                                        "处理中…", fontSize = 12.sp, color = TealDark,
                                    )
                                }
                            }
                            @Composable
                            fun cardIconBtn(
                                icon: String,
                                enabled: Boolean,
                                danger: Boolean = false,
                                act: () -> Unit,
                            ) {
                                Box(
                                    Modifier.size(40.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(SoftColor.copy(alpha = 0.55f))
                                        .alpha(if (enabled) 1f else 0.35f)
                                        .clickable(enabled = enabled) { act() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LineIcon(
                                        icon,
                                        if (danger) Color(0xFFC62828) else TextMain,
                                        19.dp,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            cardIconBtn(
                                "more",
                                enabled = busyName == null,
                            ) { editingProfile = p }
                            // sourceUrl 由后端按代理集合主 http 条目派生
                            // （meta 兜底），条目有链接按钮就可用；
                            // 更新走后端本地直连，不用先挂代理。
                            cardIconBtn(
                                "refresh",
                                enabled = p.sourceUrl.isNotBlank() &&
                                    busyName == null,
                            ) {
                                busyName = p.name
                                scope.launch {
                                    try {
                                        val out = Api.request(
                                            "POST",
                                            "/api/profiles/" + Api.enc(p.name) + "/refresh",
                                            JSONObject(), 60_000,
                                        )
                                        val warns = out.optJSONArray("warnings")
                                        val warnList = if (warns == null) emptyList()
                                        else (0 until warns.length())
                                            .map { warns.optString(it) }
                                            .filter { it.isNotBlank() }
                                        // 生效状态优先展示：没重启/没生效
                                        // 的原因不能被重放等提示盖住。
                                        val keyWarn = warnList.firstOrNull {
                                            it.contains("内核未运行") ||
                                                it.contains("不是当前使用配置") ||
                                                it.contains("重启失败")
                                        } ?: warnList.firstOrNull() ?: ""
                                        val msg = when {
                                            out.optBoolean("restarted") ->
                                                "订阅已更新并重启内核，新节点已生效"
                                            keyWarn.isNotBlank() ->
                                                "订阅已更新，$keyWarn"
                                            !out.optBoolean("active") ->
                                                "订阅已更新（非当前配置，启用后生效）"
                                            !out.optBoolean("kernel_running") ->
                                                "订阅已更新，内核未运行，启动后生效"
                                            else -> "订阅已更新"
                                        }.replace(
                                            Regex("""https?://\S+"""), "「订阅链接」",
                                        )
                                        Toast.makeText(
                                            context, msg, Toast.LENGTH_LONG,
                                        ).show()
                                        load()
                                    } catch (e: Exception) {
                                        showErrorToast(context, e)
                                    } finally {
                                        busyName = null
                                    }
                                }
                            }
                            // 删除：使用中禁用（先切到别的配置再删）
                            cardIconBtn(
                                "trash",
                                enabled = !p.active && busyName == null,
                                danger = true,
                            ) { deleting = p }
                        }
                    }
                }
            }
        }
    }
}


// ---------------------------------------------------------------- 选项 / 常规

@Composable
private fun OptSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 2.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                color = if (enabled) TextMain else TextSub,
            )
            if (desc.isNotBlank()) {
                Text(desc, fontSize = 12.sp, color = TextSub, modifier = Modifier.padding(top = 2.dp))
            }
        }
        // 44x26 自绘开关（同 旧版界面 .switch），不用 Material 默认大开关
        WebSwitch(checked = checked, enabled = enabled, onChange = onChange)
    }
}

@Composable
fun OptionsBody() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ks by remember { mutableStateOf<JSONObject?>(null) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            ks = Api.request("GET", "/api/kernel-settings")
        } catch (e: Exception) {
            loadError = friendlyError(e)
        }
    }

    fun toggle(key: String, next: Boolean) {
        if (busyKey != null) return
        busyKey = key
        scope.launch {
            try {
                val res = Api.request(
                    "PUT", "/api/kernel-settings", JSONObject().put(key, next), 60_000,
                )
                ks = JSONObject((ks ?: JSONObject()).toString()).put(key, next)
                Toast.makeText(
                    context,
                    if (res.optBoolean("restarted")) "已保存，内核已重启" else "已保存",
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (e: Exception) {
                showErrorToast(context, e)
            } finally {
                busyKey = null
            }
        }
    }

    Column {
        when {
                ks == null && loadError == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = Teal, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("正在读取设置…", color = TextSub)
                }
                ks == null -> Text(loadError ?: "读取失败", color = TextSub)
                else -> {
                    val data = ks!!
                    OptSwitchRow(
                        "跳过服务器证书验证", "",
                        data.optBoolean("opt_skip_cert_verify"), busyKey == null,
                    ) { toggle("opt_skip_cert_verify", it) }
                    HorizontalDivider(color = BorderColor)
                    OptSwitchRow(
                        "阻止 QUIC", "",
                        data.optBoolean("opt_block_quic", true), busyKey == null,
                    ) { toggle("opt_block_quic", it) }
                    HorizontalDivider(color = BorderColor)
                    OptSwitchRow(
                        "HTTP/2", "",
                        data.optBoolean("opt_http2"), busyKey == null,
                    ) { toggle("opt_http2", it) }
                }
        }
    }
}

/** 常规内容本体：设置页手风琴展开区与独立子页共用，不带页头/滚动。
 *  embedded=true 时不重复「启动与后台」标题、不套内层白卡，直接铺在组卡里。 */
@Composable
fun GeneralBody(embedded: Boolean = false) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    var showOnDemand by remember { mutableStateOf(false) }
    // tick 变化重读 SharedPreferences
    val cfg = remember(tick) {
        mapOf(
            com.mihomobox.app.AppGeneralStore.KEY_BOOT to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_BOOT),
            com.mihomobox.app.AppGeneralStore.KEY_AUTO_RUN to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_AUTO_RUN),
            com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND),
            com.mihomobox.app.AppGeneralStore.KEY_MINIMIZE to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_MINIMIZE),
            com.mihomobox.app.AppGeneralStore.KEY_HIDE_RECENTS to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_HIDE_RECENTS),
            com.mihomobox.app.AppGeneralStore.KEY_NOTIF_STOP to
                com.mihomobox.app.AppGeneralStore.get(context, com.mihomobox.app.AppGeneralStore.KEY_NOTIF_STOP),
        )
    }
    val whenKey = remember(tick) { com.mihomobox.app.AppGeneralStore.getOnDemandWhen(context) }
    val whenLabel = when (whenKey) {
        "mobile" -> "使用移动数据时"
        "any" -> "任意网络"
        else -> "连接 Wi-Fi 时"
    }

    fun set(key: String, value: Boolean) {
        com.mihomobox.app.AppGeneralStore.set(context, key, value)
        when (key) {
            com.mihomobox.app.AppGeneralStore.KEY_HIDE_RECENTS ->
                com.mihomobox.app.AppSettingsBridge.applyHideRecents(context, value)
            com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND ->
                com.mihomobox.app.OnDemandWatcher.refresh(context)
            com.mihomobox.app.AppGeneralStore.KEY_NOTIF_STOP -> {
                try {
                    if (mobilebox.Mobilebox.running()) {
                        val intent = Intent(context, com.mihomobox.app.MihomoVpnService::class.java)
                        intent.action = com.mihomobox.app.MihomoVpnService.ACTION_REFRESH_NOTIFICATION
                        context.startService(intent)
                    }
                } catch (e: Exception) {
                    // 通知刷新失败不阻塞保存
                }
            }
        }
        tick++
        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
    }

    if (showOnDemand) {
        AlertDialog(
            onDismissRequest = { showOnDemand = false },
            title = { Text("按需运行") },
            text = {
                Column {
                    OptSwitchRow(
                        "按需运行", "",
                        cfg[com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND] == true,
                    ) { set(com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND, it) }
                    for ((k, label) in listOf(
                        "wifi" to "连接 Wi-Fi 时",
                        "mobile" to "使用移动数据时",
                        "any" to "任意网络",
                    )) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    com.mihomobox.app.AppGeneralStore.setOnDemandWhen(context, k)
                                    com.mihomobox.app.OnDemandWatcher.refresh(context)
                                    tick++
                                    showOnDemand = false
                                    Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 2.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextMain, modifier = Modifier.weight(1f))
                            if (whenKey == k) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(8.dp)).background(SoftColor)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) { Text("当前", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TealDark) }
                            } else {
                                LineIcon("chev", TextSub, 16.dp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOnDemand = false }) { Text("关闭", color = TealDark) }
            },
        )
    }

    @Composable
    fun generalRows() {
        Column {
            OptSwitchRow(
                "自启动", "",
                cfg[com.mihomobox.app.AppGeneralStore.KEY_BOOT] == true,
            ) { set(com.mihomobox.app.AppGeneralStore.KEY_BOOT, it) }
            HorizontalDivider(color = BorderColor)
            OptSwitchRow(
                "自动运行", "",
                cfg[com.mihomobox.app.AppGeneralStore.KEY_AUTO_RUN] == true,
            ) { set(com.mihomobox.app.AppGeneralStore.KEY_AUTO_RUN, it) }
            HorizontalDivider(color = BorderColor)
            Row(
                Modifier.fillMaxWidth()
                    .clickable { showOnDemand = true }
                    .padding(horizontal = 2.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("按需运行", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                    if (cfg[com.mihomobox.app.AppGeneralStore.KEY_ON_DEMAND] == true) {
                        Text(
                            whenLabel + "自动启动，条件消失自动停止",
                            fontSize = 12.sp, color = TextSub, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                LineIcon("chev", TextSub, 16.dp)
            }
            HorizontalDivider(color = BorderColor)
            OptSwitchRow(
                "退出时最小化", "",
                cfg[com.mihomobox.app.AppGeneralStore.KEY_MINIMIZE] == true,
            ) { set(com.mihomobox.app.AppGeneralStore.KEY_MINIMIZE, it) }
            HorizontalDivider(color = BorderColor)
            OptSwitchRow(
                "从最近任务中隐藏", "",
                cfg[com.mihomobox.app.AppGeneralStore.KEY_HIDE_RECENTS] == true,
            ) { set(com.mihomobox.app.AppGeneralStore.KEY_HIDE_RECENTS, it) }
            HorizontalDivider(color = BorderColor)
            OptSwitchRow(
                "通知栏显示停止按钮", "",
                cfg[com.mihomobox.app.AppGeneralStore.KEY_NOTIF_STOP] == true,
            ) { set(com.mihomobox.app.AppGeneralStore.KEY_NOTIF_STOP, it) }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!embedded) {
            Text(
                "启动与后台", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSub,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            WhiteCard(contentPadding = 14.dp) { generalRows() }
        } else {
            generalRows()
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
fun CoreManagerPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cores by remember { mutableStateOf<List<CoreEntry>?>(null) }
    var currentCore by remember { mutableStateOf("") }
    var importingCore by remember { mutableStateOf(false) }
    var importedCore by remember { mutableStateOf<CoreEntry?>(null) }
    var deletingCore by remember { mutableStateOf<CoreEntry?>(null) }
    var coreDeleteBusy by remember { mutableStateOf(false) }
    var coreSwitchBusy by remember { mutableStateOf(false) }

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
                                    "DELETE", "/api/cores/" + Api.enc(c.id), null, 60_000,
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
                        if (coreSwitchBusy) return@TextButton
                        coreSwitchBusy = true
                        importedCore = null
                        AppScope.launch {
                            try {
                                val res = Api.request(
                                    "PUT", "/api/cores/current",
                                    JSONObject().put("id", c.id), 60_000,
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
                            } finally {
                                coreSwitchBusy = false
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
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(SoftColor.copy(alpha = 0.55f))
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("内核管理", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)
                }
            }
        }
        item {
            WhiteCard(contentPadding = 14.dp) {
    Column(Modifier.padding(horizontal = 6.dp)) {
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
                            .clickable(enabled = c.id != currentCore && !coreSwitchBusy && !coreDeleteBusy) {
                                coreSwitchBusy = true
                                AppScope.launch {
                                    try {
                                        val res = Api.request(
                                            "PUT", "/api/cores/current",
                                            JSONObject().put("id", c.id), 60_000,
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
                                    } finally {
                                        coreSwitchBusy = false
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
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
fun SettingsPage(
    state: AppState,
    onOpenCores: () -> Unit = {},
) {
    // 手风琴单开（同 旧版界面 toolsTab）：点行展开、再点收起、开新行关旧行。
    var openSection by remember { mutableStateOf<String?>(null) }

    // 手风琴行/展开区：网络/常规两组都在组卡内直接展开，不跳子页、
    // 不再生成新框（无固定高窗格、无内层卡、无内层滚动）；展开内容按
    // 自然高度铺在组卡里，跟着设置页整页一起滚动。运行参数/DNS/嗅探
    // 拆成三行各自展开。
    @Composable
    fun accRow(id: String, icon: String, title: String, desc: String, value: String? = null) {
        val open = openSection == id
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { openSection = if (open) null else id }
                .padding(horizontal = 8.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                    .background(SoftColor.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { LineIcon(icon, TextSub, 18.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                if (desc.isNotBlank()) {
                    Text(
                        desc, fontSize = 11.5.sp, color = TextSub,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (value != null) {
                Text(value, fontSize = 13.sp, color = TextSub)
                Spacer(Modifier.width(6.dp))
            }
            LineIcon(if (open) "chevDown" else "chev", TextSub, 16.dp)
        }
    }

    @Composable
    fun accBody(id: String, content: @Composable () -> Unit) {
        AnimatedVisibility(
            visible = openSection == id,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 14.dp)) {
                content()
            }
        }
    }

    @Composable
    fun accDivider() {
        HorizontalDivider(color = BorderColor, modifier = Modifier.padding(start = 54.dp))
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("设置", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            }
        }
        item {
            Text(
                "网络", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSub,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        item {
            WhiteCard(contentPadding = 6.dp) {
                accRow("params", "tune", "运行参数", "")
                accBody("params") {
                    KernelSettingsPage(state, onBack = { openSection = null }, initialTab = "params", embedded = true)
                }
                accDivider()
                accRow("dns", "globe", "DNS 设置", "")
                accBody("dns") {
                    KernelSettingsPage(state, onBack = { openSection = null }, initialTab = "dns", embedded = true)
                }
                accDivider()
                accRow("sniffer", "filter", "域名嗅探", "")
                accBody("sniffer") {
                    KernelSettingsPage(state, onBack = { openSection = null }, initialTab = "sniffer", embedded = true)
                }
                accDivider()
                accRow("perapp", "providers", "分应用代理", "")
                accBody("perapp") {
                    PerAppProxyPage(state, { openSection = null }, embedded = true)
                }
                accDivider()
                accRow("options", "config", "选项", "")
                accBody("options") {
                    Box(Modifier.padding(horizontal = 6.dp)) { OptionsBody() }
                }
            }
        }
        item {
            Text(
                "常规", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = TextSub,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        item {
            WhiteCard(contentPadding = 6.dp) {
                // 内核管理：从首页快捷入口移入设置（快捷入口该位置改为文件管理），
                // 点行整页跳转，不做手风琴展开。
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenCores() }
                        .padding(horizontal = 8.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                            .background(SoftColor.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) { LineIcon("chip", TextSub, 18.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("内核管理", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                    }
                    LineIcon("chev", TextSub, 16.dp)
                }
                accDivider()
                accRow("general", "gear", "启动与后台", "")
                accBody("general") {
                    Box(Modifier.padding(horizontal = 6.dp)) { GeneralBody(embedded = true) }
                }
                accDivider()
                accRow("theme", "moon", "主题", "")
                accBody("theme") {
                    ThemePage({ openSection = null }, embedded = true)
                }
                accDivider()
                accRow("about", "info", "关于", "")
                accBody("about") {
                    AboutPage({ openSection = null }, embedded = true)
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun fmtBytes(n: Long): String {
    if (n <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = n.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024
        i++
    }
    return if (i == 0) "$n B" else String.format(java.util.Locale.US, "%.2f %s", v, units[i])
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


// ---------------------------------------------------------------- 文件管理
// 首页快捷入口原「内核管理」位置（内核管理已移入设置页）。
// 内置配置随 App 打包在 assets/configs/：资产文件名一律用 ASCII（部分
// ROM 的 AssetManager 对非 ASCII 名字兼容性差，曾导致列表整页为空），
// 显示名单独维护。列表以内置清单为准，不依赖 assets.list，页面永不空。
internal data class BuiltinConfig(val asset: String, val display: String)

internal val builtinConfigs = listOf(
    BuiltinConfig("conflg.yaml", "conflg.yaml"),
    BuiltinConfig("mianliu.yaml", "免流配置.yaml"),
)

// 列出内置配置：点卡片预览、一键导入为订阅配置（POST /api/profiles/import，
// 与从文件导入同一接口）、系统分享。
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesManagerPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizes by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var loadError by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Pair<BuiltinConfig, String>?>(null) }

    suspend fun readConfig(c: BuiltinConfig): String = withContext(Dispatchers.IO) {
        context.assets.open("configs/" + c.asset).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    LaunchedEffect(Unit) {
        val got = mutableMapOf<String, Int>()
        for (c in builtinConfigs) {
            try {
                got[c.asset] = withContext(Dispatchers.IO) {
                    context.assets.open("configs/" + c.asset).use { it.available() }
                }
            } catch (e: Exception) {
                loadError = "读取 ${c.display} 失败：${e.message ?: e.javaClass.simpleName}"
            }
        }
        sizes = got
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(SoftColor.copy(alpha = 0.55f))
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) { Text("‹", fontSize = 20.sp, color = TextMain, maxLines = 1) }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("文件管理", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextMain)
                }
            }
        }
        item {
            WhiteCard(contentPadding = 6.dp) {
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Text(
                        "内置配置",
                        fontSize = 12.sp, color = TextSub,
                    )
                }
            }
        }
        items(builtinConfigs) { c ->
            val size = sizes[c.asset] ?: 0
            WhiteCard(contentPadding = 0.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (preview == null) {
                                    scope.launch {
                                        try {
                                            preview = c to readConfig(c)
                                        } catch (e: Exception) {
                                            showErrorToast(context, e)
                                        }
                                    }
                                }
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                            .background(SoftColor.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) { LineIcon("file", TextSub, 18.dp) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.display, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold,
                            color = TextMain, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "YAML 配置 · " + fmtBytes(size.toLong()),
                            fontSize = 11.5.sp, color = TextSub,
                        )
                    }
                    TextButton(
                        enabled = importing == null,
                        onClick = {
                            importing = c.asset
                            // AppScope：切页不取消导入，与内核导入一致
                            AppScope.launch {
                                try {
                                    val text = readConfig(c)
                                    val display = c.display.substringBeforeLast('.').trim()
                                        .ifBlank { "内置配置" }
                                    Api.request(
                                        "POST", "/api/profiles/import",
                                        JSONObject().put("name", display).put("content", text),
                                        60_000,
                                    )
                                    Toast.makeText(
                                        context,
                                        "已导入「$display」，可在订阅页查看",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } catch (e: Exception) {
                                    showErrorToast(context, e)
                                } finally {
                                    importing = null
                                }
                            }
                        },
                    ) {
                        if (importing == c.asset) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("导入", color = TealDark)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            try {
                                val text = readConfig(c)
                                val send = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, text)
                                    putExtra(Intent.EXTRA_SUBJECT, c.display)
                                    type = "text/plain"
                                }
                                context.startActivity(
                                    Intent.createChooser(send, "分享 ${c.display}"),
                                )
                            } catch (e: Exception) {
                                showErrorToast(context, e)
                            }
                        }
                    }) {
                        LineIcon("copy", TextSub, 18.dp)
                    }
                }
            }
        }
        if (loadError.isNotEmpty()) {
            item {
                Text(
                    loadError, fontSize = 11.sp, color = TextSub,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    preview?.let { (c, text) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(c.display) },
            text = {
                Text(
                    text, fontSize = 11.sp, color = TextSub,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(onClick = { preview = null }) { Text("关闭", color = TealDark) }
            },
        )
    }
}
