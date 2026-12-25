package com.mihomobox.app.nativeui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
    // 测速完成后按延迟排序重排一次的触发计数
    var sortTick by remember { mutableStateOf(0) }

    suspend fun load() {
        try {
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
                if (all.length() == 0) continue
                val type = p.optString("type")
                if (type !in GROUP_TYPES) continue
                list.add(
                    ProxyGroup(
                        name = name,
                        type = type,
                        now = p.optString("now", ""),
                        all = (0 until all.length()).map { all.optString(it) },
                    )
                )
            }
            groups = list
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
    // 测速地址 http://www.gstatic.com/generate_204，4 并发，跳过内置策略。
    suspend fun testNode(node: String): Int {
        delays = delays + (node to -1)
        val timeoutMs = ThemeStore.delayTimeoutMs()
        val delay = try {
            val out = Api.request(
                "GET",
                "/api/mihomo/proxies/" + Api.enc(node) +
                    "/delay?timeout=" + timeoutMs + "&url=" +
                    Api.enc("http://www.gstatic.com/generate_204"),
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
        // 排序选择（旧版运行参数 sort 选项）
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("排序", fontSize = 13.sp, color = TextSub)
            listOf(
                "default" to "默认",
                "lat-asc" to "延迟从低到高",
                "lat-desc" to "延迟从高到低",
                "name" to "按名称",
            ).forEach { (value, label) ->
                val selected = sortMode == value
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) SoftColor else CardColor)
                        .clickable {
                            sortMode = value
                            ThemeStore.setProxySort(value)
                            sortTick++
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        label, fontSize = 12.sp, maxLines = 1,
                        color = if (selected) TealDark else TextSub,
                    )
                }
            }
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
                            val visibleNodes = remember(g.name, sortMode, sortTick, filterIdx, g.all) {
                                val filtered = if (activeRegex != null) {
                                    g.all.filter { activeRegex.containsMatchIn(it) }
                                } else {
                                    g.all
                                }
                                sortNodes(filtered, sortMode, delays)
                            }
                            if (visibleNodes.isEmpty()) {
                                Text("没有匹配的节点", color = TextSub, fontSize = 13.sp)
                            }
                            visibleNodes.forEach { node ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (node == g.now) SoftColor else Color.Transparent
                                        )
                                        .clickable {
                                            scope.launch {
                                                try {
                                                    Api.request(
                                                        "PUT",
                                                        "/api/mihomo/proxies/" + Api.enc(g.name),
                                                        JSONObject().put("name", node),
                                                    )
                                                    Toast.makeText(
                                                        context, "已切换到 $node", Toast.LENGTH_SHORT,
                                                    ).show()
                                                    load()
                                                } catch (e: Exception) {
                                                    Toast.makeText(
                                                        context, friendlyError(e), Toast.LENGTH_LONG,
                                                    ).show()
                                                }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        node, color = TextMain, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DelayLabel(delays[node])
                                    if (node !in setOf(
                                            "DIRECT", "REJECT", "REJECT-DROP", "PASS", "COMPATIBLE",
                                        )
                                    ) {
                                        TextButton(
                                            enabled = node !in testingNodes &&
                                                delays[node] != -1,
                                            onClick = { testSingle(node) },
                                        ) {
                                            Text(
                                                if (delays[node] == -1) "测速中" else "⚡",
                                                fontSize = 13.sp, color = TealDark,
                                            )
                                        }
                                    }
                                    if (node == g.now) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = "当前",
                                            tint = Teal,
                                            modifier = Modifier.size(18.dp),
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
}

// ---------------------------------------------------------------- 订阅页

private data class Profile(
    val name: String,
    val active: Boolean,
    val sourceUrl: String,
    val updatedAt: String,
)

@Composable
fun ProfilesPage(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<Profile>?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    // 页面内导航：null=订阅列表，"resources"=覆写/配置资源，"yaml"=编辑 YAML
    var subpage by remember { mutableStateOf<String?>(null) }
    var subProfile by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var busyName by remember { mutableStateOf<String?>(null) }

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
                        )
                    )
                }
            }
            profiles = list
        } catch (e: Exception) {
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            if (profiles == null) profiles = emptyList()
        }
    }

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
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                importing = false
            }
        }
    }

    // 首次进入与从子页返回时刷新列表
    LaunchedEffect(subpage) { if (subpage == null) load() }

    if (subpage == "resources") {
        ResourcesPage(state, subProfile) { subpage = null }
        return
    }
    if (subpage == "yaml") {
        YamlEditPage(state, subProfile) { subpage = null }
        return
    }

    editing?.let { p ->
        EditProfileDialog(
            profile = p,
            onDismiss = { editing = null },
            onSaved = {
                editing = null
                scope.launch { load() }
            },
        )
    }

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
                                Toast.makeText(
                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                ).show()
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

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextMain)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                val target = (profiles ?: emptyList()).firstOrNull { it.active }
                    ?: (profiles ?: emptyList()).firstOrNull()
                if (target == null) {
                    Toast.makeText(context, "还没有订阅，先导入一条", Toast.LENGTH_SHORT).show()
                } else {
                    subProfile = target.name
                    subpage = "resources"
                }
            }) { Text("配置资源", color = TealDark) }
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
                        Spacer(Modifier.height(10.dp))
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
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
                                            } finally {
                                                busyName = null
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                ) { Text(if (busyName == p.name) "处理中…" else "启用") }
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
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
                                            } finally {
                                                busyName = null
                                            }
                                        }
                                    },
                                ) { Text("更新订阅", color = TealDark) }
                            }
                            TextButton(onClick = {
                                subProfile = p.name
                                subpage = "resources"
                            }) { Text("覆写 / 脚本", color = TealDark) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { editing = p }) {
                                Text("编辑", color = TealDark)
                            }
                            TextButton(onClick = {
                                subProfile = p.name
                                subpage = "yaml"
                            }) { Text("编辑 YAML", color = TealDark) }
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
    var deletingCore by remember { mutableStateOf<CoreEntry?>(null) }
    var coreDeleteBusy by remember { mutableStateOf(false) }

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
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            if (cores == null) cores = emptyList()
        }
    }

    LaunchedEffect(Unit) { loadCores() }

    val corePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importingCore = true
        scope.launch {
            try {
                val name = queryFileName(context, uri) ?: "core"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Api.ApiException("读取文件失败")
                if (bytes.size > 160 * 1024 * 1024) {
                    throw Api.ApiException("文件过大（上限 160 MB）")
                }
                val res = Api.upload("/api/cores/import?name=" + Api.enc(name), bytes)
                val coreName = res.optJSONObject("core")?.optString("name", name) ?: name
                Toast.makeText(context, "内核已导入：$coreName", Toast.LENGTH_SHORT).show()
                loadCores()
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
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
                                Toast.makeText(
                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                ).show()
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
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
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
                        Spacer(Modifier.height(10.dp))
                        Button(
                            enabled = !importingCore,
                            onClick = { corePicker.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                        ) {
                            Text(if (importingCore) "导入中…" else "导入内核文件")
                        }
                    }
                }
            }
        }
        item {
            Text("通用", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
        }
        item {
            WhiteCard {
                // 运行参数/DNS/嗅探/主题/关于均走原生页面
                listOf(
                    "运行参数" to "端口、局域网、IPv6、日志与 TUN 栈",
                    "DNS 设置" to "Fake-IP、上游 DNS、域名策略",
                    "域名嗅探" to "从连接中嗅探 TLS / HTTP / QUIC 域名",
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

// ---------------------------------------------------------------- 子页公共组件

@Composable
private fun SubPageHeader(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("‹ 返回", color = TealDark) }
        Text(
            title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextMain,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    mono: Boolean = false,
    minLines: Int = 1,
) {
    Text(label, fontSize = 13.sp, color = TextSub)
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
        modifier = Modifier.fillMaxWidth(),
        minLines = minLines,
        singleLine = minLines == 1,
        textStyle = if (mono) {
            androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace, fontSize = 13.sp,
            )
        } else {
            androidx.compose.ui.text.TextStyle(fontSize = 15.sp)
        },
    )
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<Pair<String, String>>,
    value: String,
    onPick: (String) -> Unit,
) {
    Text(label, fontSize = 13.sp, color = TextSub)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, text) ->
            val selected = v == value
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) SoftColor else SoftColor)
                    .clickable { onPick(v) }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text, fontSize = 13.sp, maxLines = 1,
                    color = if (selected) TealDark else TextSub,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = Teal),
        )
        Text(label, color = TextMain, fontSize = 14.sp)
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ResMenuRow(label: String, count: Int?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = TextMain, modifier = Modifier.weight(1f), maxLines = 1)
        if (count != null) {
            Text("$count", fontSize = 13.sp, color = TextSub)
            Spacer(Modifier.width(6.dp))
        }
        Text("›", color = TextSub)
    }
}

