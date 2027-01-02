package com.mihomobox.app.nativeui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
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