private fun jsonObjects(arr: JSONArray?): List<JSONObject> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
}

private fun putObjects(parent: JSONObject, key: String, list: List<JSONObject>) {
    val arr = JSONArray()
    list.forEach { arr.put(it) }
    parent.put(key, arr)
}

private fun uniqueName(base: String, existing: List<String>): String {
    val stem = base.ifBlank { "脚本" }
    var name = stem
    var n = 2
    while (name in existing) {
        name = "$stem ($n)"
        n++
    }
    return name
}

// ---------------------------------------------------------------- 编辑订阅

@Composable
private fun EditProfileDialog(
    profile: Profile,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var url by remember { mutableStateOf(profile.sourceUrl) }
    var saving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("编辑配置") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("配置名称", name, { name = it }, "配置名称")
                Field(
                    "订阅链接（URL，留空表示手动配置）", url, { url = it },
                    "https://example.com/subscription",
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    val newName = name.trim()
                    val newUrl = url.trim()
                    if (newName.isEmpty()) {
                        Toast.makeText(context, "配置名称不能为空", Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    // 与旧版一致：只提交改动过的字段
                    val payload = JSONObject()
                    if (newName != profile.name) payload.put("name", newName)
                    if (newUrl != profile.sourceUrl) payload.put("source_url", newUrl)
                    if (payload.length() == 0) {
                        onDismiss()
                        return@TextButton
                    }
                    saving = true
                    scope.launch {
                        try {
                            val out = Api.request(
                                "PATCH", "/api/profiles/" + Api.enc(profile.name), payload,
                            )
                            Toast.makeText(
                                context,
                                if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onSaved()
                        } catch (e: Exception) {
                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                            saving = false
                        }
                    }
                },
            ) { Text(if (saving) "保存中…" else "保存", color = TealDark) }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text("取消", color = TextSub)
            }
        },
    )
}

// ---------------------------------------------------------------- 编辑 YAML

@Composable
fun YamlEditPage(state: AppState, profile: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(profile) {
        try {
            val data = Api.request("GET", "/api/profiles/" + Api.enc(profile) + "/raw")
            content = data.optString("content", "")
        } catch (e: Exception) {
            loadError = friendlyError(e)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        SubPageHeader("编辑配置 · $profile", onBack) {
            Button(
                enabled = content != null && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            val out = Api.request(
                                "PUT",
                                "/api/profiles/" + Api.enc(profile) + "/raw",
                                JSONObject().put("content", content ?: ""),
                                60_000,
                            )
                            Toast.makeText(
                                context,
                                if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onBack()
                        } catch (e: Exception) {
                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                            saving = false
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Teal),
            ) { Text(if (saving) "保存中…" else "保存并应用") }
        }
        Spacer(Modifier.height(10.dp))
        when {
            loadError != null -> WhiteCard { Text(loadError!!, color = TextSub) }
            content == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            else -> OutlinedTextField(
                value = content!!,
                onValueChange = { content = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                ),
            )
        }
    }
}

// ---------------------------------------------------------------- 覆写 / 配置资源

/**
 * 与旧版「覆写 / 脚本」(openExtend) +「配置资源」(openResources) 合并为一页：
 * 附加规则、脚本、全局附加规则、代理、规则集、筛选、图标集。
 * 数据走 GET/PUT /api/resources 与 GET/PUT /api/global-rules，字段与旧版一致。
 */
@Composable
fun ResourcesPage(state: AppState, profile: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var res by remember { mutableStateOf<JSONObject?>(null) }
    var profileName by remember { mutableStateOf(profile) }
    var globalRules by remember { mutableStateOf<JSONObject?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // menu / rules / scripts / script-edit / global / proxies / providers / filters / icons
    var section by remember { mutableStateOf("menu") }
    var dialog by remember { mutableStateOf<String?>(null) } // rule/grule/provider/filter/icon/script-url
    var editIndex by remember { mutableStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    val recomposeTick = tick // 读取以便 JSONObject 原地修改后重组
    if (recomposeTick < 0) return

    // 脚本编辑页字段
    var scriptIndex by remember { mutableStateOf(-1) }
    var scriptName by remember { mutableStateOf("") }
    var scriptUrl by remember { mutableStateOf("") }
    var scriptContent by remember { mutableStateOf("") }
    var scriptEnabled by remember { mutableStateOf(true) }
    // 自定义代理/代理组 YAML 字段
    var resProxies by remember { mutableStateOf("") }
    var resGroups by remember { mutableStateOf("") }

    suspend fun loadAll() {
        try {
            val q = if (profileName.isNotBlank()) "?profile=" + Api.enc(profileName) else ""
            val data = Api.request("GET", "/api/resources$q")
            res = data.optJSONObject("resources") ?: JSONObject()
            if (data.optString("profile").isNotBlank()) {
                profileName = data.optString("profile")
            }
            resProxies = res!!.optString("proxies", "")
            resGroups = res!!.optString("proxy_groups", "")
            loadError = null
        } catch (e: Exception) {
            loadError = friendlyError(e)
            return
        }
        try {
            val q = if (profileName.isNotBlank()) "?profile=" + Api.enc(profileName) else ""
            globalRules = Api.request("GET", "/api/global-rules$q")
        } catch (e: Exception) {
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
        }
        tick++
    }

    LaunchedEffect(profile) { loadAll() }

    suspend fun saveResources(): Boolean {
        val current = res ?: return false
        return try {
            val out = Api.request(
                "PUT", "/api/resources",
                JSONObject().put("profile", profileName).put("resources", current),
                60_000,
            )
            res = out.optJSONObject("resources") ?: current
            val warnings = out.optJSONArray("warnings")
            if (warnings != null && warnings.length() > 0) {
                val msgs = (0 until warnings.length()).map { warnings.optString(it) }
                Toast.makeText(context, msgs.joinToString("；"), Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(
                    context,
                    if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            tick++
            true
        } catch (e: Exception) {
            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            loadAll() // 保存失败时与后端重新同步，避免本地脏数据
            false
        }
    }

    fun launchSave(after: () -> Unit = {}) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (saveResources()) after()
            } finally {
                busy = false
            }
        }
    }

    // 与旧版 saveGlobalRules 一致：先 PUT 全局规则，开关变化再 PUT resources 的 disabled 列表
    fun launchSaveGlobal(rules: List<JSONObject>, disabled: List<Int>?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val rulesArr = JSONArray()
                rules.forEach { rulesArr.put(it) }
                val out = Api.request(
                    "PUT", "/api/global-rules",
                    JSONObject().put("profile", profileName).put("rules", rulesArr),
                    60_000,
                )
                val nextDisabled = disabled
                    ?: jsonInts(globalRules?.optJSONArray("disabled"))
                globalRules = JSONObject()
                    .put("profile", out.optString("profile", profileName))
                    .put("rules", out.optJSONArray("rules") ?: rulesArr)
                    .put("disabled", JSONArray(nextDisabled))
                if (disabled != null && res != null) {
                    res!!.put("disabled_global_rules", JSONArray(disabled))
                    val saved = Api.request(
                        "PUT", "/api/resources",
                        JSONObject().put("profile", profileName).put("resources", res),
                        60_000,
                    )
                    res = saved.optJSONObject("resources") ?: res
                }
                val warnings = out.optJSONArray("warnings")
                if (warnings != null && warnings.length() > 0) {
                    val msgs = (0 until warnings.length()).map { warnings.optString(it) }
                    Toast.makeText(context, msgs.joinToString("；"), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(
                        context,
                        if (out.optBoolean("restarted")) "已保存并重启内核" else "已保存",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                tick++
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                loadAll()
            } finally {
                busy = false
            }
        }
    }

    suspend fun checkScript(content: String) {
        Api.request(
            "POST", "/api/resources/script/check",
            JSONObject().put("content", content), 60_000,
        )
    }

    suspend fun fetchScript(url: String): Pair<String, String> {
        val data = Api.request(
            "POST", "/api/resources/script/fetch",
            JSONObject().put("url", url), 60_000,
        )
        return data.optString("content", "") to data.optString("name", "").trim()
    }

    fun scriptList(): MutableList<JSONObject> =
        jsonObjects(res?.optJSONArray("scripts")).toMutableList()

    fun addScript(name: String, content: String, url: String) {
        val list = scriptList()
        val finalName = uniqueName(name.trim(), list.map { it.optString("name") })
        list.add(
            JSONObject()
                .put("name", finalName).put("enabled", true)
                .put("content", content).put("url", url)
        )
        res?.let { putObjects(it, "scripts", list) }
    }

    val scriptFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null || busy) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val fileName = queryFileName(context, uri) ?: "脚本"
                val content = context.contentResolver.openInputStream(uri)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw Api.ApiException("读取文件失败")
                if (content.isBlank()) throw Api.ApiException("文件内容为空")
                checkScript(content)
                addScript(fileName.substringBeforeLast("."), content, "")
                if (saveResources()) {
                    Toast.makeText(context, "已导入脚本", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    val title = when (section) {
        "rules" -> "附加规则"
        "scripts" -> "脚本"
        "script-edit" -> if (scriptIndex >= 0) "编辑脚本" else "新建脚本"
        "global" -> "全局附加规则"
        "proxies" -> "代理"
        "providers" -> "规则集"
        "filters" -> "筛选"
        "icons" -> "图标集"
        else -> "覆写 / 配置资源"
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        SubPageHeader(title, onBack = {
            if (section == "menu") onBack() else section = "menu"
        }) {
            if (busy) {
                CircularProgressIndicator(color = Teal, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "当前配置「$profileName」· 保存后自动重新生成配置并重启内核",
            fontSize = 12.sp, color = TextSub, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))

        when {
            loadError != null -> WhiteCard {
                Text(loadError!!, color = TextSub)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { scope.launch { loadAll() } }) {
                    Text("重试", color = TealDark)
                }
            }
            res == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Teal)
            }
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val r = res!!
                when (section) {
                    "menu" -> {
                        Text("基础", fontSize = 14.sp, color = TextSub)
                        WhiteCard {
                            ResMenuRow(
                                "附加规则",
                                r.optJSONArray("added_rules")?.length() ?: 0,
                            ) { section = "rules" }
                            ResMenuRow(
                                "脚本（覆写）",
                                r.optJSONArray("scripts")?.length() ?: 0,
                            ) { section = "scripts" }
                            val gTotal = globalRules?.optJSONArray("rules")?.length() ?: 0
                            val gDisabled = jsonInts(globalRules?.optJSONArray("disabled"))
                            ResMenuRow(
                                "全局附加规则",
                                if (gTotal > 0) gTotal - gDisabled.size else 0,
                            ) { section = "global" }
                        }
                        Text("进阶", fontSize = 14.sp, color = TextSub)
                        WhiteCard {
                            ResMenuRow("代理", null) { section = "proxies" }
                            ResMenuRow(
                                "规则集",
                                r.optJSONArray("rule_providers")?.length() ?: 0,
                            ) { section = "providers" }
                            ResMenuRow(
                                "筛选",
                                r.optJSONArray("filters")?.length() ?: 0,
                            ) { section = "filters" }
                            ResMenuRow(
                                "图标集",
                                r.optJSONArray("icon_sets")?.length() ?: 0,
                            ) { section = "icons" }
                        }
                        Text(
                            "这些资源作为覆盖层合并在订阅配置之上，不会改写原始 YAML；" +
                                "「编辑 YAML」里看到的仍是订阅原文。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
                    "rules" -> {
                        val list = jsonObjects(r.optJSONArray("added_rules"))
                        Button(
                            enabled = !busy,
                            onClick = { editIndex = -1; dialog = "rule" },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("＋ 添加规则") }
                        if (list.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有附加规则。前置规则插在订阅规则最前面，后置规则追加到最后。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                list.forEachIndexed { i, rule ->
                                    RuleRow(rule) { editIndex = i; dialog = "rule" }
                                }
                            }
                        }
                        Text(
                            "规则格式为「类型,内容,目标」，例如 DOMAIN-SUFFIX,ads.example.com,REJECT。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
                    "global" -> {
                        val rules = jsonObjects(globalRules?.optJSONArray("rules"))
                        val disabled = jsonInts(globalRules?.optJSONArray("disabled")).toSet()
                        Button(
                            enabled = !busy,
                            onClick = { editIndex = -1; dialog = "grule" },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("＋ 添加全局规则") }
                        if (rules.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有全局附加规则。全局规则对所有配置生效，可在这里为当前配置单独开关。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                rules.forEachIndexed { i, rule ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = i !in disabled,
                                            enabled = !busy,
                                            onCheckedChange = { on ->
                                                val next = if (on) {
                                                    disabled - i
                                                } else {
                                                    disabled + i
                                                }
                                                launchSaveGlobal(rules, next.sorted())
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = Teal,
                                            ),
                                        )
                                        Box(Modifier.weight(1f)) {
                                            RuleRow(rule) {
                                                editIndex = i; dialog = "grule"
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "全局附加规则插在所有配置的脚本之后、配置规则之前；开关只影响当前配置「$profileName」。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
                    "scripts" -> {
                        val list = scriptList()
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = !busy,
                                onClick = { scriptFilePicker.launch(arrayOf("*/*")) },
                                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                modifier = Modifier.weight(1f),
                            ) { Text("导入文件", maxLines = 1) }
                            Button(
                                enabled = !busy,
                                onClick = { dialog = "script-url" },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SoftColor,
                                    contentColor = TealDark,
                                ),
                                modifier = Modifier.weight(1f),
                            ) { Text("从链接导入", maxLines = 1) }
                            Button(
                                enabled = !busy,
                                onClick = {
                                    scriptIndex = -1
                                    scriptName = ""
                                    scriptUrl = ""
                                    scriptContent = ""
                                    scriptEnabled = true
                                    section = "script-edit"
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SoftColor,
                                    contentColor = TealDark,
                                ),
                                modifier = Modifier.weight(1f),
                            ) { Text("新建脚本", maxLines = 1) }
                        }
                        if (list.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有覆写脚本。支持上传 .js 文件、从链接导入或手写 JS，避免手动复制导致格式错乱。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                list.forEachIndexed { i, sc ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Switch(
                                            checked = sc.optBoolean("enabled"),
                                            enabled = !busy,
                                            onCheckedChange = { on ->
                                                val next = scriptList()
                                                next[i].put("enabled", on)
                                                putObjects(r, "scripts", next)
                                                tick++
                                                launchSave()
                                            },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = Teal,
                                            ),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(
                                            Modifier.weight(1f).clickable {
                                                scriptIndex = i
                                                scriptName = sc.optString("name")
                                                scriptUrl = sc.optString("url", "")
                                                scriptContent = sc.optString("content", "")
                                                scriptEnabled = sc.optBoolean("enabled")
                                                section = "script-edit"
                                            }
                                        ) {
                                            Text(
                                                (sc.optString("name").ifBlank { "脚本 ${i + 1}" }) +
                                                    if (sc.optString("url").isNotBlank()) {
                                                        " · 远程"
                                                    } else {
                                                        " · 本地"
                                                    },
                                                color = TextMain, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                (if (sc.optBoolean("enabled")) {
                                                    "已启用"
                                                } else {
                                                    "未启用"
                                                }) +
                                                    " · ${sc.optString("content").length} 字符",
                                                fontSize = 12.sp, color = TextSub, maxLines = 1,
                                            )
                                        }
                                        if (sc.optString("url").isNotBlank()) {
                                            TextButton(
                                                enabled = !busy,
                                                onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        try {
                                                            val (content, _) =
                                                                fetchScript(sc.optString("url"))
                                                            checkScript(content)
                                                            val next = scriptList()
                                                            next[i].put("content", content)
                                                            putObjects(r, "scripts", next)
                                                            if (saveResources()) {
                                                                Toast.makeText(
                                                                    context, "脚本已同步",
                                                                    Toast.LENGTH_SHORT,
                                                                ).show()
                                                            }
                                                        } catch (e: Exception) {
                                                            Toast.makeText(
                                                                context, friendlyError(e),
                                                                Toast.LENGTH_LONG,
                                                            ).show()
                                                        } finally {
                                                            busy = false
                                                        }
                                                    }
                                                },
                                            ) { Text("同步", color = TealDark, fontSize = 13.sp) }
                                        }
                                        if (i > 0) {
                                            TextButton(
                                                enabled = !busy,
                                                onClick = {
                                                    val next = scriptList()
                                                    val tmp = next[i - 1]
                                                    next[i - 1] = next[i]
                                                    next[i] = tmp
                                                    putObjects(r, "scripts", next)
                                                    tick++
                                                    launchSave()
                                                },
                                            ) { Text("↑", color = TealDark) }
                                        }
                                        TextButton(
                                            enabled = !busy,
                                            onClick = {
                                                val next = scriptList()
                                                next.removeAt(i)
                                                putObjects(r, "scripts", next)
                                                tick++
                                                launchSave()
                                            },
                                        ) {
                                            Text("删除", color = Color(0xFFC62828), fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "启用的脚本按从上到下顺序执行 main(config)，停用的脚本不参与合成。上传 .js 文件可完整保留缩进与换行。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
                    "script-edit" -> {
                        WhiteCard {
                            Field("名称", scriptName, { scriptName = it }, "例如：Dance RS 覆写")
                            CheckRow("启用", scriptEnabled) { scriptEnabled = it }
                            Field(
                                "来源链接（可选，用于同步更新）", scriptUrl,
                                { scriptUrl = it }, "https://example.com/override.js",
                            )
                            Field(
                                "脚本内容（JS）", scriptContent, { scriptContent = it },
                                "function main(config) { return config; }",
                                mono = true, minLines = 10,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (scriptIndex >= 0) {
                                    TextButton(
                                        enabled = !busy,
                                        onClick = {
                                            val next = scriptList()
                                            if (scriptIndex in next.indices) {
                                                next.removeAt(scriptIndex)
                                            }
                                            putObjects(r, "scripts", next)
                                            tick++
                                            launchSave { section = "scripts" }
                                        },
                                    ) { Text("删除", color = Color(0xFFC62828)) }
                                }
                                Spacer(Modifier.weight(1f))
                                Button(
                                    enabled = !busy,
                                    onClick = {
                                        val name = scriptName.trim()
                                        if (name.isEmpty()) {
                                            Toast.makeText(
                                                context, "请填写脚本名称", Toast.LENGTH_SHORT,
                                            ).show()
                                            return@Button
                                        }
                                        if (scriptContent.isBlank()) {
                                            Toast.makeText(
                                                context, "请填写脚本内容", Toast.LENGTH_SHORT,
                                            ).show()
                                            return@Button
                                        }
                                        busy = true
                                        scope.launch {
                                            try {
                                                checkScript(scriptContent)
                                                val item = JSONObject()
                                                    .put("name", name)
                                                    .put("enabled", scriptEnabled)
                                                    .put("content", scriptContent)
                                                    .put("url", scriptUrl.trim())
                                                val next = scriptList()
                                                if (scriptIndex in next.indices) {
                                                    next[scriptIndex] = item
                                                } else {
                                                    next.add(item)
                                                }
                                                putObjects(r, "scripts", next)
                                                if (saveResources()) section = "scripts"
                                            } catch (e: Exception) {
                                                Toast.makeText(
                                                    context, friendlyError(e), Toast.LENGTH_LONG,
                                                ).show()
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                ) { Text(if (busy) "保存中…" else "保存") }
                            }
                        }
                    }
                    "proxies" -> {
                        WhiteCard {
                            Text(
                                "自定义节点", fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                            Text(
                                "YAML 列表，追加到 proxies；与订阅里同名的节点会被覆盖。",
                                fontSize = 12.sp, color = TextSub,
                            )
                            Spacer(Modifier.height(8.dp))
                            Field(
                                "", resProxies, { resProxies = it },
                                "proxies:\n  - name: 我的节点\n    type: socks5",
                                mono = true, minLines = 6,
                            )
                            Text(
                                "自定义代理组", fontWeight = FontWeight.SemiBold, color = TextMain,
                            )
                            Text(
                                "YAML 列表，追加到 proxy-groups；同名代理组会覆盖订阅里的同名组。",
                                fontSize = 12.sp, color = TextSub,
                            )
                            Spacer(Modifier.height(8.dp))
                            Field(
                                "", resGroups, { resGroups = it },
                                "proxy-groups:\n  - name: 我的组\n    type: select",
                                mono = true, minLines = 6,
                            )
                            Button(
                                enabled = !busy,
                                onClick = {
                                    r.put("proxies", resProxies)
                                    r.put("proxy_groups", resGroups)
                                    launchSave()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Teal),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (busy) "保存中…" else "保存") }
                        }
                    }
                    "providers" -> {
                        val list = jsonObjects(r.optJSONArray("rule_providers"))
                        Button(
                            enabled = !busy,
                            onClick = { editIndex = -1; dialog = "provider" },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("＋ 添加规则集") }
                        if (list.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有规则集。规则集可在附加规则里通过 RULE-SET,名称,策略 引用。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                list.forEachIndexed { i, rp ->
                                    val src = when (rp.optString("type")) {
                                        "http" -> rp.optString("url")
                                        "file" -> rp.optString("path")
                                        else -> "内联 ${rp.optJSONArray("payload")?.length() ?: 0} 条"
                                    }
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clickable { editIndex = i; dialog = "provider" }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            "${rp.optString("name")} · ${rp.optString("behavior")} / ${rp.optString("format")}",
                                            color = TextMain, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            src.ifBlank { "—" }, fontSize = 12.sp,
                                            color = TextSub, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    "filters" -> {
                        val list = jsonObjects(r.optJSONArray("filters"))
                        Button(
                            enabled = !busy,
                            onClick = { editIndex = -1; dialog = "filter" },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("＋ 添加筛选") }
                        if (list.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有筛选项。筛选项会显示在「代理」页顶部，点击后只显示名称匹配正则的节点。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                list.forEachIndexed { i, f ->
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clickable { editIndex = i; dialog = "filter" }
                                            .padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            f.optString("label"), color = TextMain,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            f.optString("regex"), fontSize = 12.sp,
                                            color = TextSub, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                }
                            }
                        }
                        Text("正则为 JS 正则，例如 (?i)hk|香港。", fontSize = 12.sp, color = TextSub)
                    }
                    "icons" -> {
                        val list = jsonObjects(r.optJSONArray("icon_sets"))
                        Button(
                            enabled = !busy,
                            onClick = { dialog = "icon" },
                            colors = ButtonDefaults.buttonColors(containerColor = Teal),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("＋ 添加图标集") }
                        if (list.isEmpty()) {
                            WhiteCard {
                                Text(
                                    "还没有图标集。添加后，「代理」页里名称匹配的节点会显示对应图标。",
                                    color = TextSub,
                                )
                            }
                        } else {
                            WhiteCard {
                                list.forEachIndexed { i, set ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                set.optString("name").ifBlank { "图标集 ${i + 1}" },
                                                color = TextMain, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "${set.optJSONArray("icons")?.length() ?: 0} 个图标" +
                                                    set.optString("url").let {
                                                        if (it.isNotBlank()) " · $it" else ""
                                                    },
                                                fontSize = 12.sp, color = TextSub, maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        TextButton(
                                            enabled = !busy,
                                            onClick = {
                                                val next = jsonObjects(
                                                    r.optJSONArray("icon_sets")
                                                ).toMutableList()
                                                next.removeAt(i)
                                                putObjects(r, "icon_sets", next)
                                                tick++
                                                launchSave()
                                            },
                                        ) {
                                            Text("删除", color = Color(0xFFC62828), fontSize = 13.sp)
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "图标集使用 Quantumult X 图标集 JSON 格式。",
                            fontSize = 12.sp, color = TextSub,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // ------------------------------------------------------------ 编辑弹窗
    val currentRes = res
    if (currentRes != null) {
        when (dialog) {
            "rule", "grule" -> {
                val isGlobal = dialog == "grule"
                val list = if (isGlobal) {
                    jsonObjects(globalRules?.optJSONArray("rules"))
                } else {
                    jsonObjects(currentRes.optJSONArray("added_rules"))
                }
                RuleDialog(
                    title = when {
                        isGlobal && editIndex >= 0 -> "编辑全局规则"
                        isGlobal -> "添加全局规则"
                        editIndex >= 0 -> "编辑附加规则"
                        else -> "添加附加规则"
                    },
                    initial = list.getOrNull(editIndex),
                    showPosition = !isGlobal,
                    busy = busy,
                    onDismiss = { dialog = null },
                    onDelete = if (editIndex >= 0) {
                        {
                            dialog = null
                            if (isGlobal) {
                                val next = list.toMutableList()
                                next.removeAt(editIndex)
                                val disabled = jsonInts(
                                    globalRules?.optJSONArray("disabled")
                                ).filter { it != editIndex }
                                    .map { if (it > editIndex) it - 1 else it }
                                launchSaveGlobal(next, disabled)
                            } else {
                                val next = list.toMutableList()
                                next.removeAt(editIndex)
                                putObjects(currentRes, "added_rules", next)
                                tick++
                                launchSave()
                            }
                        }
                    } else {
                        null
                    },
                    onSave = { item ->
                        dialog = null
                        val next = list.toMutableList()
                        if (editIndex in next.indices) next[editIndex] = item else next.add(item)
                        if (isGlobal) {
                            launchSaveGlobal(next, null)
                        } else {
                            putObjects(currentRes, "added_rules", next)
                            tick++
                            launchSave()
                        }
                    },
                )
            }
            "provider" -> {
                val list = jsonObjects(currentRes.optJSONArray("rule_providers"))
                ProviderDialog(
                    initial = list.getOrNull(editIndex),
                    busy = busy,
                    onDismiss = { dialog = null },
                    onDelete = if (editIndex >= 0) {
                        {
                            dialog = null
                            val next = list.toMutableList()
                            next.removeAt(editIndex)
                            putObjects(currentRes, "rule_providers", next)
                            tick++
                            launchSave()
                        }
                    } else {
                        null
                    },
                    onSave = { item ->
                        dialog = null
                        val next = list.toMutableList()
                        if (editIndex in next.indices) next[editIndex] = item else next.add(item)
                        putObjects(currentRes, "rule_providers", next)
                        tick++
                        launchSave()
                    },
                )
            }
            "filter" -> {
                val list = jsonObjects(currentRes.optJSONArray("filters"))
                FilterDialog(
                    initial = list.getOrNull(editIndex),
                    busy = busy,
                    onDismiss = { dialog = null },
                    onDelete = if (editIndex >= 0) {
                        {
                            dialog = null
                            val next = list.toMutableList()
                            next.removeAt(editIndex)
                            putObjects(currentRes, "filters", next)
                            tick++
                            launchSave()
                        }
                    } else {
                        null
                    },
                    onSave = { item ->
                        dialog = null
                        val next = list.toMutableList()
                        if (editIndex in next.indices) next[editIndex] = item else next.add(item)
                        putObjects(currentRes, "filters", next)
                        tick++
                        launchSave()
                    },
                )
            }
            "icon" -> UrlDialog(
                title = "添加图标集",
                label = "图标集地址",
                placeholder = "https://example.com/icons.json",
                note = "会下载并解析图标集 JSON，添加完成后节点按名称匹配显示图标。",
                submitText = "获取并添加",
                busy = busy,
                onDismiss = { dialog = null },
                onSubmit = { url ->
                    busy = true
                    scope.launch {
                        try {
                            val data = Api.request(
                                "POST", "/api/resources/icons/fetch",
                                JSONObject().put("url", url), 60_000,
                            )
                            val next = jsonObjects(
                                currentRes.optJSONArray("icon_sets")
                            ).toMutableList()
                            next.add(
                                JSONObject()
                                    .put("name", data.optString("name", "图标集"))
                                    .put("url", url)
                                    .put("icons", data.optJSONArray("icons") ?: JSONArray())
                            )
                            putObjects(currentRes, "icon_sets", next)
                            dialog = null
                            saveResources()
                        } catch (e: Exception) {
                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                        } finally {
                            busy = false
                        }
                    }
                },
            )
            "script-url" -> UrlDialog(
                title = "从链接导入脚本",
                label = "脚本 URL（.js 文件地址）",
                placeholder = "https://example.com/override.js",
                note = "",
                submitText = "导入",
                busy = busy,
                onDismiss = { dialog = null },
                onSubmit = { url ->
                    busy = true
                    scope.launch {
                        try {
                            val (content, fetchedName) = fetchScript(url)
                            checkScript(content)
                            val fallback = url.substringBefore("?")
                                .substringAfterLast("/").substringBeforeLast(".")
                            addScript(fetchedName.ifBlank { fallback }, content, url)
                            dialog = null
                            if (saveResources()) {
                                Toast.makeText(
                                    context, "已从链接导入脚本", Toast.LENGTH_SHORT,
                                ).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, friendlyError(e), Toast.LENGTH_LONG).show()
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        }
    }
}

private fun jsonInts(arr: JSONArray?): List<Int> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).map { arr.optInt(it) }
}

@Composable
private fun RuleRow(rule: JSONObject, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 8.dp)
    ) {
        Text(
            "${rule.optString("type")}  ${rule.optString("value")}",
            color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            "→ ${rule.optString("target")}" +
                (if (rule.optBoolean("no_resolve")) " · no-resolve" else "") +
                " · " + if (rule.optString("position") == "append") "后置" else "前置",
            fontSize = 12.sp, color = TextSub, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ResDialog(
    title: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: () -> Unit,
    saveText: String = "保存",
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())
            ) { content() }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onSave) {
                Text(if (busy) "保存中…" else saveText, color = TealDark)
            }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(enabled = !busy, onClick = onDelete) {
                        Text("删除", color = Color(0xFFC62828))
                    }
                }
                TextButton(enabled = !busy, onClick = onDismiss) {
                    Text("取消", color = TextSub)
                }
            }
        },
    )
}

private val RULE_TYPES = listOf(
    "DOMAIN", "DOMAIN-SUFFIX", "DOMAIN-KEYWORD", "DOMAIN-REGEX", "DOMAIN-WILDCARD",
    "IP-CIDR", "IP-CIDR6", "GEOIP", "GEOSITE", "IP-ASN", "DST-PORT", "SRC-PORT",
    "IN-TYPE", "NETWORK", "PROCESS-NAME", "PROCESS-NAME-REGEX", "RULE-SET",
    "AND", "OR", "NOT",
)

@Composable
private fun RuleDialog(
    title: String,
    initial: JSONObject?,
    showPosition: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (JSONObject) -> Unit,
) {
    val context = LocalContext.current
    var type by remember { mutableStateOf(initial?.optString("type", "DOMAIN-SUFFIX") ?: "DOMAIN-SUFFIX") }
    var value by remember { mutableStateOf(initial?.optString("value", "") ?: "") }
    var target by remember { mutableStateOf(initial?.optString("target", "DIRECT") ?: "DIRECT") }
    var position by remember { mutableStateOf(initial?.optString("position", "prepend") ?: "prepend") }
    var noResolve by remember { mutableStateOf(initial?.optBoolean("no_resolve") ?: false) }

    ResDialog(
        title = title, busy = busy, onDismiss = onDismiss, onDelete = onDelete,
        onSave = {
            if (value.trim().isEmpty() || target.trim().isEmpty()) {
                Toast.makeText(context, "请填写匹配内容和目标策略", Toast.LENGTH_SHORT).show()
                return@ResDialog
            }
            onSave(
                JSONObject()
                    .put("type", type.trim().ifBlank { "DOMAIN-SUFFIX" })
                    .put("value", value.trim())
                    .put("target", target.trim())
                    .put("no_resolve", noResolve)
                    .put("position", if (showPosition) position else "prepend")
            )
        },
    ) {
        Field("规则类型", type, { type = it }, "DOMAIN-SUFFIX", mono = true)
        Text(
            "可选：" + RULE_TYPES.joinToString("、"),
            fontSize = 11.sp, color = TextSub,
        )
        Spacer(Modifier.height(12.dp))
        Field("匹配内容", value, { value = it }, "example.com")
        Field("目标策略", target, { target = it }, "DIRECT / REJECT / 代理组名")
        if (showPosition) {
            ChoiceRow(
                "插入位置",
                listOf("prepend" to "前置（订阅规则之前）", "append" to "后置（订阅规则之后）"),
                position,
            ) { position = it }
        }
        CheckRow("no-resolve（用于 IP-CIDR / GEOIP / RULE-SET 等）", noResolve) {
            noResolve = it
        }
    }
}

@Composable
private fun ProviderDialog(
    initial: JSONObject?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (JSONObject) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.optString("name", "") ?: "") }
    var type by remember { mutableStateOf(initial?.optString("type", "http") ?: "http") }
    var behavior by remember { mutableStateOf(initial?.optString("behavior", "classical") ?: "classical") }
    var format by remember { mutableStateOf(initial?.optString("format", "yaml") ?: "yaml") }
    var url by remember { mutableStateOf(initial?.optString("url", "") ?: "") }
    var path by remember { mutableStateOf(initial?.optString("path", "") ?: "") }
    var interval by remember {
        mutableStateOf(
            initial?.optInt("interval", 86400)?.takeIf { it > 0 }?.toString() ?: "86400"
        )
    }
    var payload by remember {
        mutableStateOf(
            jsonStrings(initial?.optJSONArray("payload")).joinToString("\n")
        )
    }

    ResDialog(
        title = if (initial != null) "编辑规则集" else "添加规则集",
        busy = busy, onDismiss = onDismiss, onDelete = onDelete,
        onSave = {
            if (name.trim().isEmpty()) {
                Toast.makeText(context, "请填写规则集名称", Toast.LENGTH_SHORT).show()
                return@ResDialog
            }
            onSave(
                JSONObject()
                    .put("name", name.trim())
                    .put("type", type)
                    .put("behavior", behavior)
                    .put("format", format)
                    .put("url", url.trim())
                    .put("path", path.trim())
                    .put("interval", interval.trim().toIntOrNull() ?: 0)
                    .put(
                        "payload",
                        JSONArray(
                            payload.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        ),
                    )
            )
        },
    ) {
        Field("名称", name, { name = it }, "my-rules")
        ChoiceRow(
            "类型",
            listOf("http" to "http", "file" to "file", "inline" to "inline"),
            type,
        ) { type = it }
        ChoiceRow(
            "Behavior",
            listOf("classical" to "classical", "domain" to "domain", "ipcidr" to "ipcidr"),
            behavior,
        ) { behavior = it }
        ChoiceRow(
            "格式",
            listOf("yaml" to "yaml", "text" to "text", "mrs" to "mrs"),
            format,
        ) { format = it }
        Field("URL（http 类型必填）", url, { url = it }, "https://example.com/rules.yaml")
        Field("文件路径（file 类型必填）", path, { path = it }, "./rules/rules.yaml")
        Field("更新间隔（秒，可选）", interval, { interval = it }, "86400")
        Field(
            "内联内容（inline 类型，每行一条）", payload, { payload = it },
            mono = true, minLines = 4,
        )
    }
}

@Composable
private fun FilterDialog(
    initial: JSONObject?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (JSONObject) -> Unit,
) {
    val context = LocalContext.current
    var label by remember { mutableStateOf(initial?.optString("label", "") ?: "") }
    var regex by remember { mutableStateOf(initial?.optString("regex", "") ?: "") }

    ResDialog(
        title = if (initial != null) "编辑筛选" else "添加筛选",
        busy = busy, onDismiss = onDismiss, onDelete = onDelete,
        onSave = {
            if (label.trim().isEmpty() || regex.trim().isEmpty()) {
                Toast.makeText(context, "请填写名称和正则表达式", Toast.LENGTH_SHORT).show()
                return@ResDialog
            }
            try {
                Regex(regex.trim())
            } catch (e: Exception) {
                Toast.makeText(context, "正则表达式无效", Toast.LENGTH_SHORT).show()
                return@ResDialog
            }
            onSave(
                JSONObject().put("label", label.trim()).put("regex", regex.trim())
            )
        },
    ) {
        Field("名称", label, { label = it }, "香港")
        Field("正则表达式", regex, { regex = it }, "(?i)hk|香港", mono = true)
    }
}

@Composable
private fun UrlDialog(
    title: String,
    label: String,
    placeholder: String,
    note: String,
    submitText: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }

    ResDialog(
        title = title, busy = busy, onDismiss = onDismiss, onDelete = null,
        saveText = submitText,
        onSave = {
            if (url.trim().isEmpty()) {
                Toast.makeText(context, "请填写链接", Toast.LENGTH_SHORT).show()
                return@ResDialog
            }
            onSubmit(url.trim())
        },
    ) {
        Field(label, url, { url = it }, placeholder)
        if (note.isNotEmpty()) {
            Text(note, fontSize = 12.sp, color = TextSub)
        }
    }
}

private fun jsonStrings(arr: JSONArray?): List<String> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).map { arr.optString(it) }
}
